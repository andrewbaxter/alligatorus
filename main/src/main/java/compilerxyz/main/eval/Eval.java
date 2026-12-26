package compilerxyz.main.eval;

import compilerxyz.main.eval.value.bool.TypeBoolConst;
import compilerxyz.main.eval.value.numeric.Numerics;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.eval.value.record.Record;
import compilerxyz.main.eval.value.record.RecordField;
import compilerxyz.main.eval.value.string.TypeStringConst;
import compilerxyz.main.eval.value.unique.TypeUniqueConst;
import compilerxyz.main.gen.AspectDiscard;
import compilerxyz.main.gen.Binding;
import compilerxyz.main.gen.GenAspectConstKey;
import compilerxyz.main.gen.GenAspectDiscard;
import compilerxyz.main.gen.GenAspectRecord;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.annotations.BuiltinPath;
import compilerxyz.prelude.util.IOrderedMap;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;

public final class Eval {

    public static final String KEY_BUILTINS = "builtins";

    private Eval() {}

    public static EResult<ConstKey> extractConstKey(ExprContext xx, QExprId loc, Value v) {
        var type = v.valueType();
        var constKey = GenAspectConstKey.getMaybe(xx, type);
        if (constKey.optIsNone()) {
            return EResult.err(
                    loc,
                    "a " + type.typeDesc()
                            + " is not a key; keys are strings, integers, bools, uniques and records/tuples of keys");
        }
        return constKey.optUnwrap().aspectConstKeyGet(xx, loc, v);
    }

    public static Value constKeyValue(QExprId loc, ConstKey key) {
        return switch (key) {
            case ConstKey.Str constKey -> new ValueObjectConst(new TypeStringConst(), constKey.value());
            case ConstKey.Int constKey ->
                constKey.value().bitLength() < 64
                        ? Numerics.constValue(NumericKind.LONG, constKey.value().longValue())
                        : Numerics.constValue(
                                NumericKind.ULONG, constKey.value().longValue());
            case ConstKey.Bool constKey -> new ValueObjectConst(new TypeBoolConst(), constKey.value());
            case ConstKey.Uniq constKey -> new ValueObjectConst(new TypeUniqueConst(), constKey.value());
            case ConstKey.Record constKey -> {
                var fields = new TOrderedMap<ConstKey, RecordField>();
                for (var e : constKey.entries()) {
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
            case EResult.Ok<TList<EResult<CodeValue>>> result -> elements = result.value();
            case EResult.Failed<TList<EResult<CodeValue>>> result -> {
                return result.failedReerr();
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

    public static EResult<Code> codeConcat(ExprContext xx, QExprId loc, Code first, Code second) {
        if (first.codeIsNone()) return EResult.ok(second);
        if (second.codeIsNone()) return EResult.ok(first);
        return xx.target.targetSeq(loc, TList.of(first, second));
    }

    public static EResult<Opt<CodeValue>> dropValue(ExprContext xx, QExprId loc, CodeValue cv) {
        return dropValueAt(xx, loc, cv, xx.scope.levelCount());
    }

    public static EResult<Opt<CodeValue>> dropValueAt(ExprContext xx, QExprId loc, CodeValue cv, int dropLevel) {
        return xx.target.targetDrop(dropContext(xx, dropLevel), loc, cv);
    }

    public static EResult<Opt<CodeValue>> discardValue(ExprContext xx, QExprId loc, CodeValue cv) {
        if (cv.value().optIsSome()) {
            switch (GenAspectDiscard.getMaybe(xx, cv.value().optUnwrap().valueType())) {
                case Opt.Some<AspectDiscard> aspect -> {
                    return switch (aspect.value().aspectDiscardDiscard(xx, loc, cv)) {
                        case EResult.Ok<Code> result ->
                            EResult.ok(Opt.some(new CodeValue(result.value(), EvalOutcome.NO_VALUE)));
                        case EResult.Failed<Code> result -> result.failedReerr();
                    };
                }
                case Opt.None<AspectDiscard> aspect -> {}
            }
        }
        return dropValue(xx, loc, cv);
    }

    public static EResult<Opt<CodeValue>> dropBinding(ExprContext xx, QExprId loc, Binding binding, int dropLevel) {
        return binding.bindingDrop(dropContext(xx, dropLevel), loc);
    }

    @BuiltinPath(value = "eval.drop_seq", scopeId = 5142L)
    public static EResult<CodeValue> dropSeq(ExprContext xx, QExprId loc, TList<CodeValue> parts) {
        var codes = new TList<Code>(parts.size());
        EvalOutcome outcome = EvalOutcome.NO_VALUE;
        for (var part : parts) {
            if (part.value().optIsSome()) {
                return EResult.err(loc, "drop_seq: a drop part yields a value");
            }
            if (!part.code().codeIsNone()) codes.add(part.code());
            if (part.controlEnded()) {
                outcome = EvalOutcome.CONTROL_ENDED;
                break;
            }
        }
        if (codes.isEmpty()) return EResult.ok(new CodeValue(Code.none(loc), outcome));
        var finalOutcome = outcome;
        return switch (xx.target.targetSeq(loc, codes)) {
            case EResult.Ok<Code> result -> EResult.ok(new CodeValue(result.value(), finalOutcome));
            case EResult.Failed<Code> result -> result.failedReerr();
        };
    }

    private static ExprContext dropContext(ExprContext xx, int dropLevel) {
        var scope = xx.scope.dropView(dropLevel);
        return new ExprContext(scope, xx.target, xx.vx, xx.compileConfig, Opt.none(), xx.site);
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
