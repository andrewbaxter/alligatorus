package compilerxyz.main.eval;

import compilerxyz.main.eval.aspect.AspectLookup;
import compilerxyz.main.eval.builtin.BuiltinBodies;
import compilerxyz.main.eval.dynamic.DynRuntime;
import compilerxyz.main.eval.dynamic.TargetDynamic;
import compilerxyz.main.eval.expr.StagedExprCell;
import compilerxyz.main.eval.value.object.TypeObjectConst;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.eval.value.record.BindingRecord;
import compilerxyz.main.eval.value.record.Record;
import compilerxyz.main.eval.value.record.RecordField;
import compilerxyz.main.eval.value.source_function.SourceFunctionData;
import compilerxyz.main.eval.value.source_union.TypeSourceUnionDynamic;
import compilerxyz.main.eval.value.string.TypeStringConst;
import compilerxyz.main.gen.AspectBind;
import compilerxyz.main.gen.Binding;
import compilerxyz.main.gen.GenAspectBind;
import compilerxyz.main.gen.GenAspectBoolConst;
import compilerxyz.main.gen.GenAspectBoolDynamic;
import compilerxyz.main.gen.GenAspectField;
import compilerxyz.main.gen.GenAspectFunction;
import compilerxyz.main.gen.GenAspectNumericConst;
import compilerxyz.main.gen.GenAspectNumericDynamic;
import compilerxyz.main.gen.GenAspectOperatorAdd;
import compilerxyz.main.gen.GenAspectOperatorAnd;
import compilerxyz.main.gen.GenAspectOperatorBitNot;
import compilerxyz.main.gen.GenAspectOperatorDiv;
import compilerxyz.main.gen.GenAspectOperatorEq;
import compilerxyz.main.gen.GenAspectOperatorGe;
import compilerxyz.main.gen.GenAspectOperatorGt;
import compilerxyz.main.gen.GenAspectOperatorLe;
import compilerxyz.main.gen.GenAspectOperatorLt;
import compilerxyz.main.gen.GenAspectOperatorMod;
import compilerxyz.main.gen.GenAspectOperatorMul;
import compilerxyz.main.gen.GenAspectOperatorNe;
import compilerxyz.main.gen.GenAspectOperatorNeg;
import compilerxyz.main.gen.GenAspectOperatorOr;
import compilerxyz.main.gen.GenAspectOperatorShl;
import compilerxyz.main.gen.GenAspectOperatorShr;
import compilerxyz.main.gen.GenAspectOperatorSub;
import compilerxyz.main.gen.GenAspectOperatorUshr;
import compilerxyz.main.gen.GenAspectOperatorXor;
import compilerxyz.main.gen.GenAspectRecord;
import compilerxyz.main.gen.GenAspectSet;
import compilerxyz.main.gen.GenAspectType;
import compilerxyz.main.gen.GenAspectUnion;
import compilerxyz.main.gen.GenImportRequest;
import compilerxyz.main.gen.GenSourceSpecAbsolute;
import compilerxyz.main.gen.GenTrivialIdentityAspects;
import compilerxyz.main.gen.IfBranch;
import compilerxyz.main.gen.TargetCase;
import compilerxyz.main.gen.TryCatchClause;
import compilerxyz.main.gen.Value;
import compilerxyz.main.gen.codec.ArtifactExprCodec;
import compilerxyz.main.safejson.JsonValues;
import compilerxyz.main.syntax.BinaryOperator;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.annotations.BuiltinPath;
import compilerxyz.prelude.util.IOrderedMap;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public final class ConstEval {
    private ConstEval() {}

    public static final ConstKey PIPE_SELF_KEY = new ConstKey.Str("self");

    public static EResult<EvalRes> constEval(ExprContext xx, Expr expr) {
        var loc = exprLoc(xx, expr);
        var sited = expr.loc().site().optIsSome()
                ? new ExprContext(xx.scope, xx.target, xx.vx, xx.importState, xx.currentExceptionType, loc.site())
                : xx;
        return constEvalAt(sited, loc, expr);
    }

    public static QExprId exprLoc(ExprContext xx, Expr expr) {
        var stamped = expr.loc().site();
        if (stamped.optIsSome()) return expr.loc();
        return expr.loc().withSite(xx.site);
    }

    private static EResult<CodeValue> lowerValue(ExprContext xx, QExprId loc, Value value) {
        switch (value) {
            case Record record -> {
                var fields = new TOrderedMap<ConstKey, EResult<CodeValue>>();
                var erb = new Erb(loc);
                for (var entry : record.fields()) {
                    switch (entry.getValue()) {
                        case RecordField.Dynamic d -> {
                            if (!erb.errors().isEmpty()) return erb.failed();
                            return xx.target.targetLower(xx, loc, value);
                        }
                        case RecordField.EvalRes er -> {
                            var cvOpt = erb.mustEr(er.result());
                            if (cvOpt.optIsNone()) continue;
                            if (cvOpt.optUnwrap().value().optIsNone()) {
                                fields.put(entry.getKey(), er.result());
                                continue;
                            }
                            var innerOpt = erb.mustEr(lowerValue(
                                    xx, loc, cvOpt.optUnwrap().value().optUnwrap()));
                            if (innerOpt.optIsNone()) continue;
                            fields.put(entry.getKey(), EResult.ok(innerOpt.optUnwrap()));
                        }
                    }
                }
                if (!erb.errors().isEmpty()) return erb.failed();
                return EResult.ok(xx.target.targetRecord(xx, loc, Code.none(loc), fields));
            }
            default -> {
                return xx.target.targetLower(xx, loc, value);
            }
        }
    }

    public static EResult<EvalRes> constEvalAt(ExprContext xx, QExprId loc, Expr expr) {
        return switch (expr.variant()) {
            case Expr.Lowered lowered -> {
                yield switch (lowerValue(xx, loc, lowered.value().loweredValueValue())) {
                    case EResult.Ok<CodeValue> ok -> EResult.ok(EvalRes.of(ok.value(), xx.scope));
                    case EResult.Failed<CodeValue> f -> f.failedReerr();
                };
            }
            case Expr.ScopeUse p -> {
                var erb = new Erb(loc);
                var foundOpt = scopeUseEntry(xx, erb, p);
                if (foundOpt.optIsNone()) yield EResult.errs(erb.errors());
                var found = foundOpt.optUnwrap();
                var setter = new ScopeEntrySetter(found.entry().emission);
                var useOpt = erb.mustEr(found.entry().binding.bindingUse(xx, loc, setter, found.keyCode()));
                if (useOpt.optIsNone()) yield EResult.errs(erb.errors());
                yield EResult.ok(EvalRes.of(useOpt.optUnwrap(), xx.scope));
            }
            case Expr.Call p -> {
                var erb = new Erb(loc);
                int operandBase = xx.scope.levelCount();
                var fopt = constEvalOperandPending(xx, erb, p.func());
                var aopt = erb.mustCv(xx, constEvalOperand(xx, p.arg()));
                var pendingBlocks = operandPendingClose(xx, operandBase);
                if (fopt.optIsNone() || aopt.optIsNone()) yield EResult.errs(erb.errors());
                var operandCodes = new TList<Code>();
                var func = codeHoisted(loc, operandCodes, fopt.optUnwrap());
                var arg = codeHoisted(loc, operandCodes, aopt.optUnwrap());
                var callOut = callValues(xx, loc, erb, operandCodes, func, arg, pendingBlocks);
                if (callOut.optIsNone()) yield EResult.errs(erb.errors());
                yield EResult.ok(EvalRes.of(callOut.optUnwrap(), xx.scope));
            }
            case Expr.Pipe p -> {
                var erb = new Erb(loc);
                int operandBase = xx.scope.levelCount();
                var sopt = constEvalOperandPending(xx, erb, p.self());
                var fopt = constEvalOperandPending(xx, erb, p.func());
                var aopt = erb.mustCv(xx, constEvalOperand(xx, p.arg()));
                var pendingBlocks = operandPendingClose(xx, operandBase);
                if (sopt.optIsNone() || fopt.optIsNone() || aopt.optIsNone()) yield EResult.errs(erb.errors());
                var operandCodes = new TList<Code>();
                var selfElement = codeHoisted(loc, operandCodes, sopt.optUnwrap());
                var func = codeHoisted(loc, operandCodes, fopt.optUnwrap());
                var arg = codeHoisted(loc, operandCodes, aopt.optUnwrap());
                var argVal = (Opt.Some<Value>) arg.value();
                var argType = argVal.value().valueType();
                CodeValue combinedCv;
                var recordOpt = GenAspectRecord.getMaybe(xx, argType);
                if (recordOpt.optIsNone()) {
                    combinedCv = xx.target.targetRecord(
                            xx,
                            loc,
                            Code.none(loc),
                            ConstKey.indexed(TList.of(EResult.ok(selfElement), EResult.ok(arg))));
                } else {
                    var fieldCvs = recordOpt.optUnwrap().aspectRecordTakeFields(xx, loc, argVal.value());
                    for (var fieldRes : fieldCvs.values()) erb.mustDrain(fieldRes);
                    if (!erb.errors().isEmpty()) yield EResult.errs(erb.errors());
                    var fields = new TOrderedMap<ConstKey, EResult<CodeValue>>();
                    if (ConstKey.allInts(fieldCvs.keySet())) {
                        fields.put(ConstKey.ofIndex(0), EResult.ok(selfElement));
                        for (var entry : fieldCvs.entrySet()) {
                            fields.put(ConstKey.shiftInt(entry.getKey(), 1), entry.getValue());
                        }
                    } else {
                        if (fieldCvs.getOpt(PIPE_SELF_KEY).optIsSome()) {
                            erb.errPush("pipe: the argument record already has a 'self' field; the piped value takes"
                                    + " that field");
                            yield EResult.errs(erb.errors());
                        }
                        fields.put(PIPE_SELF_KEY, EResult.ok(selfElement));
                        for (var entry : fieldCvs.entrySet()) fields.put(entry.getKey(), entry.getValue());
                    }
                    combinedCv = xx.target.targetRecord(xx, loc, Code.none(loc), fields);
                }
                var callOut = callValues(xx, loc, erb, operandCodes, func, combinedCv, pendingBlocks);
                if (callOut.optIsNone()) yield EResult.errs(erb.errors());
                yield EResult.ok(EvalRes.of(callOut.optUnwrap(), xx.scope));
            }
            case Expr.Set e -> {
                var erb = new Erb(loc);
                var bopt = erb.mustCv(xx, constEvalOperand(xx, e.base()));
                var vopt = erb.mustCv(xx, constEvalOperand(xx, e.value()));
                if (bopt.optIsNone() || vopt.optIsNone()) yield EResult.errs(erb.errors());
                var base = bopt.optUnwrap();
                var value = vopt.optUnwrap();
                var bv = (Opt.Some<Value>) base.value();
                var baseType = bv.value().valueType();
                var setOpt = erb.mustEr(GenAspectSet.get(xx, loc, baseType));
                if (setOpt.optIsNone()) yield EResult.errs(erb.errors());
                var out = erb.mustErMaybeUnreachable(setOpt.optUnwrap().aspectSetSet(xx, loc, base, value));
                if (out.optIsNone()) yield EResult.errs(erb.errors());
                var setCv = out.optUnwrap();
                if (setCv.value().optIsSome()) {
                    erb.errPush("set: assignment must not yield a value");
                    yield EResult.errs(erb.errors());
                }
                yield EResult.ok(EvalRes.of(setCv, xx.scope));
            }
            case Expr.Field e -> {
                var erb = new Erb(loc);
                Opt<Expr.ScopeUse> suOpt =
                        switch (e.base().variant()) {
                            case Expr.ScopeUse su -> Opt.some(su);
                            case Expr.Bind b -> Opt.none();
                            case Expr.Import im -> Opt.none();
                            case Expr.ImportOverride o -> Opt.none();
                            case Expr.As a -> Opt.none();
                            case Expr.Call c -> Opt.none();
                            case Expr.Pipe pp -> Opt.none();
                            case Expr.Field f -> Opt.none();
                            case Expr.Loop lp -> Opt.none();
                            case Expr.Graft.Pending pg -> Opt.none();
                            case Expr.Graft.Evaluated g -> Opt.none();
                            case Expr.If i -> Opt.none();
                            case Expr.Labeled l -> Opt.none();
                            case Expr.Lowered l -> Opt.none();
                            case Expr.Lower l -> Opt.none();
                            case Expr.Match m -> Opt.none();
                            case Expr.OperatorBinary o -> Opt.none();
                            case Expr.OperatorUnary o -> Opt.none();
                            case Expr.Record r -> Opt.none();
                            case Expr.Return r -> Opt.none();
                            case Expr.Seq sq -> Opt.none();
                            case Expr.Set st -> Opt.none();
                            case Expr.Stage sg -> Opt.none();
                            case Expr.Try t -> Opt.none();
                            case Expr.Tuple t -> Opt.none();
                        };
                if (suOpt.optIsSome()) {
                    var su = suOpt.optUnwrap();
                    var fopt = erb.mustCv(xx, constEvalOperand(xx, e.key()));
                    if (fopt.optIsNone()) yield EResult.errs(erb.errors());
                    var field = fopt.optUnwrap();
                    if (!field.code().codeIsNone()) {
                        erb.errPush("Field: the key is a constant; it runs no code");
                        yield EResult.errs(erb.errors());
                    }
                    var keyOpt = erb.mustRes(Eval.extractConstKey(xx, ((Opt.Some<Value>) field.value()).value()));
                    if (keyOpt.optIsNone()) yield EResult.errs(erb.errors());
                    var foundOpt = scopeUseEntry(xx, erb, su);
                    if (foundOpt.optIsNone()) yield EResult.errs(erb.errors());
                    var found = foundOpt.optUnwrap();
                    Opt<BindingRecord> partsOpt =
                            switch (found.entry().binding) {
                                case BindingRecord br
                                when br.fields().getOpt(keyOpt.optUnwrap()).optIsSome() -> Opt.some(br);
                                default -> Opt.none();
                            };
                    if (partsOpt.optIsSome()) {
                        var br = partsOpt.optUnwrap();
                        var setter = new ScopeEntrySetter(found.entry().emission);
                        var useOpt = erb.mustErCv(br.fieldUse(xx, loc, setter, found.keyCode(), keyOpt.optUnwrap()));
                        if (useOpt.optIsNone()) yield EResult.errs(erb.errors());
                        yield EResult.ok(EvalRes.of(useOpt.optUnwrap(), xx.scope));
                    }
                }
                var bopt = erb.mustCv(xx, constEvalOperand(xx, e.base()));
                var fopt = erb.mustCv(xx, constEvalOperand(xx, e.key()));
                if (bopt.optIsNone() || fopt.optIsNone()) yield EResult.errs(erb.errors());
                var base = bopt.optUnwrap();
                var field = fopt.optUnwrap();
                if (!field.code().codeIsNone()) {
                    erb.errPush("Field: the key is a constant; it runs no code");
                    yield EResult.errs(erb.errors());
                }
                var keyOpt = erb.mustRes(Eval.extractConstKey(xx, ((Opt.Some<Value>) field.value()).value()));
                if (keyOpt.optIsNone()) yield EResult.errs(erb.errors());
                var bv = (Opt.Some<Value>) base.value();
                var baseType = bv.value().valueType();
                var aspectFieldOpt = erb.mustEr(GenAspectField.get(xx, loc, baseType));
                if (aspectFieldOpt.optIsNone()) yield EResult.errs(erb.errors());
                var aspectFieldField = aspectFieldOpt.optUnwrap();
                var primaryOpt = erb.mustErCv(aspectFieldField.aspectFieldField(xx, loc, base, keyOpt.optUnwrap()));
                if (primaryOpt.optIsNone()) yield EResult.errs(erb.errors());
                yield EResult.ok(EvalRes.of(primaryOpt.optUnwrap(), xx.scope));
            }
            case Expr.Bind ignored -> EResult.err(loc, "Bind expression must be directly inside a block");
            case Expr.ImportOverride ignored -> EResult.err(loc, "import_override must be directly inside a block");
            case Expr.Import im -> {
                var argErrors = new TList<ExprErr>();
                EvalRes argEv;
                switch (constEval(xx, im.arg())) {
                    case EResult.Ok<EvalRes> ok -> argEv = ok.value();
                    case EResult.Errs<EvalRes> f -> {
                        yield f.failedReerr();
                    }
                    case EResult.Mixed<EvalRes> m -> {
                        argErrors.addAll(m.failedErrors());
                        argEv = m.value();
                    }
                }
                xx.scope.adopt(argEv.scope());
                var argument = argEv.cv();
                var erb = new Erb(loc);
                if (argument.value().optIsNone()) {
                    erb.errPush("import: argument must have a compile-time value");
                    yield EResult.errs(erb.errors());
                }
                var argValue = argument.value().optUnwrap();
                var recordAspectOpt = GenAspectRecord.getMaybe(xx, argValue.valueType());
                if (recordAspectOpt.optIsNone()) {
                    erb.errPush("import: argument must be a record of source specs");
                    yield EResult.errs(erb.errors());
                }
                var takenFields = recordAspectOpt.optUnwrap().aspectRecordTakeFields(xx, loc, argValue);
                var requests = new TOrderedMap<ConstKey, ImportRequest>();
                for (var entry : takenFields.entrySet()) {
                    var key = entry.getKey();
                    var fieldOpt = erb.mustEr(entry.getValue());
                    if (fieldOpt.optIsNone()) continue;
                    var fieldCv = fieldOpt.optUnwrap();
                    var fieldConstOpt = fieldCv.value().optIsNone()
                            ? Opt.<TypeObjectConst>none()
                            : AspectLookup.getMaybe(
                                    xx,
                                    fieldCv.value().optUnwrap().valueType(),
                                    GenTrivialIdentityAspects.TYPE_OBJECT_CONST_IDENTITY,
                                    TypeObjectConst.class);
                    if (fieldConstOpt.optIsNone()
                            || !fieldConstOpt
                                    .optUnwrap()
                                    .typeAspectId()
                                    .equals(GenSourceSpecAbsolute.dynamicType()
                                            .pairedConst()
                                            .typeAspectId())) {
                        erb.errPush("import: entry '" + key.constKeyToCanonical() + "' is not a source spec");
                        continue;
                    }
                    var spec = MustCast.mustCast(
                            SourceSpecAbsolute.class,
                            MustCast.mustCast(
                                            ValueObjectConst.class,
                                            fieldCv.value().optUnwrap())
                                    .data());
                    var requestOpt = erb.mustEr(ImportOverrides.apply(xx, loc, spec));
                    if (requestOpt.optIsNone()) continue;
                    requests.put(key, requestOpt.optUnwrap());
                }
                if (!erb.errors().isEmpty()) yield EResult.errs(erb.errors());
                var keys = new TList<ConstKey>(requests.size());
                keys.addAll(requests.keySet());
                var outcomes = new TList<EResult<ImportRun.SpecOutcome>>(keys.size());
                if (keys.size() <= 1) {
                    for (var key : keys) {
                        outcomes.add(ImportRun.compileRequest(
                                xx, loc, requests.getOpt(key).optUnwrap()));
                    }
                } else {
                    var pool = Executors.newFixedThreadPool(Math.min(keys.size(), 16));
                    try {
                        var futures = new ArrayList<Future<EResult<ImportRun.SpecOutcome>>>(keys.size());
                        for (var key : keys) {
                            var request = requests.getOpt(key).optUnwrap();
                            futures.add(pool.submit(() -> ImportRun.compileRequest(xx, loc, request)));
                        }
                        for (var future : futures) {
                            try {
                                outcomes.add(future.get());
                            } catch (InterruptedException e) {
                                Thread.currentThread().interrupt();
                                throw new RuntimeException("import: interrupted", e);
                            } catch (ExecutionException e) {
                                var cause = e.getCause();
                                throw cause instanceof RuntimeException re
                                        ? re
                                        : new RuntimeException("import task failed", cause);
                            }
                        }
                    } finally {
                        pool.shutdown();
                    }
                }
                var fields = new TOrderedMap<ConstKey, RecordField>();
                for (var i = 0; i < keys.size(); i++) {
                    var key = keys.get(i);
                    var outcomeOpt = erb.mustEr(outcomes.get(i));
                    if (outcomeOpt.optIsNone()) continue;
                    var importValueOpt = erb.mustEr(ImportRun.outcomeValue(xx, loc, outcomeOpt.optUnwrap()));
                    if (importValueOpt.optIsNone()) continue;
                    fields.put(key, new RecordField.EvalRes(EResult.ok(importValueOpt.optUnwrap())));
                }
                if (!erb.errors().isEmpty()) yield EResult.errs(erb.errors());
                Value resultRecord = new Record(IOrderedMap.from(fields));
                var importEv = EvalRes.of(new CodeValue(argument.code(), EvalOutcome.ofValue(resultRecord)), xx.scope);
                if (argErrors.isEmpty()) yield EResult.ok(importEv);
                yield EResult.mixed(importEv, argErrors);
            }
            case Expr.Seq e -> constEvalSeq(xx, loc, e, false);
            case Expr.Stage e -> {
                var lowers = new TList<Expr>();
                findMatchedLowersInner(e.expr(), 0, 0, lowers);
                var grafts = new TList<Expr>();
                findMatchedGraftsInner(e.expr(), 0, grafts);
                var tree = xx.site.optIsSome()
                        ? new Expr(e.expr().loc().withSite(xx.site), e.expr().variant())
                        : e.expr();
                if (lowers.isEmpty() && grafts.isEmpty()) {
                    yield EResult.ok(EvalRes.of(new CodeValue(Code.none(loc), EvalOutcome.ofValue(tree)), xx.scope));
                }
                var stageErb = new Erb(loc);
                var values = new TList<CodeValue>(lowers.size());
                for (var inner : lowers) {
                    var cvOpt = stageErb.mustCv(xx, constEvalOperand(xx, inner));
                    if (cvOpt.optIsSome()) values.add(cvOpt.optUnwrap());
                }
                var graftValues = new TList<CodeValue>(grafts.size());
                for (var inner : grafts) {
                    var opt = stageErb.mustCv(xx, constEvalOperand(xx, inner));
                    if (opt.optIsSome()) graftValues.add(opt.optUnwrap());
                }
                if (!stageErb.errors().isEmpty()) yield EResult.errs(stageErb.errors());
                var staged = stageErb.mustErCv(
                        xx.target.targetStage(xx, loc, new StagedExprCell(tree), values, graftValues));
                if (staged.optIsNone()) yield EResult.errs(stageErb.errors());
                yield EResult.ok(EvalRes.of(staged.optUnwrap(), xx.scope));
            }
            case Expr.Lower lo -> constEval(xx, lo.expr());
            case Expr.Graft.Evaluated ev -> EResult.ok(EvalRes.of(ev.value(), xx.scope));
            case Expr.Graft.Pending ignored ->
                EResult.err(loc, "Graft outside of stage processing — its inner was never evaluated");
            case Expr.Tuple t -> {
                var erb = new Erb(loc);
                var elements = new TList<EResult<CodeValue>>(t.elements().size());
                var codes = new TList<Code>();
                int operandBase = xx.scope.levelCount();
                for (int ei = 0; ei < t.elements().size(); ei++) {
                    var elExpr = t.elements().get(ei);
                    var elOpt = erb.mustEr(
                            ei == t.elements().size() - 1
                                    ? elementResult(xx, constEvalOperand(xx, elExpr))
                                    : elementResultPending(xx, constEvalOperand(xx, elExpr)));
                    if (elOpt.optIsNone()) continue;
                    if (elOpt.optUnwrap().value().optIsNone()) {
                        erb.errors()
                                .add(new ExprErr(
                                        exprLoc(xx, elExpr),
                                        TList.of(new ExprSubErr.Opaque(
                                                "Tuple element yields no value (a statement, a block falling through without a return, or"
                                                        + " one never falling through: throw/panic); not valid in element"
                                                        + " position"))));
                        continue;
                    }
                    elements.add(EResult.ok(codeHoisted(loc, codes, elOpt.optUnwrap())));
                }
                var pendingBlocks = operandPendingClose(xx, operandBase);
                if (!erb.errors().isEmpty()) yield EResult.errs(erb.errors());
                var spliceOpt = blocksSplice(xx, loc, pendingBlocks, erb);
                if (spliceOpt.optIsNone()) yield EResult.errs(erb.errors());
                codes.add(spliceOpt.optUnwrap());
                yield switch (xx.target.targetSeq(loc, codes)) {
                    case EResult.Ok<Code> ok ->
                        EResult.ok(EvalRes.of(
                                xx.target.targetRecord(xx, loc, ok.value(), ConstKey.indexed(elements)), xx.scope));
                    case EResult.Failed<Code> f -> f.failedReerr();
                };
            }
            case Expr.Record r -> {
                var entries = new TOrderedMap<ConstKey, EResult<CodeValue>>();
                var codes = new TList<Code>();
                var erb = new Erb(loc);
                var errors = erb.errors();
                int operandBase = xx.scope.levelCount();
                for (int ei = 0; ei < r.entries().size(); ei++) {
                    var entry = r.entries().get(ei);
                    var kCvOpt = erb.mustEr(elementResult(xx, constEvalOperand(xx, entry.key())));
                    Opt<ConstKey> keyOpt = Opt.none();
                    if (kCvOpt.optIsSome()) {
                        var kCv = kCvOpt.optUnwrap();
                        if (!kCv.code().codeIsNone()) codes.add(kCv.code());
                        if (kCv.value().optIsNone()) {
                            errors.add(new ExprErr(
                                    loc, TList.of(new ExprSubErr.Opaque("Record: key has no compile-time value"))));
                        } else {
                            switch (Eval.extractConstKey(xx, kCv.value().optUnwrap())) {
                                case Result.Ok<ConstKey, String> ok -> keyOpt = Opt.some(ok.value());
                                case Result.Err<ConstKey, String> err ->
                                    errors.add(new ExprErr(loc, TList.of(new ExprSubErr.Opaque(err.error()))));
                            }
                        }
                    }
                    var valOpt = erb.mustEr(
                            ei == r.entries().size() - 1
                                    ? elementResult(xx, constEvalOperand(xx, entry.value()))
                                    : elementResultPending(xx, constEvalOperand(xx, entry.value())));
                    if (valOpt.optIsSome() && valOpt.optUnwrap().value().optIsNone()) {
                        errors.add(new ExprErr(
                                exprLoc(xx, entry.value()),
                                TList.of(new ExprSubErr.Opaque((keyOpt.optIsSome()
                                                ? "Record field '"
                                                        + keyOpt.optUnwrap().constKeyToCanonical() + "'"
                                                : "Record field")
                                        + " yields no value (a statement, a block falling through without a return, or"
                                        + " one never falling through: throw/panic); not valid in field position"))));
                    } else if (valOpt.optIsSome() && keyOpt.optIsSome()) {
                        entries.put(keyOpt.optUnwrap(), EResult.ok(codeHoisted(loc, codes, valOpt.optUnwrap())));
                    }
                }
                var pendingBlocks = operandPendingClose(xx, operandBase);
                if (!errors.isEmpty()) yield EResult.errs(errors);
                var spliceOpt = blocksSplice(xx, loc, pendingBlocks, erb);
                if (spliceOpt.optIsNone()) yield EResult.errs(erb.errors());
                codes.add(spliceOpt.optUnwrap());
                yield switch (xx.target.targetSeq(loc, codes)) {
                    case EResult.Ok<Code> ok ->
                        EResult.ok(EvalRes.of(xx.target.targetRecord(xx, loc, ok.value(), entries), xx.scope));
                    case EResult.Failed<Code> f -> f.failedReerr();
                };
            }
            case Expr.OperatorBinary e -> {
                var erb = new Erb(loc);
                int operandBase = xx.scope.levelCount();
                var bopt = constEvalOperandPending(xx, erb, e.base());
                Opt<CodeValue> ropt;
                if (bopt.optIsSome()
                        && (e.op() == BinaryOperator.AND || e.op() == BinaryOperator.OR)
                        && GenAspectBoolDynamic.getMaybe(
                                        xx, bopt.optUnwrap().value().optUnwrap().valueType())
                                .optIsSome()) {
                    var refScope = xx.scope.fork();
                    var refXx = new ExprContext(
                            refScope, xx.target, xx.vx, xx.importState, xx.currentExceptionType, xx.site);
                    ropt = erb.mustCv(refXx, constEvalOperand(refXx, e.reference()));
                    if (ropt.optIsSome()) {
                        var mergeRes = refScope.merge(xx, loc, TList.of(xx.scope));
                        if (mergeRes.optIsSome()) {
                            erb.errors().addAll(mergeRes.optUnwrap());
                            ropt = Opt.none();
                        } else {
                            xx.scope.adopt(refScope);
                        }
                    }
                } else {
                    ropt = erb.mustCv(xx, constEvalOperand(xx, e.reference()));
                }
                var pendingBlocks = operandPendingClose(xx, operandBase);
                if (bopt.optIsNone() || ropt.optIsNone()) yield EResult.errs(erb.errors());
                var base = bopt.optUnwrap();
                var bv = (Opt.Some<Value>) base.value();
                var reference = ropt.optUnwrap();
                var baseType = bv.value().valueType();
                if (reference.value().optIsSome()
                        && GenAspectNumericConst.getMaybe(xx, baseType).optIsSome()) {
                    var referenceType = reference.value().optUnwrap().valueType();
                    if (GenAspectNumericConst.getMaybe(xx, referenceType).optIsNone()
                            && GenAspectNumericDynamic.getMaybe(xx, referenceType)
                                    .optIsNone()) {
                        baseType = referenceType;
                    }
                }
                var out =
                        switch (e.op()) {
                            case ADD -> {
                                var aopt = erb.mustEr(GenAspectOperatorAdd.get(xx, loc, baseType));
                                if (aopt.optIsNone()) yield Opt.<CodeValue>none();
                                yield erb.mustErCv(aopt.optUnwrap().aspectOperatorAddAdd(xx, loc, base, reference));
                            }
                            case SUB -> {
                                var aopt = erb.mustEr(GenAspectOperatorSub.get(xx, loc, baseType));
                                if (aopt.optIsNone()) yield Opt.<CodeValue>none();
                                yield erb.mustErCv(aopt.optUnwrap().aspectOperatorSubSub(xx, loc, base, reference));
                            }
                            case MUL -> {
                                var aopt = erb.mustEr(GenAspectOperatorMul.get(xx, loc, baseType));
                                if (aopt.optIsNone()) yield Opt.<CodeValue>none();
                                yield erb.mustErCv(aopt.optUnwrap().aspectOperatorMulMul(xx, loc, base, reference));
                            }
                            case DIV -> {
                                var aopt = erb.mustEr(GenAspectOperatorDiv.get(xx, loc, baseType));
                                if (aopt.optIsNone()) yield Opt.<CodeValue>none();
                                yield erb.mustErCv(aopt.optUnwrap().aspectOperatorDivDiv(xx, loc, base, reference));
                            }
                            case MOD -> {
                                var aopt = erb.mustEr(GenAspectOperatorMod.get(xx, loc, baseType));
                                if (aopt.optIsNone()) yield Opt.<CodeValue>none();
                                yield erb.mustErCv(aopt.optUnwrap().aspectOperatorModMod(xx, loc, base, reference));
                            }
                            case AND -> {
                                var aopt = erb.mustEr(GenAspectOperatorAnd.get(xx, loc, baseType));
                                if (aopt.optIsNone()) yield Opt.<CodeValue>none();
                                yield erb.mustErCv(aopt.optUnwrap().aspectOperatorAndAnd(xx, loc, base, reference));
                            }
                            case OR -> {
                                var aopt = erb.mustEr(GenAspectOperatorOr.get(xx, loc, baseType));
                                if (aopt.optIsNone()) yield Opt.<CodeValue>none();
                                yield erb.mustErCv(aopt.optUnwrap().aspectOperatorOrOr(xx, loc, base, reference));
                            }
                            case XOR -> {
                                var aopt = erb.mustEr(GenAspectOperatorXor.get(xx, loc, baseType));
                                if (aopt.optIsNone()) yield Opt.<CodeValue>none();
                                yield erb.mustErCv(aopt.optUnwrap().aspectOperatorXorXor(xx, loc, base, reference));
                            }
                            case SHL -> {
                                var aopt = erb.mustEr(GenAspectOperatorShl.get(xx, loc, baseType));
                                if (aopt.optIsNone()) yield Opt.<CodeValue>none();
                                yield erb.mustErCv(aopt.optUnwrap().aspectOperatorShlShl(xx, loc, base, reference));
                            }
                            case SHR -> {
                                var aopt = erb.mustEr(GenAspectOperatorShr.get(xx, loc, baseType));
                                if (aopt.optIsNone()) yield Opt.<CodeValue>none();
                                yield erb.mustErCv(aopt.optUnwrap().aspectOperatorShrShr(xx, loc, base, reference));
                            }
                            case USHR -> {
                                var aopt = erb.mustEr(GenAspectOperatorUshr.get(xx, loc, baseType));
                                if (aopt.optIsNone()) yield Opt.<CodeValue>none();
                                yield erb.mustErCv(aopt.optUnwrap().aspectOperatorUshrUshr(xx, loc, base, reference));
                            }
                            case EQ -> {
                                var aopt = erb.mustEr(GenAspectOperatorEq.get(xx, loc, baseType));
                                if (aopt.optIsNone()) yield Opt.<CodeValue>none();
                                yield erb.mustErCv(aopt.optUnwrap().aspectOperatorEqEq(xx, loc, base, reference));
                            }
                            case NE -> {
                                var aopt = erb.mustEr(GenAspectOperatorNe.get(xx, loc, baseType));
                                if (aopt.optIsNone()) yield Opt.<CodeValue>none();
                                yield erb.mustErCv(aopt.optUnwrap().aspectOperatorNeNe(xx, loc, base, reference));
                            }
                            case LT -> {
                                var aopt = erb.mustEr(GenAspectOperatorLt.get(xx, loc, baseType));
                                if (aopt.optIsNone()) yield Opt.<CodeValue>none();
                                yield erb.mustErCv(aopt.optUnwrap().aspectOperatorLtLt(xx, loc, base, reference));
                            }
                            case LE -> {
                                var aopt = erb.mustEr(GenAspectOperatorLe.get(xx, loc, baseType));
                                if (aopt.optIsNone()) yield Opt.<CodeValue>none();
                                yield erb.mustErCv(aopt.optUnwrap().aspectOperatorLeLe(xx, loc, base, reference));
                            }
                            case GT -> {
                                var aopt = erb.mustEr(GenAspectOperatorGt.get(xx, loc, baseType));
                                if (aopt.optIsNone()) yield Opt.<CodeValue>none();
                                yield erb.mustErCv(aopt.optUnwrap().aspectOperatorGtGt(xx, loc, base, reference));
                            }
                            case GE -> {
                                var aopt = erb.mustEr(GenAspectOperatorGe.get(xx, loc, baseType));
                                if (aopt.optIsNone()) yield Opt.<CodeValue>none();
                                yield erb.mustErCv(aopt.optUnwrap().aspectOperatorGeGe(xx, loc, base, reference));
                            }
                        };
                if (out.optIsNone()) yield EResult.errs(erb.errors());
                var opOut = withPendingBlocks(xx, loc, erb, out.optUnwrap(), pendingBlocks);
                if (opOut.optIsNone()) yield EResult.errs(erb.errors());
                yield EResult.ok(EvalRes.of(opOut.optUnwrap(), xx.scope));
            }
            case Expr.OperatorUnary e -> {
                var erb = new Erb(loc);
                var bopt = erb.mustCv(xx, constEvalOperand(xx, e.base()));
                if (bopt.optIsNone()) yield EResult.errs(erb.errors());
                var base = bopt.optUnwrap();
                var bv = (Opt.Some<Value>) base.value();
                var baseType = bv.value().valueType();
                var out =
                        switch (e.op()) {
                            case NEG -> {
                                var aopt = erb.mustEr(GenAspectOperatorNeg.get(xx, loc, baseType));
                                if (aopt.optIsNone()) yield Opt.<CodeValue>none();
                                yield erb.mustErCv(aopt.optUnwrap().aspectOperatorNegNeg(xx, loc, base));
                            }
                            case BITNOT -> {
                                var aopt = erb.mustEr(GenAspectOperatorBitNot.get(xx, loc, baseType));
                                if (aopt.optIsNone()) yield Opt.<CodeValue>none();
                                yield erb.mustErCv(aopt.optUnwrap().aspectOperatorBitNotBitNot(xx, loc, base));
                            }
                        };
                if (out.optIsNone()) yield EResult.errs(erb.errors());
                yield EResult.ok(EvalRes.of(out.optUnwrap(), xx.scope));
            }
            case Expr.Loop e -> {
                int baseLevelCount = xx.scope.levelCount();
                var level = xx.scope.pushMergeLabeled();
                EResult<EvalRes> res;
                loopCompute:
                {
                    var erb = new Erb(loc);
                    var bodyScope = xx.scope.fork();
                    var bodyXx = new ExprContext(
                            bodyScope, xx.target, xx.vx, xx.importState, xx.currentExceptionType, xx.site);
                    var bodyResultKept = erb.mustErKeep(constEval(bodyXx, e.body()));
                    if (bodyResultKept.optIsNone()) {
                        res = EResult.errs(erb.errors());
                        break loopCompute;
                    }
                    var bodyEv = bodyResultKept.optUnwrap();
                    var bodyRanScope = bodyEv.scope();
                    var bodyCv = bodyEv.cv();
                    if (!bodyCv.controlEnded()) {
                        var others = new TList<Scope>();
                        others.add(xx.scope);
                        if (!erb.mustMerge(bodyRanScope.merge(xx, loc, others))) {
                            res = EResult.errs(erb.errors());
                            break loopCompute;
                        }
                        xx.scope.adopt(bodyRanScope);
                    }
                    if (bodyCv.value().optIsSome()) {
                        var dropOpt = erb.mustErMaybeUnreachable(Eval.discardValue(xx, loc, bodyCv));
                        if (dropOpt.optIsNone()) {
                            res = EResult.errs(erb.errors());
                            break loopCompute;
                        }
                        var droppedOpt = seqCode(xx, loc, erb, TList.of(bodyCv.code(), dropOpt.optUnwrap()));
                        if (droppedOpt.optIsNone()) {
                            res = EResult.errs(erb.errors());
                            break loopCompute;
                        }
                        bodyCv = new CodeValue(droppedOpt.optUnwrap(), EvalOutcome.NO_VALUE);
                    }
                    var out = erb.mustErMaybeUnreachable(xx.target.targetLoop(xx, loc, bodyCv));
                    if (out.optIsNone()) {
                        res = EResult.errs(erb.errors());
                        break loopCompute;
                    }
                    var loopRes = EvalRes.of(out.optUnwrap(), xx.scope);
                    res = erb.errors().isEmpty() ? EResult.ok(loopRes) : EResult.mixed(loopRes, erb.errors());
                }
                yield labeledConsume(xx, loc, level, baseLevelCount, res);
            }
            case Expr.Match e -> {
                int baseLevelCount = xx.scope.levelCount();
                var level = xx.scope.pushMergeLabeled();
                EResult<EvalRes> res;
                matchCompute:
                {
                    var erb = new Erb(loc);
                    var bopt = erb.mustCv(xx, constEvalOperand(xx, e.base()));
                    var ekopt = erb.mustCv(xx, constEvalOperand(xx, e.elementKey()));
                    if (bopt.optIsNone() || ekopt.optIsNone()) {
                        res = EResult.errs(erb.errors());
                        break matchCompute;
                    }
                    var base = bopt.optUnwrap();
                    var ekCv = ekopt.optUnwrap();
                    var ekv = (Opt.Some<Value>) ekCv.value();
                    var ekOpt = erb.mustRes(Eval.extractConstKey(xx, ekv.value()));
                    if (ekOpt.optIsNone()) {
                        res = EResult.errs(erb.errors());
                        break matchCompute;
                    }
                    var elementKey = ekOpt.optUnwrap();
                    var bv = (Opt.Some<Value>) base.value();
                    var baseType = bv.value().valueType();
                    var unionOpt = erb.mustEr(GenAspectUnion.get(xx, loc, baseType));
                    if (unionOpt.optIsNone()) {
                        res = EResult.errs(erb.errors());
                        break matchCompute;
                    }
                    var union = unionOpt.optUnwrap();
                    var variants = union.aspectUnionVariants();
                    var baseValue = new CodeValue(Code.none(loc), base.outcome());
                    var unionInst = TypeSourceUnionDynamic.unionOf(xx, baseType);
                    var active = new TList<Integer>();
                    if (unionInst.optIsSome()) {
                        active.addAll(unionInst.optUnwrap().active);
                    } else {
                        for (int i = 0; i < variants.size(); i++) active.add(i);
                    }
                    var caseTags = new TList<ConstKey>();
                    var caseIndices = new TList<Integer>();
                    boolean tagsFailed = false;
                    for (var c : e.cases()) {
                        var condOpt = erb.mustCv(xx, constEvalOperand(xx, c.condition()));
                        if (condOpt.optIsNone()) {
                            tagsFailed = true;
                            continue;
                        }
                        var cv = (Opt.Some<Value>) condOpt.optUnwrap().value();
                        var tagOpt = erb.mustRes(Eval.extractConstKey(xx, cv.value()));
                        if (tagOpt.optIsNone()) {
                            tagsFailed = true;
                            continue;
                        }
                        var tag = tagOpt.optUnwrap();
                        int found = -1;
                        for (int j = 0; j < variants.size(); j++) {
                            if (variants.get(j).key().equals(tag)) {
                                found = j;
                                break;
                            }
                        }
                        if (found < 0) {
                            erb.errPush("Match case tag '" + tag + "' not found in union");
                            tagsFailed = true;
                            continue;
                        }
                        if (!active.contains(found)) {
                            erb.errPush("Match case tag '" + tag + "' is not an active variant of the matched value");
                            tagsFailed = true;
                            continue;
                        }
                        caseTags.add(tag);
                        caseIndices.add(found);
                    }
                    if (tagsFailed) {
                        res = EResult.errs(erb.errors());
                        break matchCompute;
                    }
                    boolean exhaustive = true;
                    for (var idx : active) {
                        if (!caseIndices.contains(idx)) {
                            exhaustive = false;
                            break;
                        }
                    }
                    if (!exhaustive && e.fallback().optIsNone()) {
                        for (var idx : active) {
                            if (!caseIndices.contains(idx)) {
                                erb.errPush("Non-exhaustive match: missing case for tag '"
                                        + variants.get(idx).key() + "'");
                            }
                        }
                        res = EResult.errs(erb.errors());
                        break matchCompute;
                    }
                    if (exhaustive && e.fallback().optIsSome()) {
                        erb.errPush("Exhaustive match must not have a fallback");
                        res = EResult.errs(erb.errors());
                        break matchCompute;
                    }
                    if (e.fallback().optIsSome() && Eval.isEResult(xx, baseType)) {
                        erb.errPush("A match on an eresult names every variant (ok, errs, mixed): no fallback");
                        res = EResult.errs(erb.errors());
                        break matchCompute;
                    }
                    var initialScope = xx.scope.fork();
                    var branchScopes = new TList<Scope>();
                    var caseTests = new TList<CodeValue>(e.cases().size());
                    var arms = new TList<Arm>(e.cases().size() + 1);
                    boolean casesFailed = false;
                    for (int i = 0; i < e.cases().size(); i++) {
                        int variantIdx = caseIndices.get(i);
                        var caseScope = initialScope.fork();
                        var caseXx = new ExprContext(
                                caseScope, xx.target, xx.vx, xx.importState, xx.currentExceptionType, xx.site);
                        var testResOk = erb.mustEr(union.aspectUnionTest(caseXx, loc, baseValue, variantIdx));
                        if (testResOk.optIsNone()) {
                            casesFailed = true;
                            continue;
                        }
                        var testCv = testResOk.optUnwrap();
                        var payloadResOk = erb.mustEr(union.aspectUnionExtract(caseXx, loc, baseValue, variantIdx));
                        if (payloadResOk.optIsNone()) {
                            casesFailed = true;
                            continue;
                        }
                        var payloadBindResOk = erb.mustEr(bindValue(caseXx, loc, payloadResOk.optUnwrap()));
                        if (payloadBindResOk.optIsNone()) {
                            casesFailed = true;
                            continue;
                        }
                        var payloadBind = payloadBindResOk.optUnwrap();
                        var payloadEntry = caseScope.pushNamed(elementKey, payloadBind.binding());
                        var bodyResultKept = erb.mustErKeep(
                                constEval(caseXx, e.cases().get(i).body()));
                        if (bodyResultKept.optIsNone()) {
                            casesFailed = true;
                            continue;
                        }
                        var bodyEv = bodyResultKept.optUnwrap();
                        var caseRanScope = bodyEv.scope();
                        var bodyCv = bodyEv.cv();
                        if (bodyCv.value().optIsSome()) {
                            var exitOpt = erb.mustEr(xx.target.targetExitValue(caseXx, loc, bodyCv));
                            if (exitOpt.optIsNone()) {
                                casesFailed = true;
                                continue;
                            }
                            bodyCv = exitOpt.optUnwrap().cv();
                        }
                        var payloadSpliceOpt = blocksSplice(
                                caseXx, loc, payloadEntry.scopeLevelEmission().blocks(), erb);
                        if (payloadSpliceOpt.optIsNone()) {
                            casesFailed = true;
                            continue;
                        }
                        var payloadSplice = payloadSpliceOpt.optUnwrap();
                        var payloadDropOpt = entryDrop(xx, loc, erb, caseRanScope, payloadEntry, bodyCv);
                        if (payloadDropOpt.optIsNone()) {
                            casesFailed = true;
                            continue;
                        }
                        var bodySeq = seqCode(
                                xx,
                                loc,
                                erb,
                                TList.of(payloadBind.code(), bodyCv.code(), payloadDropOpt.optUnwrap(), payloadSplice));
                        if (bodySeq.optIsNone()) {
                            casesFailed = true;
                            continue;
                        }
                        bodyCv = new CodeValue(bodySeq.optUnwrap(), bodyCv.outcome());
                        popByBox(caseRanScope, payloadEntry);
                        if (!bodyCv.controlEnded()) branchScopes.add(caseRanScope);
                        caseTests.add(testCv);
                        arms.add(new Arm(armContext(xx, caseRanScope), bodyCv));
                    }
                    boolean hasFallback = false;
                    if (e.fallback().optIsSome()) {
                        fallbackBody:
                        {
                            var remaining = new TList<Integer>();
                            for (var idx : active) {
                                if (!caseIndices.contains(idx)) remaining.add(idx);
                            }
                            Type fallbackType = unionInst.optIsSome()
                                    ? unionInst.optUnwrap().withActiveVariants(remaining)
                                    : baseType;
                            var fallbackScope = initialScope.fork();
                            var fallbackXx = new ExprContext(
                                    fallbackScope, xx.target, xx.vx, xx.importState, xx.currentExceptionType, xx.site);
                            var fallbackValueResOk =
                                    erb.mustEr(Eval.typecheckConvert(fallbackXx, loc, fallbackType, baseValue));
                            if (fallbackValueResOk.optIsNone()) {
                                casesFailed = true;
                                break fallbackBody;
                            }
                            var fallbackBindResOk =
                                    erb.mustEr(bindValue(fallbackXx, loc, fallbackValueResOk.optUnwrap()));
                            if (fallbackBindResOk.optIsNone()) {
                                casesFailed = true;
                                break fallbackBody;
                            }
                            var fallbackBind = fallbackBindResOk.optUnwrap();
                            var fallbackEntry = fallbackScope.pushNamed(elementKey, fallbackBind.binding());
                            var fallbackResultKept = erb.mustErKeep(
                                    constEval(fallbackXx, e.fallback().optUnwrap()));
                            if (fallbackResultKept.optIsNone()) {
                                casesFailed = true;
                                break fallbackBody;
                            }
                            var fallbackEv = fallbackResultKept.optUnwrap();
                            var fallbackRanScope = fallbackEv.scope();
                            var fbCv = fallbackEv.cv();
                            if (fbCv.value().optIsSome()) {
                                var exitOpt = erb.mustEr(xx.target.targetExitValue(fallbackXx, loc, fbCv));
                                if (exitOpt.optIsNone()) {
                                    casesFailed = true;
                                    break fallbackBody;
                                }
                                fbCv = exitOpt.optUnwrap().cv();
                            }
                            var fallbackSpliceOpt = blocksSplice(
                                    fallbackXx,
                                    loc,
                                    fallbackEntry.scopeLevelEmission().blocks(),
                                    erb);
                            if (fallbackSpliceOpt.optIsNone()) {
                                casesFailed = true;
                                break fallbackBody;
                            }
                            var fallbackSplice = fallbackSpliceOpt.optUnwrap();
                            var fallbackDropOpt = entryDrop(xx, loc, erb, fallbackRanScope, fallbackEntry, fbCv);
                            if (fallbackDropOpt.optIsNone()) {
                                casesFailed = true;
                                break fallbackBody;
                            }
                            var fbSeq = seqCode(
                                    xx,
                                    loc,
                                    erb,
                                    TList.of(
                                            fallbackBind.code(),
                                            fbCv.code(),
                                            fallbackDropOpt.optUnwrap(),
                                            fallbackSplice));
                            if (fbSeq.optIsNone()) {
                                casesFailed = true;
                                break fallbackBody;
                            }
                            fbCv = new CodeValue(fbSeq.optUnwrap(), fbCv.outcome());
                            popByBox(fallbackRanScope, fallbackEntry);
                            if (!fbCv.controlEnded()) branchScopes.add(fallbackRanScope);
                            arms.add(new Arm(armContext(xx, fallbackRanScope), fbCv));
                            hasFallback = true;
                        }
                    }
                    if (casesFailed) {
                        res = EResult.errs(erb.errors());
                        break matchCompute;
                    }
                    var joinedOpt = joinArms(xx, loc, erb, arms);
                    if (joinedOpt.optIsNone()) {
                        res = EResult.errs(erb.errors());
                        break matchCompute;
                    }
                    var joined = joinedOpt.optUnwrap().arms();
                    var matchCases = new TList<TargetCase>(caseTests.size());
                    for (int i = 0; i < caseTests.size(); i++) {
                        matchCases.add(new TargetCase(caseTests.get(i), joined.get(i)));
                    }
                    Opt<CodeValue> fallbackCv = hasFallback ? Opt.some(joined.get(caseTests.size())) : Opt.none();
                    if (branchScopes.isEmpty()) {
                        xx.scope.adopt(initialScope);
                    } else {
                        var merged = branchScopes.get(0);
                        var rest = new TList<Scope>(branchScopes.size() - 1);
                        for (int i = 1; i < branchScopes.size(); i++) rest.add(branchScopes.get(i));
                        if (!erb.mustMerge(merged.merge(xx, loc, rest))) {
                            res = EResult.errs(erb.errors());
                            break matchCompute;
                        }
                        xx.scope.adopt(merged);
                    }
                    var out = erb.mustErMaybeUnreachable(xx.target.targetMatch(xx, loc, base, matchCases, fallbackCv));
                    if (out.optIsNone()) {
                        res = EResult.errs(erb.errors());
                        break matchCompute;
                    }
                    var outCv = out.optUnwrap();
                    var matchRes = EvalRes.of(outCv, xx.scope);
                    res = erb.errors().isEmpty() ? EResult.ok(matchRes) : EResult.mixed(matchRes, erb.errors());
                }
                yield labeledConsume(xx, loc, level, baseLevelCount, res);
            }
            case Expr.If e -> {
                int baseLevelCount = xx.scope.levelCount();
                var level = xx.scope.pushMergeLabeled();
                EResult<EvalRes> res;
                ifCompute:
                {
                    var erb = new Erb(loc);
                    var conditionsEvaluated = new TList<IfEval>();
                    boolean allConst = true;
                    boolean condsFailed = false;
                    for (var branch : e.conditions()) {
                        var condOpt = erb.mustCv(xx, constEvalOperand(xx, branch.condition()));
                        if (condOpt.optIsNone()) {
                            condsFailed = true;
                            continue;
                        }
                        var cond = condOpt.optUnwrap();
                        var cv = (Opt.Some<Value>) cond.value();
                        var condType = cv.value().valueType();
                        var boolAspect = GenAspectBoolConst.getMaybe(xx, condType);
                        if (boolAspect.optIsSome()) {
                            var val = boolAspect.optUnwrap().aspectBoolConstGet(cv.value());
                            conditionsEvaluated.add(new IfEval(val, cond, branch.body()));
                        } else {
                            allConst = false;
                            var convertedOpt = erb.mustErCv(xx.target.targetCondition(xx, loc, cond));
                            if (convertedOpt.optIsNone()) {
                                condsFailed = true;
                                continue;
                            }
                            conditionsEvaluated.add(new IfEval(false, convertedOpt.optUnwrap(), branch.body()));
                        }
                    }
                    if (condsFailed) {
                        res = EResult.errs(erb.errors());
                        break ifCompute;
                    }
                    if (allConst) {
                        var carriedParts = new TList<Code>();
                        for (var ie : conditionsEvaluated) {
                            carriedParts.add(ie.cond.code());
                            if (ie.val) {
                                var bodyResultKept = erb.mustErKeep(constEval(xx, ie.body));
                                if (bodyResultKept.optIsNone()) {
                                    res = EResult.errs(erb.errors());
                                    break ifCompute;
                                }
                                var bodyEv = bodyResultKept.optUnwrap();
                                var bodyOpt = e.else_().optIsSome()
                                        ? Opt.some(bodyEv.cv())
                                        : ifRequireNoValueWithoutElse(erb, bodyEv.cv());
                                if (bodyOpt.optIsNone()) {
                                    res = EResult.errs(erb.errors());
                                    break ifCompute;
                                }
                                var body = bodyOpt.optUnwrap();
                                carriedParts.add(body.code());
                                var bodySeq = seqCode(xx, loc, erb, carriedParts);
                                if (bodySeq.optIsNone()) {
                                    res = EResult.errs(erb.errors());
                                    break ifCompute;
                                }
                                var constRes =
                                        EvalRes.of(new CodeValue(bodySeq.optUnwrap(), body.outcome()), bodyEv.scope());
                                res = erb.errors().isEmpty()
                                        ? EResult.ok(constRes)
                                        : EResult.mixed(constRes, erb.errors());
                                break ifCompute;
                            }
                        }
                        if (e.else_().optIsSome()) {
                            var elseResultKept =
                                    erb.mustErKeep(constEval(xx, e.else_().optUnwrap()));
                            if (elseResultKept.optIsNone()) {
                                res = EResult.errs(erb.errors());
                                break ifCompute;
                            }
                            var elseEv = elseResultKept.optUnwrap();
                            var elseCv = elseEv.cv();
                            carriedParts.add(elseCv.code());
                            var elseSeq = seqCode(xx, loc, erb, carriedParts);
                            if (elseSeq.optIsNone()) {
                                res = EResult.errs(erb.errors());
                                break ifCompute;
                            }
                            var constRes =
                                    EvalRes.of(new CodeValue(elseSeq.optUnwrap(), elseCv.outcome()), elseEv.scope());
                            res = erb.errors().isEmpty() ? EResult.ok(constRes) : EResult.mixed(constRes, erb.errors());
                            break ifCompute;
                        }
                        var carriedSeq = seqCode(xx, loc, erb, carriedParts);
                        if (carriedSeq.optIsNone()) {
                            res = EResult.errs(erb.errors());
                            break ifCompute;
                        }
                        res = EResult.ok(
                                EvalRes.of(new CodeValue(carriedSeq.optUnwrap(), EvalOutcome.NO_VALUE), xx.scope));
                        break ifCompute;
                    }
                    var initialScope = xx.scope.fork();
                    var branchScopes = new TList<Scope>();
                    var arms = new TList<Arm>(conditionsEvaluated.size() + 1);
                    boolean branchesFailed = false;
                    for (var ie : conditionsEvaluated) {
                        var branchXx = new ExprContext(
                                initialScope.fork(),
                                xx.target,
                                xx.vx,
                                xx.importState,
                                xx.currentExceptionType,
                                xx.site);
                        var bodyResultKept = erb.mustErKeep(constEval(branchXx, ie.body));
                        if (bodyResultKept.optIsNone()) {
                            branchesFailed = true;
                            continue;
                        }
                        var bodyEv = bodyResultKept.optUnwrap();
                        if (!bodyEv.cv().controlEnded()) branchScopes.add(bodyEv.scope());
                        var bodyCvOpt = e.else_().optIsSome()
                                ? Opt.some(bodyEv.cv())
                                : ifRequireNoValueWithoutElse(erb, bodyEv.cv());
                        if (bodyCvOpt.optIsNone()) {
                            branchesFailed = true;
                            continue;
                        }
                        arms.add(new Arm(armContext(xx, bodyEv.scope()), bodyCvOpt.optUnwrap()));
                    }
                    if (e.else_().optIsSome()) {
                        elseBody:
                        {
                            var elseXx = new ExprContext(
                                    initialScope.fork(),
                                    xx.target,
                                    xx.vx,
                                    xx.importState,
                                    xx.currentExceptionType,
                                    xx.site);
                            var elseResultKept =
                                    erb.mustErKeep(constEval(elseXx, e.else_().optUnwrap()));
                            if (elseResultKept.optIsNone()) {
                                branchesFailed = true;
                                break elseBody;
                            }
                            var elseEv = elseResultKept.optUnwrap();
                            if (!elseEv.cv().controlEnded()) branchScopes.add(elseEv.scope());
                            arms.add(new Arm(armContext(xx, elseEv.scope()), elseEv.cv()));
                        }
                    } else {
                        branchScopes.add(initialScope.fork());
                    }
                    if (branchesFailed) {
                        res = EResult.errs(erb.errors());
                        break ifCompute;
                    }
                    var joinedOpt = joinArms(xx, loc, erb, arms);
                    if (joinedOpt.optIsNone()) {
                        res = EResult.errs(erb.errors());
                        break ifCompute;
                    }
                    var joined = joinedOpt.optUnwrap().arms();
                    var branches = new TList<IfBranch>(conditionsEvaluated.size());
                    for (int i = 0; i < conditionsEvaluated.size(); i++) {
                        branches.add(new IfBranch(conditionsEvaluated.get(i).cond, joined.get(i)));
                    }
                    Opt<CodeValue> elseCv =
                            e.else_().optIsSome() ? Opt.some(joined.get(conditionsEvaluated.size())) : Opt.none();
                    if (branchScopes.isEmpty()) {
                        xx.scope.adopt(initialScope);
                    } else {
                        var merged = branchScopes.get(0);
                        var rest = new TList<Scope>(branchScopes.size() - 1);
                        for (int i = 1; i < branchScopes.size(); i++) rest.add(branchScopes.get(i));
                        if (!erb.mustMerge(merged.merge(xx, loc, rest))) {
                            res = EResult.errs(erb.errors());
                            break ifCompute;
                        }
                        xx.scope.adopt(merged);
                    }
                    var out = erb.mustErMaybeUnreachable(xx.target.targetIf(xx, loc, branches, elseCv));
                    if (out.optIsNone()) {
                        res = EResult.errs(erb.errors());
                        break ifCompute;
                    }
                    var outCv = out.optUnwrap();
                    var ifRes = EvalRes.of(outCv, xx.scope);
                    res = erb.errors().isEmpty() ? EResult.ok(ifRes) : EResult.mixed(ifRes, erb.errors());
                }
                yield labeledConsume(xx, loc, level, baseLevelCount, res);
            }
            case Expr.As e -> {
                var erb = new Erb(loc);
                var bopt = erb.mustCv(xx, constEvalOperand(xx, e.base()));
                var topt = erb.mustCv(xx, constEvalOperand(xx, e.target()));
                if (bopt.optIsNone() || topt.optIsNone()) yield EResult.errs(erb.errors());
                var base = bopt.optUnwrap();
                var target = topt.optUnwrap();
                var tv = (Opt.Some<Value>) target.value();
                var targetMeta = tv.value().valueType();
                var aspectTypeOpt = erb.mustEr(GenAspectType.get(xx, loc, targetMeta));
                if (aspectTypeOpt.optIsNone()) yield EResult.errs(erb.errors());
                var targetType = aspectTypeOpt.optUnwrap().aspectTypeType(tv.value());
                var converted = erb.mustErCv(Eval.typecheckConvert(xx, loc, targetType, base));
                if (converted.optIsNone()) yield EResult.errs(erb.errors());
                yield EResult.ok(EvalRes.of(converted.optUnwrap(), xx.scope));
            }
            case Expr.Try e -> {
                if (e.catchClause().optIsNone() && e.finallyBlock().optIsNone()) {
                    yield EResult.err(loc, "Try requires at least one of catch/finally");
                }
                var erb = new Erb(loc);
                Opt<Type> bodyExcType;
                if (e.catchClause().optIsSome()) {
                    var catchObj = e.catchClause().optUnwrap();
                    var etCvOpt = erb.mustCv(xx, constEvalOperand(xx, catchObj.exceptionType()));
                    if (etCvOpt.optIsNone()) yield EResult.errs(erb.errors());
                    var etCv = etCvOpt.optUnwrap();
                    var etv = (Opt.Some<Value>) etCv.value();
                    var etMeta = etv.value().valueType();
                    var atOpt = erb.mustEr(GenAspectType.get(xx, loc, etMeta));
                    if (atOpt.optIsNone()) yield EResult.errs(erb.errors());
                    bodyExcType = Opt.some(atOpt.optUnwrap().aspectTypeType(etv.value()));
                } else {
                    bodyExcType = xx.currentExceptionType;
                }
                ScopeLevel.Finally finallyLevel = null;
                if (e.finallyBlock().optIsSome()) {
                    finallyLevel = xx.scope.pushFinally();
                }
                ScopeLevel.Catch catchLevel = null;
                JumpKey handlerKey = null;
                if (e.catchClause().optIsSome()) {
                    handlerKey = new JumpKey();
                    catchLevel = xx.scope.pushCatch(handlerKey);
                }
                var bodyXx = new ExprContext(xx.scope.fork(), xx.target, xx.vx, xx.importState, bodyExcType, xx.site);
                var bodyResultKept = erb.mustErKeep(constEval(bodyXx, e.body()));
                if (bodyResultKept.optIsNone()) {
                    if (catchLevel != null) {
                        popByBox(xx.scope, catchLevel);
                        catchErrors:
                        {
                            var catchObj = e.catchClause().optUnwrap();
                            var ceNameOpt = erb.mustCv(xx, constEvalOperand(xx, catchObj.bindingName()));
                            if (ceNameOpt.optIsNone()) break catchErrors;
                            var ceName = (Opt.Some<Value>) ceNameOpt.optUnwrap().value();
                            var ceKeyOpt = erb.mustRes(Eval.extractConstKey(xx, ceName.value()));
                            if (ceKeyOpt.optIsNone()) break catchErrors;
                            var ceBindingOpt =
                                    erb.mustEr(xx.target.targetInitialBind(xx, loc, bodyExcType.optUnwrap()));
                            if (ceBindingOpt.optIsNone()) break catchErrors;
                            var ceScope = xx.scope.fork();
                            ceScope.pushNamed(
                                    ceKeyOpt.optUnwrap(),
                                    ceBindingOpt.optUnwrap().binding());
                            var ceXx = new ExprContext(
                                    ceScope, xx.target, xx.vx, xx.importState, xx.currentExceptionType, xx.site);
                            erb.mustErKeep(constEval(ceXx, catchObj.body()));
                        }
                    }
                    yield EResult.errs(erb.errors());
                }
                var bodyEv = bodyResultKept.optUnwrap();
                var bodyRanScope = bodyEv.scope();
                var bodyCv = bodyEv.cv();
                Opt<Scope> catchEntry = Opt.none();
                if (catchLevel != null) {
                    popByBox(xx.scope, catchLevel);
                    popByBox(bodyRanScope, catchLevel);
                    var catchArrivals = catchLevel.landing.arrivals;
                    if (catchArrivals.isEmpty()) {
                        erb.errPush("catch handler is unreachable: nothing in the try body can throw (no exception"
                                + " site was registered through eval.exc_dest)");
                        yield EResult.errs(erb.errors());
                    }
                    var tryLevelCount = xx.scope.levelCount();
                    for (var arrival : catchArrivals) arrival.popToLevelCount(tryLevelCount);
                    var catchFirst = catchArrivals.get(0);
                    var catchRest = new TList<Scope>(catchArrivals.size() - 1);
                    for (int ai = 1; ai < catchArrivals.size(); ai++) catchRest.add(catchArrivals.get(ai));
                    if (!erb.mustMerge(catchFirst.merge(xx, loc, catchRest))) yield EResult.errs(erb.errors());
                    catchEntry = Opt.some(catchFirst);
                }
                Opt<TryCatchClause> catch_ = Opt.none();
                if (e.catchClause().optIsSome()) {
                    var catchObj = e.catchClause().optUnwrap();
                    var bnCvOpt = erb.mustCv(xx, constEvalOperand(xx, catchObj.bindingName()));
                    if (bnCvOpt.optIsNone()) yield EResult.errs(erb.errors());
                    var bnCv = bnCvOpt.optUnwrap();
                    var bnv = (Opt.Some<Value>) bnCv.value();
                    var bnCkOpt = erb.mustRes(Eval.extractConstKey(xx, bnv.value()));
                    if (bnCkOpt.optIsNone()) yield EResult.errs(erb.errors());
                    var catchScope = ((Opt.Some<Scope>) catchEntry).value();
                    var catchBindResOk = erb.mustEr(xx.target.targetInitialBind(xx, loc, bodyExcType.optUnwrap()));
                    if (catchBindResOk.optIsNone()) {
                        yield EResult.errs(erb.errors());
                    }
                    var catchBind = catchBindResOk.optUnwrap();
                    var payloadEntry = catchScope.pushNamed(bnCkOpt.optUnwrap(), catchBind.binding());
                    var catchXx = new ExprContext(
                            catchScope, xx.target, xx.vx, xx.importState, xx.currentExceptionType, xx.site);
                    var catchResultKept = erb.mustErKeep(constEval(catchXx, catchObj.body()));
                    if (catchResultKept.optIsNone()) {
                        yield EResult.errs(erb.errors());
                    }
                    var catchEv = catchResultKept.optUnwrap();
                    var catchRanScope = catchEv.scope();
                    var catchCv = catchEv.cv();
                    if (catchCv.value().optIsSome()) {
                        var exitOpt = erb.mustEr(xx.target.targetExitValue(catchXx, loc, catchCv));
                        if (exitOpt.optIsNone()) yield EResult.errs(erb.errors());
                        catchCv = exitOpt.optUnwrap().cv();
                    }
                    var payloadSpliceOpt = blocksSplice(
                            catchXx, loc, payloadEntry.scopeLevelEmission().blocks(), erb);
                    if (payloadSpliceOpt.optIsNone()) yield EResult.errs(erb.errors());
                    var payloadSplice = payloadSpliceOpt.optUnwrap();
                    var payloadDropOpt = entryDrop(xx, loc, erb, catchRanScope, payloadEntry, catchCv);
                    if (payloadDropOpt.optIsNone()) yield EResult.errs(erb.errors());
                    var catchSeq =
                            seqCode(xx, loc, erb, TList.of(catchCv.code(), payloadDropOpt.optUnwrap(), payloadSplice));
                    if (catchSeq.optIsNone()) yield EResult.errs(erb.errors());
                    catchCv = new CodeValue(catchSeq.optUnwrap(), catchCv.outcome());
                    popByBox(catchRanScope, payloadEntry);
                    boolean bodyFalls = !bodyCv.controlEnded();
                    boolean catchFalls = !catchCv.controlEnded();
                    if (bodyFalls
                            && catchFalls
                            && bodyCv.value().optIsSome() != catchCv.value().optIsSome()) {
                        erb.errPush("try: the body and the catch must both yield a value or neither");
                        yield EResult.errs(erb.errors());
                    }
                    var joinedOpt = joinArms(
                            xx,
                            loc,
                            erb,
                            TList.of(
                                    new Arm(armContext(xx, bodyRanScope), bodyCv),
                                    new Arm(armContext(xx, catchRanScope), catchCv)));
                    if (joinedOpt.optIsNone()) yield EResult.errs(erb.errors());
                    bodyCv = joinedOpt.optUnwrap().arms().get(0);
                    catchCv = joinedOpt.optUnwrap().arms().get(1);
                    if (bodyFalls && catchFalls) {
                        if (!erb.mustMerge(bodyRanScope.merge(xx, loc, TList.of(catchRanScope)))) {
                            yield EResult.errs(erb.errors());
                        }
                    } else if (catchFalls) {
                        bodyRanScope = catchRanScope;
                    }
                    catch_ = Opt.some(new TryCatchClause(catchBind.slot(), bodyExcType.optUnwrap(), catchCv));
                }
                xx.scope.adopt(bodyRanScope);
                Opt<Code> finallyNormal = Opt.none();
                if (finallyLevel != null) {
                    popByBox(xx.scope, finallyLevel);
                    var finExpr = ((Opt.Some<Expr>) e.finallyBlock()).value();
                    var normalOpt = constEvalFinally(xx, loc, finExpr, erb);
                    if (normalOpt.optIsNone()) yield EResult.errs(erb.errors());
                    var emission = finallyLevel.scopeLevelEmission();
                    var finallyBase = xx.scope.levelCount();
                    for (var pendingEntry : finallyLevel.landing.pending) {
                        var arrivals = pendingEntry.arrivals;
                        for (var arrival : arrivals) arrival.popToLevelCount(finallyBase);
                        var siteScope = arrivals.get(0);
                        var siteRest = new TList<Scope>(arrivals.size() - 1);
                        for (int ai = 1; ai < arrivals.size(); ai++) siteRest.add(arrivals.get(ai));
                        if (!erb.mustMerge(siteScope.merge(xx, loc, siteRest))) yield EResult.errs(erb.errors());
                        var siteXx = new ExprContext(
                                siteScope, xx.target, xx.vx, xx.importState, xx.currentExceptionType, xx.site);
                        var siteOpt = constEvalFinally(siteXx, loc, finExpr, erb);
                        if (siteOpt.optIsNone()) yield EResult.errs(erb.errors());
                        var nextOpt = erb.mustEr(ScopeChains.exitDest(siteXx, loc, pendingEntry.exit));
                        if (nextOpt.optIsNone()) yield EResult.errs(erb.errors());
                        var next = nextOpt.optUnwrap();
                        EResult<Code> nodeRes;
                        if (pendingEntry.exit.optIsSome()) {
                            nodeRes = xx.target.targetExitTrampoline(
                                    xx,
                                    loc,
                                    pendingEntry.self,
                                    pendingEntry.exit.optUnwrap().argument(),
                                    siteOpt.optUnwrap(),
                                    next.optUnwrap());
                        } else {
                            nodeRes = xx.target.targetExcCleanup(xx, loc, pendingEntry.self, siteOpt.optUnwrap(), next);
                        }
                        var nodeResOk = erb.mustEr(nodeRes);
                        if (nodeResOk.optIsNone()) {
                            yield EResult.errs(erb.errors());
                        }
                        emission.blocks().add(nodeResOk.optUnwrap());
                    }
                    finallyLevel.landing.pending.clear();
                    finallyNormal = Opt.some(normalOpt.optUnwrap());
                }
                var tryOpt = erb.mustErMaybeUnreachable(xx.target.targetTryCatchFinally(
                        xx,
                        loc,
                        bodyCv,
                        catch_,
                        handlerKey == null ? Opt.<JumpKey>none() : Opt.some(handlerKey),
                        finallyNormal));
                if (tryOpt.optIsNone()) yield EResult.errs(erb.errors());
                var tryCv = tryOpt.optUnwrap();
                Code tryCode = tryCv.code();
                if (finallyLevel != null) {
                    var finSpliceOpt = blocksSplice(
                            xx, loc, finallyLevel.scopeLevelEmission().blocks(), erb);
                    if (finSpliceOpt.optIsNone()) yield EResult.errs(erb.errors());
                    var finSplice = finSpliceOpt.optUnwrap();
                    var finSeq = seqCode(xx, loc, erb, TList.of(tryCode, finSplice));
                    if (finSeq.optIsNone()) yield EResult.errs(erb.errors());
                    tryCode = finSeq.optUnwrap();
                }
                if (catchLevel != null) {
                    var catchSpliceOpt = blocksSplice(
                            xx, loc, catchLevel.scopeLevelEmission().blocks(), erb);
                    if (catchSpliceOpt.optIsNone()) yield EResult.errs(erb.errors());
                    var catchSplice = catchSpliceOpt.optUnwrap();
                    var catchSeq = seqCode(xx, loc, erb, TList.of(tryCode, catchSplice));
                    if (catchSeq.optIsNone()) yield EResult.errs(erb.errors());
                    tryCode = catchSeq.optUnwrap();
                }
                var innerCv = new CodeValue(tryCode, tryCv.outcome());
                var res = EvalRes.of(innerCv, xx.scope);
                yield erb.errors().isEmpty() ? EResult.ok(res) : EResult.mixed(res, erb.errors());
            }
            case Expr.Labeled e -> {
                int baseLevelCount = xx.scope.levelCount();
                var level = xx.scope.pushLabeled(Opt.some(e.label()), e.returnStop(), false);
                yield labeledConsume(xx, loc, level, baseLevelCount, constEval(xx, e.inner()));
            }
            case Expr.Return e -> {
                var erb = new Erb(loc);
                CodeValue valCv;
                if (e.value().optIsSome()) {
                    var vevOpt = erb.mustErKeep(constEval(xx, e.value().optUnwrap()));
                    if (vevOpt.optIsNone()) yield EResult.errs(erb.errors());
                    var vev = vevOpt.optUnwrap();
                    xx.scope.adopt(vev.scope());
                    valCv = vev.cv();
                } else {
                    valCv = new CodeValue(Code.none(loc), EvalOutcome.NO_VALUE);
                }
                ScopeLevel.Labeled target = null;
                for (int i = xx.scope.levelCount() - 1; i >= 0 && target == null; i--) {
                    var level = xx.scope.levelAt(i);
                    switch (level) {
                        case ScopeLevel.Labeled lb -> {
                            if (e.label().optIsSome()) {
                                if (lb.label.optIsSome()
                                        && lb.label.optUnwrap().equals(e.label().optUnwrap())) {
                                    target = lb;
                                }
                            } else if (lb.returnStop) {
                                target = lb;
                            }
                        }
                        case ScopeLevel.Entry entry -> {}
                        case ScopeLevel.Temp temp -> {}
                        case ScopeLevel.Catch catch_ -> {}
                        case ScopeLevel.Finally finally_ -> {}
                    }
                }
                if (target == null) {
                    erb.errPush(
                            e.label().optIsSome()
                                    ? "return: no enclosing scope with label '"
                                            + e.label().optUnwrap() + "'"
                                    : "return: no enclosing control scope");
                    yield EResult.errs(erb.errors());
                }
                if (target.function) {
                    var retOpt = erb.mustErKeep(xx.target.targetReturnFunction(xx, loc, valCv));
                    if (retOpt.optIsNone()) yield EResult.errs(erb.errors());
                    valCv = retOpt.optUnwrap();
                }
                Opt<Value> retValue;
                switch (valCv.outcome()) {
                    case EvalOutcome.HasValue hv -> retValue = Opt.some(hv.value());
                    case EvalOutcome.ControlEnded ce -> {
                        var cv = new CodeValue(valCv.code(), EvalOutcome.CONTROL_ENDED);
                        var res = EvalRes.of(cv, xx.scope);
                        yield erb.errors().isEmpty() ? EResult.ok(res) : EResult.mixed(res, erb.errors());
                    }
                    case EvalOutcome.NoValue nv -> retValue = Opt.none();
                }
                Opt<Type> argument = Opt.none();
                if (retValue.optIsSome()) {
                    if (target.landing.sites != 0 && !target.landing.valued) {
                        erb.errPush("return: this return yields a value but an earlier return in the block does not");
                        yield EResult.errs(erb.errors());
                    }
                    var exitOpt0 = erb.mustEr(xx.target.targetExitValue(xx, loc, valCv));
                    if (exitOpt0.optIsNone()) yield EResult.errs(erb.errors());
                    var exitValue = exitOpt0.optUnwrap();
                    valCv = exitValue.cv();
                    switch (valCv.outcome()) {
                        case EvalOutcome.HasValue hv -> retValue = Opt.some(hv.value());
                        case EvalOutcome.NoValue nv -> throw new AssertionError("return conversion lost value");
                        case EvalOutcome.ControlEnded ce -> throw new AssertionError("return conversion lost value");
                    }
                    target.landing.valued = true;
                    if (exitValue.carries())
                        argument = Opt.some(retValue.optUnwrap().valueType());
                } else if (target.landing.sites != 0 && target.landing.valued) {
                    erb.errPush("return: this return yields no value but an earlier return in the block does");
                    yield EResult.errs(erb.errors());
                }
                target.landing.sites++;
                var destResOk = erb.mustEr(ScopeChains.exitDest(
                        xx,
                        loc,
                        Opt.some(new ScopeLevel.LabeledExit(
                                target, retValue.optIsSome() ? new JumpKey() : target.end, argument, retValue))));
                if (destResOk.optIsNone()) {
                    yield EResult.errs(erb.errors());
                }
                var dest = destResOk.optUnwrap().optUnwrap();
                var exitOpt = erb.mustEr(xx.target.targetExit(xx, loc, dest, argument, valCv));
                if (exitOpt.optIsNone()) yield EResult.errs(erb.errors());
                var cv = new CodeValue(exitOpt.optUnwrap(), EvalOutcome.CONTROL_ENDED);
                var res = EvalRes.of(cv, xx.scope);
                yield erb.errors().isEmpty() ? EResult.ok(res) : EResult.mixed(res, erb.errors());
            }
        };
    }

    private static Opt<CodeValue> callValues(
            ExprContext xx,
            QExprId loc,
            Erb erb,
            TList<Code> operandCodes,
            CodeValue func,
            CodeValue arg,
            TList<Code> pendingBlocks) {
        var fv = (Opt.Some<Value>) func.value();
        var funcType = fv.value().valueType();
        var aspectFnOpt = erb.mustEr(GenAspectFunction.get(xx, loc, funcType));
        if (aspectFnOpt.optIsNone()) return Opt.none();
        var aspectFn = aspectFnOpt.optUnwrap();
        var calleeExc = aspectFn.aspectFunctionExceptionType(xx, loc, func);
        var callOpt = erb.mustErMaybeUnreachable(aspectFn.aspectFunctionCall(xx, loc, func, arg));
        if (callOpt.optIsNone()) return Opt.none();
        Opt<CodeValue> wrapped;
        {
            var callCv = callOpt.optUnwrap();
            if (calleeExc.optIsNone()) {
                wrapped = Opt.some(callCv);
            } else {
                var excType = calleeExc.optUnwrap();
                if (xx.currentExceptionType.optIsNone()) {
                    erb.errPush(
                            "Cannot call a function that may throw from a function that did not declare an exception type");
                    wrapped = Opt.none();
                } else {
                    var exc = xx.currentExceptionType.optUnwrap();
                    var destResOk = erb.mustEr(ScopeChains.excDest(xx, loc));
                    if (destResOk.optIsNone()) {
                        wrapped = Opt.none();
                    } else {
                        var chainDest = destResOk.optUnwrap();
                        var siteKey = new JumpKey();
                        var blockRes =
                                erb.mustEr(xx.target.targetCastException(xx, loc, siteKey, excType, exc, chainDest));
                        if (blockRes.optIsNone()) {
                            wrapped = Opt.none();
                        } else if (blockRes.optUnwrap().optIsSome()) {
                            var skip = new JumpKey();
                            var opt = erb.mustEr(xx.target.targetJump(loc, skip));
                            var landOpt = erb.mustErMaybeUnreachable(xx.target.targetLand(xx, loc, skip, Opt.none()));
                            if (opt.optIsNone() || landOpt.optIsNone()) {
                                wrapped = Opt.none();
                            } else {
                                var wrappedOpt = erb.mustEr(xx.target.targetGuarded(loc, siteKey, callCv.code()));
                                if (wrappedOpt.optIsNone()) {
                                    wrapped = Opt.none();
                                } else {
                                    var fullOpt = seqCode(
                                            xx,
                                            loc,
                                            erb,
                                            TList.of(
                                                    wrappedOpt.optUnwrap(),
                                                    opt.optUnwrap(),
                                                    blockRes.optUnwrap().optUnwrap(),
                                                    landOpt.optUnwrap().code()));
                                    wrapped = fullOpt.optIsNone()
                                            ? Opt.none()
                                            : Opt.some(new CodeValue(fullOpt.optUnwrap(), callCv.outcome()));
                                }
                            }
                        } else {
                            if (chainDest.optIsNone()) {
                                wrapped = Opt.some(callCv);
                            } else {
                                var opt =
                                        erb.mustEr(xx.target.targetGuarded(loc, chainDest.optUnwrap(), callCv.code()));
                                if (opt.optIsNone()) {
                                    wrapped = Opt.none();
                                } else {
                                    wrapped = Opt.some(new CodeValue(opt.optUnwrap(), callCv.outcome()));
                                }
                            }
                        }
                    }
                }
            }
        }
        if (wrapped.optIsNone()) return Opt.none();
        var wrappedCv = wrapped.optUnwrap();
        if (operandCodes.isEmpty()) return withPendingBlocks(xx, loc, erb, wrappedCv, pendingBlocks);
        var codes = new TList<Code>();
        codes.addAll(operandCodes);
        codes.add(wrappedCv.code());
        var codeOpt = seqCode(xx, loc, erb, codes);
        if (codeOpt.optIsNone()) return Opt.none();
        var cv = new CodeValue(codeOpt.optUnwrap(), wrappedCv.outcome());
        return withPendingBlocks(xx, loc, erb, cv, pendingBlocks);
    }

    private static CodeValue codeHoisted(QExprId loc, TList<Code> codes, CodeValue cv) {
        if (!cv.code().codeIsNone()) codes.add(cv.code());
        return new CodeValue(Code.none(loc), cv.outcome());
    }

    private static EResult<CodeValue> elementResult(ExprContext xx, EResult<EvalRes> r) {
        return switch (r) {
            case EResult.Ok<EvalRes> ok -> {
                xx.scope.adopt(ok.value().scope());
                yield EResult.ok(ok.value().cv());
            }
            case EResult.Errs<EvalRes> f -> f.failedReerr();
            case EResult.Mixed<EvalRes> m -> {
                xx.scope.adopt(m.value().scope());
                var copied = new TList<ExprErr>();
                copied.addAll(m.failedErrors());
                yield EResult.mixed(m.value().cv(), copied);
            }
        };
    }

    public static EResult<EvalRes> constEvalSeq(ExprContext xx, QExprId loc, Expr.Seq e, boolean function) {
        var erb = new Erb(loc);
        int baseLevelCount = xx.scope.levelCount();
        var consumer = xx.scope.pushLabeled(Opt.<String>none(), e.returnStop(), function);
        var codes = new TList<Code>();
        var entries = new TList<ScopeLevel.Entry>();
        Opt<Value> lastVal = Opt.none();
        CodeValue pendingDiscard = null;
        QExprId pendingDiscardLoc = loc;
        boolean controlEnded = false;
        boolean failed = false;
        var sx = xx;
        for (var sub : e.exprs()) {
            if (controlEnded) {
                erb.errors()
                        .add(new ExprErr(
                                exprLoc(xx, sub),
                                TList.of(
                                        new ExprSubErr.Opaque("Unreachable: control flow ended at prior expression"))));
                continue;
            }
            if (pendingDiscard != null) {
                var dropOpt = erb.mustErMaybeUnreachable(Eval.discardValue(xx, pendingDiscardLoc, pendingDiscard));
                if (dropOpt.optIsNone()) {
                    failed = true;
                } else {
                    codes.add(dropOpt.optUnwrap());
                }
                pendingDiscard = null;
            }
            Opt<Expr.ImportOverride> overrideOpt =
                    switch (sub.variant()) {
                        case Expr.ImportOverride o -> Opt.some(o);
                        case Expr.Bind b -> Opt.none();
                        case Expr.Import im -> Opt.none();
                        case Expr.As a -> Opt.none();
                        case Expr.Call c -> Opt.none();
                        case Expr.Pipe p -> Opt.none();
                        case Expr.Field f -> Opt.none();
                        case Expr.Loop lp -> Opt.none();
                        case Expr.Graft.Pending p -> Opt.none();
                        case Expr.Graft.Evaluated g -> Opt.none();
                        case Expr.If i -> Opt.none();
                        case Expr.Labeled l -> Opt.none();
                        case Expr.Lowered l -> Opt.none();
                        case Expr.Lower l -> Opt.none();
                        case Expr.Match m -> Opt.none();
                        case Expr.OperatorBinary o -> Opt.none();
                        case Expr.OperatorUnary o -> Opt.none();
                        case Expr.Record r -> Opt.none();
                        case Expr.Return r -> Opt.none();
                        case Expr.ScopeUse s -> Opt.none();
                        case Expr.Seq s -> Opt.none();
                        case Expr.Set s -> Opt.none();
                        case Expr.Stage s -> Opt.none();
                        case Expr.Try t -> Opt.none();
                        case Expr.Tuple t -> Opt.none();
                    };
            if (overrideOpt.optIsSome()) {
                var overrideLoc = exprLoc(sx, sub);
                var overrideBody = overrideOpt.optUnwrap().body();
                var declaringIx = sx.vx.ix;
                var artOpt = erb.mustEr(ExprArtifacts.exprToArtifact(sx, overrideBody));
                if (artOpt.optIsNone()) return EResult.errs(erb.errors());
                var serialized = JsonValues.serialize(ArtifactExprCodec.toValue(artOpt.optUnwrap()));
                var keyText = declaringIx.currentSpec.sourceSpecAbsoluteSpecKey() + "\n" + serialized;
                String overrideKey;
                try {
                    overrideKey = HexFormat.of()
                            .formatHex(MessageDigest.getInstance("SHA-256")
                                    .digest(keyText.getBytes(StandardCharsets.UTF_8)));
                } catch (NoSuchAlgorithmException noSha) {
                    throw new RuntimeException("SHA-256 unavailable", noSha);
                }
                var parentState = sx.importState;
                var nextState =
                        declaringIx.gx.importStates.importStatesIntern(parentState, overrideKey, declaringIx.sourceId);
                if (declaringIx.gx.importOverrides.importOverridesRegistered(nextState)) {
                    sx = new ExprContext(xx.scope, xx.target, xx.vx, nextState, xx.currentExceptionType, xx.site);
                    continue;
                }
                var overrideSet = new DefinitionSet(declaringIx.defSetIdNext());
                var overrideFunction =
                        new SourceFunctionData("import_override", overrideSet, DynRuntime.freshUnique(sx.vx), "_0");
                overrideSet.functions.add(overrideFunction);
                var requestType = GenImportRequest.dynamicType();
                overrideFunction.argType = Opt.some(requestType);
                overrideFunction.retType = Opt.some(requestType);
                overrideFunction.implExpr = Opt.some(overrideBody);
                var builderVx = new EvalContext(declaringIx);
                var builderXx = new ExprContext(
                        new Scope(builderVx),
                        new TargetDynamic(Opt.none()),
                        builderVx,
                        parentState,
                        Opt.some(new TypeStringConst()),
                        Opt.some(overrideLoc));
                var finishErrors = overrideSet.finish(builderXx);
                if (finishErrors.optIsSome()) {
                    erb.errors().addAll(finishErrors.optUnwrap());
                    return EResult.errs(erb.errors());
                }
                declaringIx.gx.importOverrides.importOverridesRegister(
                        nextState, new ImportOverride(parentState, overrideSet, overrideFunction));
                sx = new ExprContext(xx.scope, xx.target, xx.vx, nextState, xx.currentExceptionType, xx.site);
                continue;
            }
            Opt<Expr.Bind> bindOpt =
                    switch (sub.variant()) {
                        case Expr.Bind b -> Opt.some(b);
                        case Expr.Import im -> Opt.none();
                        case Expr.ImportOverride o -> Opt.none();
                        case Expr.As a -> Opt.none();
                        case Expr.Call c -> Opt.none();
                        case Expr.Pipe pp -> Opt.none();
                        case Expr.Field f -> Opt.none();
                        case Expr.Loop lp -> Opt.none();
                        case Expr.Graft.Pending pg -> Opt.none();
                        case Expr.Graft.Evaluated g -> Opt.none();
                        case Expr.If i -> Opt.none();
                        case Expr.Labeled l -> Opt.none();
                        case Expr.Lowered l -> Opt.none();
                        case Expr.Lower l -> Opt.none();
                        case Expr.Match m -> Opt.none();
                        case Expr.OperatorBinary o -> Opt.none();
                        case Expr.OperatorUnary o -> Opt.none();
                        case Expr.Record r -> Opt.none();
                        case Expr.Return r -> Opt.none();
                        case Expr.ScopeUse su -> Opt.none();
                        case Expr.Seq sq -> Opt.none();
                        case Expr.Set st -> Opt.none();
                        case Expr.Stage sg -> Opt.none();
                        case Expr.Try t -> Opt.none();
                        case Expr.Tuple t -> Opt.none();
                    };
            if (bindOpt.optIsSome()) {
                var bind = bindOpt.optUnwrap();
                var bopt = erb.mustCv(xx, constEvalOperand(sx, bind.base()));
                var vevOpt = erb.mustErKeep(constEval(sx, bind.value()));
                if (vevOpt.optIsNone()) return EResult.errs(erb.errors());
                var vev = vevOpt.optUnwrap();
                xx.scope.adopt(vev.scope());
                if (bopt.optIsNone()) return EResult.errs(erb.errors());
                var base = bopt.optUnwrap();
                var value = vev.cv();
                if (base.value().optIsNone()) {
                    erb.errPush("Bind: base has no compile-time value");
                    return EResult.errs(erb.errors());
                }
                var ckOpt = erb.mustRes(Eval.extractConstKey(xx, base.value().optUnwrap()));
                if (ckOpt.optIsNone()) return EResult.errs(erb.errors());
                codes.add(base.code());
                if (value.value().optIsNone()) {
                    erb.errors()
                            .add(new ExprErr(
                                    exprLoc(xx, sub),
                                    TList.of(new ExprSubErr.Opaque(
                                            value.controlEnded()
                                                    ? "Cannot bind result of expression that ends control flow"
                                                    : "Cannot bind an expression that yields no value"))));
                    return EResult.errs(erb.errors());
                }
                var valType = value.value().optUnwrap().valueType();
                var bindAspectOpt = erb.mustEr(GenAspectBind.get(sx, exprLoc(sx, sub), valType));
                if (bindAspectOpt.optIsNone()) return EResult.errs(erb.errors());
                var brOpt = erb.mustEr(bindAspectOpt.optUnwrap().aspectBindBind(sx, exprLoc(sx, sub), value));
                if (brOpt.optIsNone()) return EResult.errs(erb.errors());
                var br = brOpt.optUnwrap();
                codes.add(br.code());
                entries.add(xx.scope.pushNamed(ckOpt.optUnwrap(), br.binding()));
            } else {
                var statementBase = xx.scope.levelCount();
                var revOpt = erb.mustErKeep(constEval(sx, sub));
                if (revOpt.optIsNone()) {
                    xx.scope.popToLevelCount(statementBase);
                    failed = true;
                    continue;
                }
                var rev = revOpt.optUnwrap();
                xx.scope.adopt(rev.scope());
                var r = rev.cv();
                codes.add(r.code());
                switch (r.outcome()) {
                    case EvalOutcome.ControlEnded ce -> {
                        controlEnded = true;
                        lastVal = Opt.none();
                        continue;
                    }
                    case EvalOutcome.NoValue nv -> {}
                    case EvalOutcome.HasValue hv -> {}
                }
                pendingDiscard = new CodeValue(Code.none(exprLoc(xx, sub)), r.outcome());
                pendingDiscardLoc = exprLoc(xx, sub);
            }
        }
        if (failed) return EResult.errs(erb.errors());
        if (pendingDiscard != null) {
            var dropOpt = erb.mustErMaybeUnreachable(Eval.discardValue(xx, pendingDiscardLoc, pendingDiscard));
            if (dropOpt.optIsNone()) return EResult.errs(erb.errors());
            codes.add(dropOpt.optUnwrap());
            pendingDiscard = null;
        }
        for (int i = entries.size() - 1; i >= 0; i--) {
            var top = xx.scope.levelTop();
            ScopeLevel.Entry current;
            switch (top) {
                case ScopeLevel.Entry en -> current = en;
                case ScopeLevel.Labeled lb ->
                    throw new AssertionError("seq unwind: top level is not the expected entry");
                case ScopeLevel.Temp t -> throw new AssertionError("seq unwind: top level is not the expected entry");
                case ScopeLevel.Catch c -> throw new AssertionError("seq unwind: top level is not the expected entry");
                case ScopeLevel.Finally f ->
                    throw new AssertionError("seq unwind: top level is not the expected entry");
            }
            if (current.scopeLevelEmission().id != entries.get(i).scopeLevelEmission().id) {
                throw new AssertionError("seq unwind: top level is not the expected entry");
            }
            var dropOpt = controlEnded
                    ? Opt.some(Code.none(loc))
                    : erb.mustEr(Eval.dropBinding(xx, loc, current.binding, xx.scope.levelCount() - 1));
            var spliceOpt = blocksSplice(xx, loc, current.scopeLevelEmission().blocks(), erb);
            xx.scope.pop();
            if (dropOpt.optIsNone() || spliceOpt.optIsNone()) {
                failed = true;
                continue;
            }
            codes.add(dropOpt.optUnwrap());
            codes.add(spliceOpt.optUnwrap());
        }
        if (failed) return EResult.errs(erb.errors());
        var seqOpt = erb.mustErMaybeUnreachable(xx.target.targetSeq(loc, codes));
        if (seqOpt.optIsNone()) return EResult.errs(erb.errors());
        var innerCv = new CodeValue(
                seqOpt.optUnwrap(),
                lastVal.optIsSome()
                        ? EvalOutcome.ofValue(lastVal.optUnwrap())
                        : (controlEnded ? EvalOutcome.CONTROL_ENDED : EvalOutcome.NO_VALUE));
        var innerRes = EvalRes.of(innerCv, xx.scope);
        return labeledConsume(
                xx,
                loc,
                consumer,
                baseLevelCount,
                erb.errors().isEmpty() ? EResult.ok(innerRes) : EResult.mixed(innerRes, erb.errors()));
    }

    @BuiltinPath(value = "eval.scope_with", scopeId = 5128L)
    public static EResult<CodeValue> scopeWith(
            ExprContext xx, QExprId loc, TOrderedMap<ConstKey, Binding> entries, StagedExprCell staged) {
        var exprAst = MustCast.mustCast(Expr.class, staged.value());
        var sited = new ExprContext(xx.scope, xx.target, xx.vx, xx.importState, xx.currentExceptionType, Opt.some(loc));
        var pushed = new TList<ScopeLevel.Entry>(entries.size());
        for (var entry : entries.entrySet()) pushed.add(xx.scope.pushNamed(entry.getKey(), entry.getValue()));
        var erb = new Erb(loc);
        var evOpt = erb.mustErKeep(constEvalAt(sited, exprAst.loc().withSite(sited.site), exprAst));
        if (evOpt.optIsNone()) return erb.failed();
        var ev = evOpt.optUnwrap();
        var ran = ev.scope();
        var cv = ev.cv();
        var parts = new TList<Code>();
        parts.add(cv.code());
        for (int i = pushed.size() - 1; i >= 0; i--) {
            var entry = pushed.get(i);
            var spliceOpt = blocksSplice(xx, loc, entry.scopeLevelEmission().blocks(), erb);
            var dropOpt = entryDrop(xx, loc, erb, ran, entry, cv);
            if (spliceOpt.optIsNone() || dropOpt.optIsNone()) return erb.failed();
            parts.add(dropOpt.optUnwrap());
            parts.add(spliceOpt.optUnwrap());
            popByBox(ran, entry);
        }
        var seqOpt = seqCode(xx, loc, erb, parts);
        if (seqOpt.optIsNone()) return erb.failed();
        return EResult.ok(new CodeValue(seqOpt.optUnwrap(), cv.outcome()));
    }

    @BuiltinPath(value = "eval.const_eval_function", scopeId = 5055L)
    public static EResult<CodeValue> constEvalFunction(ExprContext xx, StagedExprCell staged) {
        return BuiltinBodies.constEvalResult(constEvalFunctionBody(xx, MustCast.mustCast(Expr.class, staged.value())));
    }

    public static EResult<EvalRes> constEvalFunctionBody(ExprContext xx, Expr expr) {
        var loc = exprLoc(xx, expr);
        var sited = expr.loc().site().optIsSome()
                ? new ExprContext(xx.scope, xx.target, xx.vx, xx.importState, xx.currentExceptionType, loc.site())
                : xx;
        var res =
                switch (expr.variant()) {
                    case Expr.Seq seq -> constEvalSeq(sited, loc, seq, true);
                    default -> constEvalAt(sited, loc, expr);
                };
        var erb = new Erb(loc);
        var evOpt = erb.mustErKeep(res);
        if (evOpt.optIsNone()) return res;
        var ev = evOpt.optUnwrap();
        var codes = new TList<Code>();
        codes.add(ev.cv().code());
        boolean landings = false;
        for (int i = 0; i < sited.scope.levelCount(); i++) {
            var level = sited.scope.levelAt(i);
            if (level.scopeLevelEmission().blocksEmpty()) continue;
            landings = true;
            var spliceOpt = blocksSplice(sited, loc, level.scopeLevelEmission().blocks(), erb);
            if (spliceOpt.optIsNone()) return EResult.errs(erb.errors());
            codes.add(spliceOpt.optUnwrap());
        }
        if (!landings) return res;
        var seqOpt = erb.mustErMaybeUnreachable(sited.target.targetSeq(loc, codes));
        if (seqOpt.optIsNone()) return EResult.errs(erb.errors());
        var out = EvalRes.of(new CodeValue(seqOpt.optUnwrap(), ev.cv().outcome()), ev.scope());
        return erb.errors().isEmpty() ? EResult.ok(out) : EResult.mixed(out, erb.errors());
    }

    private record ScopeUseFound(ScopeLevel.Entry entry, Code keyCode) {}

    private static Opt<ScopeUseFound> scopeUseEntry(ExprContext xx, Erb erb, Expr.ScopeUse p) {
        var keyOpt = erb.mustCv(xx, constEvalOperand(xx, p.key()));
        if (keyOpt.optIsNone()) return Opt.none();
        var key = keyOpt.optUnwrap();
        var keyVal = (Opt.Some<Value>) key.value();
        var keyConstOpt = erb.mustRes(Eval.extractConstKey(xx, keyVal.value()));
        if (keyConstOpt.optIsNone()) return Opt.none();
        var ck = keyConstOpt.optUnwrap();
        var found = xx.scope.entryNamed(ck);
        if (found.optIsSome()) return Opt.some(new ScopeUseFound(found.optUnwrap(), key.code()));
        erb.errPush("No bound value with id [" + ck + "]");
        return Opt.none();
    }

    private static EResult<EvalRes> constEvalOperand(ExprContext xx, Expr expr) {
        int before = xx.scope.levelCount();
        var res = constEval(xx, expr);
        xx.scope.popToLevelCount(before);
        return res;
    }

    private static Opt<CodeValue> ifRequireNoValueWithoutElse(Erb erb, CodeValue cv) {
        if (cv.value().optIsNone()) return Opt.some(cv);
        erb.errPush("if: a branch yields a value but there is no else");
        return Opt.none();
    }

    private static Opt<Code> constEvalFinally(ExprContext xx, QExprId loc, Expr finExpr, Erb erb) {
        var finEvOpt = erb.mustErKeep(constEvalOperand(xx, finExpr));
        if (finEvOpt.optIsNone()) return Opt.none();
        var finEv = finEvOpt.optUnwrap();
        xx.scope.adopt(finEv.scope());
        var finCv = finEv.cv();
        if (finCv.controlEnded()) {
            erb.errPush("finally: the block must fall through");
            return Opt.none();
        }
        if (finCv.value().optIsNone()) return Opt.some(finCv.code());
        var dropOpt = erb.mustEr(Eval.discardValue(xx, loc, finCv));
        if (dropOpt.optIsNone()) return Opt.none();
        var drop = dropOpt.optUnwrap();
        if (drop.codeIsNone()) return Opt.some(finCv.code());
        return erb.mustEr(xx.target.targetSeq(loc, TList.of(finCv.code(), drop)));
    }

    private static Opt<CodeValue> constEvalOperandPending(ExprContext xx, Erb erb, Expr expr) {
        var opt = erb.mustCv(xx, constEvalOperand(xx, expr));
        if (opt.optIsNone()) return opt;
        var cv = opt.optUnwrap();
        if (cv.value().optIsSome()) xx.scope.pushTemp(cv.value().optUnwrap());
        return opt;
    }

    private static TList<Code> operandPendingClose(ExprContext xx, int operandBase) {
        var blocks = new TList<Code>();
        for (int i = operandBase; i < xx.scope.levelCount(); i++) {
            switch (xx.scope.levelAt(i)) {
                case ScopeLevel.Temp temp ->
                    blocks.addAll(temp.scopeLevelEmission().blocks());
                case ScopeLevel.Entry en ->
                    throw new AssertionError("pending operand close: level above the operand base is not a Temp");
                case ScopeLevel.Labeled lb ->
                    throw new AssertionError("pending operand close: level above the operand base is not a Temp");
                case ScopeLevel.Catch ca ->
                    throw new AssertionError("pending operand close: level above the operand base is not a Temp");
                case ScopeLevel.Finally fin ->
                    throw new AssertionError("pending operand close: level above the operand base is not a Temp");
            }
        }
        xx.scope.popToLevelCount(operandBase);
        return blocks;
    }

    private static Opt<CodeValue> withPendingBlocks(
            ExprContext xx, QExprId loc, Erb erb, CodeValue cv, TList<Code> blocks) {
        if (blocks.isEmpty()) return Opt.some(cv);
        var spliceOpt = blocksSplice(xx, loc, blocks, erb);
        if (spliceOpt.optIsNone()) return Opt.none();
        var splice = spliceOpt.optUnwrap();
        var code = seqCode(xx, loc, erb, TList.of(cv.code(), splice));
        if (code.optIsNone()) return Opt.none();
        return Opt.some(new CodeValue(code.optUnwrap(), cv.outcome()));
    }

    private static EResult<CodeValue> elementResultPending(ExprContext xx, EResult<EvalRes> r) {
        var res = elementResult(xx, r);
        CodeValue cv;
        switch (res) {
            case EResult.Ok<CodeValue> ok -> cv = ok.value();
            case EResult.Errs<CodeValue> f -> {
                return res;
            }
            case EResult.Mixed<CodeValue> m -> cv = m.value();
        }
        if (cv.value().optIsSome()) xx.scope.pushTemp(cv.value().optUnwrap());
        return res;
    }

    private static Opt<Code> entryDrop(
            ExprContext xx, QExprId loc, Erb erb, Scope ranScope, ScopeLevel.Entry entry, CodeValue bodyCv) {
        var top = ranScope.levelTop();
        ScopeLevel.Entry current;
        switch (top) {
            case ScopeLevel.Entry en -> current = en;
            case ScopeLevel.Labeled lb -> throw new AssertionError("entry drop: top level is not the expected entry");
            case ScopeLevel.Temp t -> throw new AssertionError("entry drop: top level is not the expected entry");
            case ScopeLevel.Catch c -> throw new AssertionError("entry drop: top level is not the expected entry");
            case ScopeLevel.Finally f -> throw new AssertionError("entry drop: top level is not the expected entry");
        }
        if (current.scopeLevelEmission().id != entry.scopeLevelEmission().id) {
            throw new AssertionError("entry drop: top level is not the expected entry");
        }
        if (bodyCv.controlEnded()) return Opt.some(Code.none(loc));
        var ranXx = new ExprContext(ranScope, xx.target, xx.vx, xx.importState, xx.currentExceptionType, xx.site);
        var dropResOk = erb.mustEr(Eval.dropBinding(ranXx, loc, current.binding, ranScope.levelCount() - 1));
        if (dropResOk.optIsNone()) {
            return Opt.none();
        }
        return Opt.some(dropResOk.optUnwrap());
    }

    private static void popByBox(Scope scope, ScopeLevel level) {
        var top = scope.pop();
        if (top.scopeLevelEmission().id != level.scopeLevelEmission().id) {
            throw new AssertionError("scope level pop does not match the owning level");
        }
    }

    private static EResult<AspectBind.BindResult> bindValue(ExprContext xx, QExprId loc, CodeValue cv) {
        return switch (GenAspectBind.get(xx, loc, cv.value().optUnwrap().valueType())) {
            case EResult.Ok<AspectBind> ok -> ok.value().aspectBindBind(xx, loc, cv);
            case EResult.Failed<AspectBind> f -> f.failedReerr();
        };
    }

    private static Opt<Code> seqCode(ExprContext xx, QExprId loc, Erb erb, TList<Code> parts) {
        return erb.mustEr(xx.target.targetSeq(loc, parts));
    }

    private static Opt<Code> blocksSplice(ExprContext xx, QExprId loc, TList<Code> blocks, Erb erb) {
        if (blocks.isEmpty()) return Opt.some(Code.none(loc));
        var skip = new JumpKey();
        var jumpOpt = erb.mustEr(xx.target.targetJump(loc, skip));
        var landOpt = erb.mustErMaybeUnreachable(xx.target.targetLand(xx, loc, skip, Opt.none()));
        if (jumpOpt.optIsNone() || landOpt.optIsNone()) return Opt.none();
        var parts = new TList<Code>();
        parts.add(jumpOpt.optUnwrap());
        parts.addAll(blocks);
        blocks.clear();
        parts.add(landOpt.optUnwrap().code());
        return seqCode(xx, loc, erb, parts);
    }

    private static ExprContext armContext(ExprContext xx, Scope scope) {
        return new ExprContext(scope, xx.target, xx.vx, xx.importState, xx.currentExceptionType, xx.site);
    }

    private static CodeValue siteValue(CodeValue land, Opt<Value> value, Opt<Type> argument) {
        if (argument.optIsSome()) return land;
        return switch (value) {
            case Opt.None<Value> none -> land;
            case Opt.Some<Value> some -> new CodeValue(land.code(), EvalOutcome.ofValue(some.value()));
        };
    }

    private record Arm(ExprContext xx, CodeValue cv) {}

    private record Joined(Opt<Type> join, TList<CodeValue> arms, boolean carries) {}

    private static Opt<Joined> joinArms(ExprContext xx, QExprId loc, Erb erb, TList<Arm> arms) {
        var types = new TList<Type>(arms.size());
        for (var arm : arms) {
            if (arm.cv().value().optIsSome())
                types.add(arm.cv().value().optUnwrap().valueType());
        }
        var out = new TList<CodeValue>(arms.size());
        if (types.isEmpty()) {
            for (var arm : arms) out.add(arm.cv());
            return Opt.some(new Joined(Opt.none(), out, false));
        }
        Type join;
        if (types.size() == 1) {
            join = types.get(0);
        } else {
            var rest = new TList<Type>(types.size() - 1);
            for (int i = 1; i < types.size(); i++) rest.add(types.get(i));
            var joinOpt = erb.mustEr(types.get(0).typeMerge(xx, loc, rest));
            if (joinOpt.optIsNone()) return Opt.none();
            join = joinOpt.optUnwrap();
        }
        boolean failed = false;
        boolean carries = false;
        for (var arm : arms) {
            if (arm.cv().value().optIsNone()) {
                out.add(arm.cv());
                continue;
            }
            CodeValue converted;
            if (types.size() == 1) {
                converted = arm.cv();
            } else {
                var convOpt = erb.mustErCv(Eval.typecheckConvert(arm.xx(), loc, join, arm.cv()));
                if (convOpt.optIsNone()) {
                    failed = true;
                    continue;
                }
                converted = convOpt.optUnwrap();
            }
            var exitOpt = erb.mustEr(xx.target.targetExitValue(arm.xx(), loc, converted));
            if (exitOpt.optIsNone()) {
                failed = true;
                continue;
            }
            carries |= exitOpt.optUnwrap().carries();
            out.add(exitOpt.optUnwrap().cv());
        }
        if (failed) return Opt.none();
        return Opt.some(new Joined(Opt.some(join), out, carries));
    }

    private static boolean mergeArrivals(
            ExprContext xx, QExprId loc, Erb erb, boolean fallsThrough, TList<Scope> arrivalScopes) {
        if (fallsThrough) {
            var mergeRes = xx.scope.merge(xx, loc, arrivalScopes);
            if (mergeRes.optIsSome()) {
                erb.errors().addAll(mergeRes.optUnwrap());
                return false;
            }
            return true;
        }
        var first = arrivalScopes.get(0);
        var rest = new TList<Scope>(arrivalScopes.size() - 1);
        for (int i = 1; i < arrivalScopes.size(); i++) rest.add(arrivalScopes.get(i));
        var mergeRes = first.merge(xx, loc, rest);
        if (mergeRes.optIsSome()) {
            erb.errors().addAll(mergeRes.optUnwrap());
            return false;
        }
        xx.scope.adopt(first);
        return true;
    }

    private static EResult<EvalRes> labeledConsume(
            ExprContext xx, QExprId loc, ScopeLevel.Labeled level, int baseLevelCount, EResult<EvalRes> innerResult) {
        var erb = new Erb(loc);
        var innerOpt = erb.mustErKeep(innerResult);
        if (innerOpt.optIsNone()) {
            xx.scope.popToLevelCount(baseLevelCount);
            return innerResult;
        }
        var inner = innerOpt.optUnwrap();
        xx.scope.adopt(inner.scope());
        var topLevelRaw = xx.scope.levelTop();
        ScopeLevel.Labeled top;
        switch (topLevelRaw) {
            case ScopeLevel.Labeled lb -> top = lb;
            case ScopeLevel.Entry en -> throw new AssertionError("labeledConsume: consumer level is not on top");
            case ScopeLevel.Temp t -> throw new AssertionError("labeledConsume: consumer level is not on top");
            case ScopeLevel.Catch c -> throw new AssertionError("labeledConsume: consumer level is not on top");
            case ScopeLevel.Finally f -> throw new AssertionError("labeledConsume: consumer level is not on top");
        }
        if (top.scopeLevelEmission().id != level.scopeLevelEmission().id) {
            throw new AssertionError("labeledConsume: consumer level is not on top");
        }
        xx.scope.pop();
        var innerCv = inner.cv();
        var arrivals = level.landing.arrivals;
        if (arrivals.size() != level.landing.sites) {
            throw new AssertionError("labeledConsume: a return site is still pending in an unresolved finally");
        }
        var blocks = level.scopeLevelEmission().blocks();
        boolean fallsThrough =
                switch (innerCv.outcome()) {
                    case EvalOutcome.ControlEnded ce -> false;
                    case EvalOutcome.NoValue nv -> true;
                    case EvalOutcome.HasValue hv -> true;
                };
        if (arrivals.isEmpty()) {
            var code = innerCv.code();
            if (!blocks.isEmpty()) {
                var parts = new TList<Code>();
                parts.add(code);
                if (fallsThrough) {
                    var jumpOpt = erb.mustEr(xx.target.targetJump(loc, level.end));
                    if (jumpOpt.optIsNone()) return EResult.errs(erb.errors());
                    parts.add(jumpOpt.optUnwrap());
                }
                parts.addAll(blocks);
                blocks.clear();
                var landOpt = erb.mustErMaybeUnreachable(xx.target.targetLand(xx, loc, level.end, Opt.none()));
                if (landOpt.optIsNone()) return EResult.errs(erb.errors());
                parts.add(landOpt.optUnwrap().code());
                var seqOpt = seqCode(xx, loc, erb, parts);
                if (seqOpt.optIsNone()) return EResult.errs(erb.errors());
                code = seqOpt.optUnwrap();
            }
            var res = EvalRes.of(new CodeValue(code, innerCv.outcome()), xx.scope);
            if (erb.errors().isEmpty()) return EResult.ok(res);
            return EResult.mixed(res, erb.errors());
        }
        if (fallsThrough && level.landing.valued && innerCv.value().optIsNone()) {
            erb.errPush("block: return sites yield a value but the end of the block is reachable without one");
            return EResult.errs(erb.errors());
        }
        if (fallsThrough && !level.landing.valued && innerCv.value().optIsSome()) {
            erb.errPush("block: return sites yield no value but the end of the block yields one");
            return EResult.errs(erb.errors());
        }
        var arrivalScopes = new TList<Scope>(arrivals.size());
        for (var a : arrivals) {
            a.scope().popToLevelCount(baseLevelCount);
            arrivalScopes.add(a.scope());
        }
        if (!level.landing.valued) {
            if (!mergeArrivals(xx, loc, erb, fallsThrough, arrivalScopes)) return EResult.errs(erb.errors());
            var parts = new TList<Code>();
            parts.add(innerCv.code());
            if (fallsThrough) {
                var jumpOpt = erb.mustEr(xx.target.targetJump(loc, level.end));
                if (jumpOpt.optIsNone()) return EResult.errs(erb.errors());
                parts.add(jumpOpt.optUnwrap());
            }
            parts.addAll(blocks);
            blocks.clear();
            var landOpt = erb.mustErMaybeUnreachable(xx.target.targetLand(xx, loc, level.end, Opt.none()));
            if (landOpt.optIsNone()) return EResult.errs(erb.errors());
            parts.add(landOpt.optUnwrap().code());
            var seqOpt = seqCode(xx, loc, erb, parts);
            if (seqOpt.optIsNone()) return EResult.errs(erb.errors());
            var res = EvalRes.of(new CodeValue(seqOpt.optUnwrap(), EvalOutcome.NO_VALUE), xx.scope);
            if (erb.errors().isEmpty()) return EResult.ok(res);
            return EResult.mixed(res, erb.errors());
        }
        Opt<Type> fallArgument = Opt.none();
        if (fallsThrough && innerCv.value().optIsSome()) {
            var exitResOk = erb.mustEr(xx.target.targetExitValue(xx, loc, innerCv));
            if (exitResOk.optIsNone()) {
                return EResult.errs(erb.errors());
            }
            var exitValue = exitResOk.optUnwrap();
            innerCv = exitValue.cv();
            if (exitValue.carries())
                fallArgument = Opt.some(innerCv.value().optUnwrap().valueType());
        }
        var arms = new TList<Arm>(arrivals.size() + 1);
        for (var a : arrivals) {
            var siteXx = armContext(xx, a.scope());
            var siteLandOpt = erb.mustErMaybeUnreachable(xx.target.targetLand(siteXx, loc, a.stub(), a.argument()));
            if (siteLandOpt.optIsNone()) return EResult.errs(erb.errors());
            arms.add(new Arm(siteXx, siteValue(siteLandOpt.optUnwrap(), a.value(), a.argument())));
        }
        var fallStub = new JumpKey();
        if (fallsThrough) {
            var fallLandOpt = erb.mustErMaybeUnreachable(xx.target.targetLand(xx, loc, fallStub, fallArgument));
            if (fallLandOpt.optIsNone()) return EResult.errs(erb.errors());
            arms.add(new Arm(xx, siteValue(fallLandOpt.optUnwrap(), innerCv.value(), fallArgument)));
        }
        var joinedOpt = joinArms(xx, loc, erb, arms);
        if (joinedOpt.optIsNone()) return EResult.errs(erb.errors());
        var joined = joinedOpt.optUnwrap();
        Opt<Type> argument = joined.carries() ? joined.join() : Opt.none();
        var stubs = new TList<Code>(arms.size());
        for (int i = 0; i < arms.size(); i++) {
            var stubOpt = erb.mustEr(xx.target.targetExit(
                    arms.get(i).xx(), loc, level.end, argument, joined.arms().get(i)));
            if (stubOpt.optIsNone()) return EResult.errs(erb.errors());
            stubs.add(stubOpt.optUnwrap());
        }
        if (!mergeArrivals(xx, loc, erb, fallsThrough, arrivalScopes)) return EResult.errs(erb.errors());
        var parts = new TList<Code>();
        if (fallsThrough) {
            var fallExitOpt = erb.mustEr(xx.target.targetExit(xx, loc, fallStub, fallArgument, innerCv));
            if (fallExitOpt.optIsNone()) return EResult.errs(erb.errors());
            parts.add(fallExitOpt.optUnwrap());
        } else {
            parts.add(innerCv.code());
        }
        parts.addAll(blocks);
        blocks.clear();
        parts.addAll(stubs);
        var landOpt = erb.mustErMaybeUnreachable(xx.target.targetLand(xx, loc, level.end, argument));
        if (landOpt.optIsNone()) return EResult.errs(erb.errors());
        parts.add(landOpt.optUnwrap().code());
        var seqOpt = seqCode(xx, loc, erb, parts);
        if (seqOpt.optIsNone()) return EResult.errs(erb.errors());
        var code = seqOpt.optUnwrap();
        Opt<Value> resultValue;
        if (argument.optIsSome()) {
            resultValue = landOpt.optUnwrap().value();
        } else if (level.landing.valued) {
            resultValue = joined.arms().get(0).value();
        } else {
            resultValue = Opt.none();
        }
        EvalOutcome outcome =
                resultValue.optIsSome() ? EvalOutcome.ofValue(resultValue.optUnwrap()) : EvalOutcome.NO_VALUE;
        var cv = new CodeValue(code, outcome);
        var res = EvalRes.of(cv, xx.scope);
        if (erb.errors().isEmpty()) return EResult.ok(res);
        return EResult.mixed(res, erb.errors());
    }

    private record IfEval(boolean val, CodeValue cond, Expr body) {}

    private static void findMatchedLowersInner(Expr expr, int sd, int ld, TList<Expr> out) {
        switch (expr.variant()) {
            case Expr.Lower lo -> {
                int newLd = ld + 1;
                if (newLd - sd == 1) {
                    out.add(lo.expr());
                } else {
                    findMatchedLowersInner(lo.expr(), sd, newLd, out);
                }
            }
            case Expr.Stage st -> findMatchedLowersInner(st.expr(), sd + 1, ld, out);
            case Expr.Import im -> findMatchedLowersInner(im.arg(), sd, ld, out);
            case Expr.ImportOverride o -> findMatchedLowersInner(o.body(), sd + 1, ld, out);
            case Expr.Graft.Pending p -> findMatchedLowersInner(p.expr(), sd, ld, out);
            case Expr.Graft.Evaluated ignored -> {}
            case Expr.Lowered ignored -> {}
            case Expr.ScopeUse su -> findMatchedLowersInner(su.key(), sd, ld, out);
            case Expr.Labeled lb -> findMatchedLowersInner(lb.inner(), sd, ld, out);
            case Expr.Return rt -> {
                if (rt.value().optIsSome()) findMatchedLowersInner(rt.value().optUnwrap(), sd, ld, out);
            }
            case Expr.As as -> {
                findMatchedLowersInner(as.base(), sd, ld, out);
                findMatchedLowersInner(as.target(), sd, ld, out);
            }
            case Expr.Call c -> {
                findMatchedLowersInner(c.func(), sd, ld, out);
                findMatchedLowersInner(c.arg(), sd, ld, out);
            }
            case Expr.Pipe p -> {
                findMatchedLowersInner(p.self(), sd, ld, out);
                findMatchedLowersInner(p.func(), sd, ld, out);
                findMatchedLowersInner(p.arg(), sd, ld, out);
            }
            case Expr.Bind b -> {
                findMatchedLowersInner(b.base(), sd, ld, out);
                findMatchedLowersInner(b.value(), sd, ld, out);
            }
            case Expr.Set s -> {
                findMatchedLowersInner(s.base(), sd, ld, out);
                findMatchedLowersInner(s.value(), sd, ld, out);
            }
            case Expr.Field f -> {
                findMatchedLowersInner(f.base(), sd, ld, out);
                findMatchedLowersInner(f.key(), sd, ld, out);
            }
            case Expr.Seq sq -> {
                for (var sub : sq.exprs()) findMatchedLowersInner(sub, sd, ld, out);
            }
            case Expr.Tuple t -> {
                for (var el : t.elements()) findMatchedLowersInner(el, sd, ld, out);
            }
            case Expr.Record r -> {
                for (var entry : r.entries()) {
                    findMatchedLowersInner(entry.key(), sd, ld, out);
                    findMatchedLowersInner(entry.value(), sd, ld, out);
                }
            }
            case Expr.If ifv -> {
                for (var b : ifv.conditions()) {
                    findMatchedLowersInner(b.condition(), sd, ld, out);
                    findMatchedLowersInner(b.body(), sd, ld, out);
                }
                if (ifv.else_().optIsSome()) {
                    findMatchedLowersInner(ifv.else_().optUnwrap(), sd, ld, out);
                }
            }
            case Expr.OperatorBinary o -> {
                findMatchedLowersInner(o.base(), sd, ld, out);
                findMatchedLowersInner(o.reference(), sd, ld, out);
            }
            case Expr.OperatorUnary o -> findMatchedLowersInner(o.base(), sd, ld, out);
            case Expr.Loop lp -> findMatchedLowersInner(lp.body(), sd, ld, out);
            case Expr.Match m -> {
                findMatchedLowersInner(m.base(), sd, ld, out);
                findMatchedLowersInner(m.elementKey(), sd, ld, out);
                for (var c : m.cases()) {
                    findMatchedLowersInner(c.condition(), sd, ld, out);
                    findMatchedLowersInner(c.body(), sd, ld, out);
                }
                if (m.fallback().optIsSome()) {
                    findMatchedLowersInner(m.fallback().optUnwrap(), sd, ld, out);
                }
            }
            case Expr.Try tr -> {
                findMatchedLowersInner(tr.body(), sd, ld, out);
                if (tr.catchClause().optIsSome()) {
                    var cs = tr.catchClause().optUnwrap();
                    findMatchedLowersInner(cs.bindingName(), sd, ld, out);
                    findMatchedLowersInner(cs.exceptionType(), sd, ld, out);
                    findMatchedLowersInner(cs.body(), sd, ld, out);
                }
                if (tr.finallyBlock().optIsSome()) {
                    findMatchedLowersInner(tr.finallyBlock().optUnwrap(), sd, ld, out);
                }
            }
        }
    }

    private static void findMatchedGraftsInner(Expr expr, int sd, TList<Expr> out) {
        switch (expr.variant()) {
            case Expr.Graft.Pending p -> {
                if (sd == 0) out.add(p.expr());
                else findMatchedGraftsInner(p.expr(), sd, out);
            }
            case Expr.Graft.Evaluated ignored -> {}
            case Expr.Stage st -> findMatchedGraftsInner(st.expr(), sd + 1, out);
            case Expr.Import im -> findMatchedGraftsInner(im.arg(), sd, out);
            case Expr.ImportOverride o -> findMatchedGraftsInner(o.body(), sd + 1, out);
            case Expr.Lower lo -> findMatchedGraftsInner(lo.expr(), sd, out);
            case Expr.Lowered ignored -> {}
            case Expr.ScopeUse su -> findMatchedGraftsInner(su.key(), sd, out);
            case Expr.Labeled lb -> findMatchedGraftsInner(lb.inner(), sd, out);
            case Expr.Return rt -> {
                if (rt.value().optIsSome()) findMatchedGraftsInner(rt.value().optUnwrap(), sd, out);
            }
            case Expr.As as -> {
                findMatchedGraftsInner(as.base(), sd, out);
                findMatchedGraftsInner(as.target(), sd, out);
            }
            case Expr.Call c -> {
                findMatchedGraftsInner(c.func(), sd, out);
                findMatchedGraftsInner(c.arg(), sd, out);
            }
            case Expr.Pipe p -> {
                findMatchedGraftsInner(p.self(), sd, out);
                findMatchedGraftsInner(p.func(), sd, out);
                findMatchedGraftsInner(p.arg(), sd, out);
            }
            case Expr.Bind b -> {
                findMatchedGraftsInner(b.base(), sd, out);
                findMatchedGraftsInner(b.value(), sd, out);
            }
            case Expr.Set s -> {
                findMatchedGraftsInner(s.base(), sd, out);
                findMatchedGraftsInner(s.value(), sd, out);
            }
            case Expr.Field f -> {
                findMatchedGraftsInner(f.base(), sd, out);
                findMatchedGraftsInner(f.key(), sd, out);
            }
            case Expr.Seq sq -> {
                for (var sub : sq.exprs()) findMatchedGraftsInner(sub, sd, out);
            }
            case Expr.Tuple t -> {
                for (var el : t.elements()) findMatchedGraftsInner(el, sd, out);
            }
            case Expr.Record r -> {
                for (var entry : r.entries()) {
                    findMatchedGraftsInner(entry.key(), sd, out);
                    findMatchedGraftsInner(entry.value(), sd, out);
                }
            }
            case Expr.If ifv -> {
                for (var b : ifv.conditions()) {
                    findMatchedGraftsInner(b.condition(), sd, out);
                    findMatchedGraftsInner(b.body(), sd, out);
                }
                if (ifv.else_().optIsSome()) {
                    findMatchedGraftsInner(ifv.else_().optUnwrap(), sd, out);
                }
            }
            case Expr.OperatorBinary o -> {
                findMatchedGraftsInner(o.base(), sd, out);
                findMatchedGraftsInner(o.reference(), sd, out);
            }
            case Expr.OperatorUnary o -> findMatchedGraftsInner(o.base(), sd, out);
            case Expr.Loop lp -> findMatchedGraftsInner(lp.body(), sd, out);
            case Expr.Match m -> {
                findMatchedGraftsInner(m.base(), sd, out);
                findMatchedGraftsInner(m.elementKey(), sd, out);
                for (var c : m.cases()) {
                    findMatchedGraftsInner(c.condition(), sd, out);
                    findMatchedGraftsInner(c.body(), sd, out);
                }
                if (m.fallback().optIsSome()) {
                    findMatchedGraftsInner(m.fallback().optUnwrap(), sd, out);
                }
            }
            case Expr.Try tr -> {
                findMatchedGraftsInner(tr.body(), sd, out);
                if (tr.catchClause().optIsSome()) {
                    var cs = tr.catchClause().optUnwrap();
                    findMatchedGraftsInner(cs.bindingName(), sd, out);
                    findMatchedGraftsInner(cs.exceptionType(), sd, out);
                    findMatchedGraftsInner(cs.body(), sd, out);
                }
                if (tr.finallyBlock().optIsSome()) {
                    findMatchedGraftsInner(tr.finallyBlock().optUnwrap(), sd, out);
                }
            }
        }
    }
}
