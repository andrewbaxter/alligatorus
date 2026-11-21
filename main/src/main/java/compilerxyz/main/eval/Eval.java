package compilerxyz.main.eval;

import compilerxyz.main.eval.aspect.AspectLookup;
import compilerxyz.main.eval.value.bool.TypeBoolConst;
import compilerxyz.main.eval.value.eresult.TypeEResultConst;
import compilerxyz.main.eval.value.eresult.TypeEResultDynamic;
import compilerxyz.main.eval.value.numeric.Numerics;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.eval.value.record.Record;
import compilerxyz.main.eval.value.record.RecordField;
import compilerxyz.main.eval.value.string.TypeStringConst;
import compilerxyz.main.eval.value.unique.TypeUniqueConst;
import compilerxyz.main.gen.Binding;
import compilerxyz.main.gen.GenAspectBoolConst;
import compilerxyz.main.gen.GenAspectNumericConst;
import compilerxyz.main.gen.GenAspectRecord;
import compilerxyz.main.gen.GenAspectStringConst;
import compilerxyz.main.gen.GenTrivialIdentityAspects;
import compilerxyz.main.gen.Target;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.IOrderedMap;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;

public final class Eval {

    public static final String KEY_BUILTINS = "builtins";

    private Eval() {}

    public static Result<ConstKey, String> extractConstKey(ExprContext xx, Value v) {
        var type = v.valueType();
        var stringConst = GenAspectStringConst.getMaybe(xx, type);
        if (stringConst.optIsSome()) {
            return Result.ok(new ConstKey.Str(stringConst.optUnwrap().aspectStringConstGet(v)));
        }
        var numericConst = GenAspectNumericConst.getMaybe(xx, type);
        if (numericConst.optIsSome()) {
            var n = numericConst.optUnwrap().aspectNumericConstGet(v);
            var integer = Numerics.constInteger(numericConst.optUnwrap().aspectNumericConstKind(), n);
            if (integer.optIsNone()) {
                return Result.err("the number " + n + " is not a key; numeric keys are integers");
            }
            return Result.ok(new ConstKey.Int(integer.optUnwrap()));
        }
        var boolConst = GenAspectBoolConst.getMaybe(xx, type);
        if (boolConst.optIsSome()) {
            return Result.ok(new ConstKey.Bool(boolConst.optUnwrap().aspectBoolConstGet(v)));
        }
        if (type.typeAspect(xx, GenTrivialIdentityAspects.TYPE_CONSTKEY_CONST_IDENTITY)
                .optIsSome()) {
            return Result.ok(MustCast.mustCast(
                    ConstKey.class, MustCast.mustCast(ValueObjectConst.class, v).data()));
        }
        if (type.typeAspect(xx, GenTrivialIdentityAspects.TYPE_UNIQUE_CONST_IDENTITY)
                .optIsSome()) {
            return Result.ok(new ConstKey.Uniq(MustCast.mustCast(
                    Unique.class, MustCast.mustCast(ValueObjectConst.class, v).data())));
        }
        if (AspectLookup.getMaybe(xx, type, GenTrivialIdentityAspects.RECORD_IDENTITY, Record.class)
                .optIsSome()) {
            var record = MustCast.mustCast(Record.class, v);
            var entries = new TOrderedMap<ConstKey, ConstKey>();
            var problems = new TList<String>();
            for (var field : record.fields()) {
                var fieldKey = field.getKey();
                switch (field.getValue()) {
                    case RecordField.Dynamic d ->
                        problems.add("field " + fieldKey.constKeyToCanonical()
                                + " of a record key has no compile-time value");
                    case RecordField.EvalRes er -> {
                        switch (er.result()) {
                            case EResult.Failed<CodeValue> f ->
                                problems.add("field " + fieldKey.constKeyToCanonical()
                                        + " of a record key has no compile-time value");
                            case EResult.Ok<CodeValue> cvOk -> {
                                var cv = cvOk.value();
                                if (cv.value().optIsNone()) {
                                    problems.add("field " + fieldKey.constKeyToCanonical()
                                            + " of a record key has no compile-time value");
                                } else if (!cv.code().codeIsNone()) {
                                    problems.add("field " + fieldKey.constKeyToCanonical()
                                            + " of a record key runs code; key fields are constants");
                                } else {
                                    switch (extractConstKey(xx, cv.value().optUnwrap())) {
                                        case Result.Ok<ConstKey, String> ok -> entries.put(fieldKey, ok.value());
                                        case Result.Err<ConstKey, String> err ->
                                            problems.add("field " + fieldKey.constKeyToCanonical()
                                                    + " of a record key: " + err.error());
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (!problems.isEmpty()) return Result.err(String.join("; ", problems));
            return Result.ok(ConstKey.record(entries));
        }
        return Result.err("a " + type.typeDesc()
                + " is not a key; keys are strings, integers, bools, uniques and records/tuples of keys");
    }

    public static Value constKeyValue(QExprId loc, ConstKey key) {
        return switch (key) {
            case ConstKey.Str s -> new ValueObjectConst(new TypeStringConst(), s.value());
            case ConstKey.Int i ->
                i.value().bitLength() < 64
                        ? Numerics.constValue(NumericKind.LONG, i.value().longValue())
                        : Numerics.constValue(NumericKind.ULONG, i.value().longValue());
            case ConstKey.Bool x -> new ValueObjectConst(new TypeBoolConst(), x.value());
            case ConstKey.Uniq u -> new ValueObjectConst(new TypeUniqueConst(), u.value());
            case ConstKey.Record r -> {
                var fields = new TOrderedMap<ConstKey, RecordField>();
                for (var e : r.entries()) {
                    fields.put(
                            e.key(),
                            new RecordField.EvalRes(EResult.ok(new CodeValue(
                                    Code.none(loc), EvalOutcome.ofValue(constKeyValue(loc, e.value()))))));
                }
                yield new Record(IOrderedMap.from(fields));
            }
        };
    }

    public static EResult<TList<EResult<CodeValue>>> recordElements(
            ExprContext xx, QExprId loc, Value value, String what) {
        var recordOpt = GenAspectRecord.getMaybe(xx, value.valueType());
        if (recordOpt.optIsNone()) {
            return EResult.err(
                    loc, what + ": expected a tuple, got " + value.valueType().typeDesc());
        }
        var fields = recordOpt.optUnwrap().aspectRecordTakeFields(xx, loc, value);
        var out = new TList<EResult<CodeValue>>(fields.size());
        for (int i = 0; i < fields.size(); i++) {
            var part = fields.getOpt(ConstKey.ofIndex(i));
            if (part.optIsNone()) {
                return EResult.err(
                        loc,
                        what + ": expected a tuple, got " + value.valueType().typeDesc());
            }
            out.add(part.optUnwrap());
        }
        return EResult.ok(out);
    }

    public static EResult<TList<CodeValue>> recordParts(
            ExprContext xx, QExprId loc, Value value, int count, String what) {
        TList<EResult<CodeValue>> elements;
        switch (recordElements(xx, loc, value, what)) {
            case EResult.Ok<TList<EResult<CodeValue>>> ok -> elements = ok.value();
            case EResult.Failed<TList<EResult<CodeValue>>> f -> {
                return f.failedReerr();
            }
        }
        if (elements.size() != count) {
            return EResult.err(loc, what + ": expected " + count + " parts, got " + elements.size());
        }
        return EResult.collect(elements);
    }

    public static Opt<TList<Type>> recordElementTypes(ExprContext xx, Type type) {
        var recordOpt = GenAspectRecord.getMaybe(xx, type);
        if (recordOpt.optIsNone()) return Opt.none();
        var types = recordOpt.optUnwrap().aspectRecordFieldTypes();
        var out = new TList<Type>(types.size());
        for (int i = 0; i < types.size(); i++) {
            var part = types.getOpt(ConstKey.ofIndex(i));
            if (part.optIsNone()) return Opt.none();
            out.add(part.optUnwrap());
        }
        return Opt.some(out);
    }

    public static boolean recordIsEmpty(ExprContext xx, Type type) {
        var recordOpt = GenAspectRecord.getMaybe(xx, type);
        return recordOpt.optIsSome()
                && recordOpt.optUnwrap().aspectRecordFieldTypes().isEmpty();
    }

    public static boolean constKeyType(ExprContext xx, Type type) {
        if (GenAspectStringConst.getMaybe(xx, type).optIsSome()) return true;
        if (GenAspectNumericConst.getMaybe(xx, type).optIsSome()) return true;
        if (GenAspectBoolConst.getMaybe(xx, type).optIsSome()) return true;
        if (type.typeAspect(xx, GenTrivialIdentityAspects.TYPE_UNIQUE_CONST_IDENTITY)
                .optIsSome()) return true;
        if (type.typeAspect(xx, GenTrivialIdentityAspects.TYPE_CONSTKEY_CONST_IDENTITY)
                .optIsSome()) return true;
        var record = AspectLookup.getMaybe(xx, type, GenTrivialIdentityAspects.RECORD_IDENTITY, Record.class);
        if (record.optIsNone()) return false;
        for (var field : record.optUnwrap().fields()) {
            switch (field.getValue()) {
                case RecordField.Dynamic d -> {
                    return false;
                }
                case RecordField.EvalRes er -> {
                    switch (er.result()) {
                        case EResult.Failed<CodeValue> f -> {
                            return false;
                        }
                        case EResult.Ok<CodeValue> cvOk -> {
                            var cv = cvOk.value();
                            if (cv.value().optIsNone()) return false;
                            if (!constKeyType(xx, cv.value().optUnwrap().valueType())) return false;
                        }
                    }
                }
            }
        }
        return true;
    }

    public static EResult<Code> codeConcat(ExprContext xx, QExprId loc, Code first, Code second) {
        if (first.codeIsNone()) return EResult.ok(second);
        if (second.codeIsNone()) return EResult.ok(first);
        return xx.target.targetSeq(loc, TList.of(first, second));
    }

    public static EResult<Code> dropValue(ExprContext xx, QExprId loc, CodeValue cv) {
        return xx.target.targetDrop(dropContext(xx), loc, cv);
    }

    public static boolean isEResult(ExprContext xx, Type type) {
        return AspectLookup.getMaybe(
                                xx,
                                type,
                                GenTrivialIdentityAspects.TYPE_E_RESULT_DYNAMIC_IDENTITY,
                                TypeEResultDynamic.class)
                        .optIsSome()
                || AspectLookup.getMaybe(
                                xx,
                                type,
                                GenTrivialIdentityAspects.TYPE_E_RESULT_CONST_IDENTITY,
                                TypeEResultConst.class)
                        .optIsSome();
    }

    public static EResult<Code> discardValue(ExprContext xx, QExprId loc, CodeValue cv) {
        switch (cv.value()) {
            case Opt.Some<Value> v -> {
                if (isEResult(xx, v.value().valueType())) {
                    return EResult.err(loc, "An eresult is discarded: match it (ok, errs, mixed)");
                }
            }
            case Opt.None<Value> none -> {}
        }
        return dropValue(xx, loc, cv);
    }

    public static EResult<Code> dropBinding(ExprContext xx, QExprId loc, Binding binding) {
        return binding.bindingDrop(dropContext(xx), loc);
    }

    public static ExprContext dropContext(ExprContext xx) {
        var scope = new Scope(xx.vx, xx.scope.body);
        scope.pushAll(bodyBuiltinScope(xx));
        return new ExprContext(scope, xx.target, xx.vx, xx.importState, Opt.none(), xx.site);
    }

    public static EResult<CodeValue> typecheckConvert(ExprContext xx, QExprId loc, Type destType, CodeValue source) {
        if (source.value().optIsNone()) {
            return EResult.ok(source);
        }
        var erb = new Erb(loc);
        var sourceType = source.value().optUnwrap().valueType();
        CodeValue dest;
        if (sourceType.typeCanCastTo(xx, loc, destType)) {
            var castOpt = erb.mustErCv(sourceType.typeCastTo(xx, loc, source, destType));
            if (castOpt.optIsNone()) {
                return EResult.errs(erb.errors());
            }
            dest = castOpt.optUnwrap();
        } else if (destType.typeCanCastFrom(xx, loc, sourceType)) {
            var castOpt = erb.mustErCv(destType.typeCastFrom(xx, loc, source));
            if (castOpt.optIsNone()) {
                return EResult.errs(erb.errors());
            }
            dest = castOpt.optUnwrap();
        } else {
            return EResult.err(
                    loc,
                    "Incompatible types: source "
                            + sourceType.typeDesc()
                            + " cannot convert to dest "
                            + destType.typeDesc());
        }
        return EResult.ok(dest);
    }

    public static EResult<Target.JoinResult> joinDefault(ExprContext xx, QExprId loc, TList<Type> arrivals) {
        if (arrivals.isEmpty()) throw new IllegalArgumentException("joinDefault: no arrivals");
        for (int i = 0; i < arrivals.size(); i++) {
            var candidate = arrivals.get(i);
            boolean all = true;
            for (int j = 0; j < arrivals.size() && all; j++) {
                if (j == i) continue;
                var other = arrivals.get(j);
                all = other.typeCanCastTo(xx, loc, candidate) || candidate.typeCanCastFrom(xx, loc, other);
            }
            if (all) return EResult.ok(new Target.JoinResult(candidate, Opt.some((long) i)));
        }
        var descs = new StringBuilder();
        for (int i = 0; i < arrivals.size(); i++) {
            if (i > 0) descs.append(", ");
            descs.append(arrivals.get(i).typeDesc());
        }
        return EResult.err(loc, "Incompatible arrivals: no arrival type accepts every other arrival: " + descs);
    }

    public static TOrderedMap<ConstKey, Binding> bodyBuiltinScope(ExprContext xx) {
        if (xx.vx.ix.builtinScopeRootBinding.optIsNone()) {
            throw new IllegalStateException("bodyBuiltinScope called before initBuiltinScope");
        }
        if (xx.vx.ix.builtinScopeEntries.optIsSome()) return xx.vx.ix.builtinScopeEntries.optUnwrap();
        var rootBinding = xx.vx.ix.builtinScopeRootBinding.optUnwrap();
        var scopeEntries = new TOrderedMap<ConstKey, Binding>();
        scopeEntries.put(new ConstKey.Str(KEY_BUILTINS), rootBinding);
        xx.vx.ix.builtinScopeEntries = Opt.some(scopeEntries);
        return scopeEntries;
    }
}
