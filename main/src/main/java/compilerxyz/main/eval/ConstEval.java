package compilerxyz.main.eval;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.eval.builtin.BuiltinBodies;
import compilerxyz.main.eval.dynamic.DynRuntime;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.TargetDynamic;
import compilerxyz.main.eval.expr.StagedExprCell;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.eval.value.record.BindingRecord;
import compilerxyz.main.eval.value.record.Record;
import compilerxyz.main.eval.value.record.RecordField;
import compilerxyz.main.eval.value.source.SourceSpecs;
import compilerxyz.main.eval.value.source_function.SourceFunctionData;
import compilerxyz.main.eval.value.string.TypeStringConst;
import compilerxyz.main.gen.AspectState;
import compilerxyz.main.gen.Binding;
import compilerxyz.main.gen.GenArtifact;
import compilerxyz.main.gen.GenAspectBind;
import compilerxyz.main.gen.GenAspectBoolConst;
import compilerxyz.main.gen.GenAspectBoolDynamic;
import compilerxyz.main.gen.GenAspectField;
import compilerxyz.main.gen.GenAspectFunction;
import compilerxyz.main.gen.GenAspectLower;
import compilerxyz.main.gen.GenAspectMetadata;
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
import compilerxyz.main.gen.GenAspectPlace;
import compilerxyz.main.gen.GenAspectRecord;
import compilerxyz.main.gen.GenAspectSet;
import compilerxyz.main.gen.GenAspectState;
import compilerxyz.main.gen.GenAspectType;
import compilerxyz.main.gen.GenAspectUnion;
import compilerxyz.main.gen.GenAspectUnionConst;
import compilerxyz.main.gen.GenBuiltinPaths;
import compilerxyz.main.gen.GenImportRequest;
import compilerxyz.main.gen.GenSupplementInput;
import compilerxyz.main.gen.IfBranch;
import compilerxyz.main.gen.SupplementInput;
import compilerxyz.main.gen.Target;
import compilerxyz.main.gen.TargetCase;
import compilerxyz.main.gen.TryCatchClause;
import compilerxyz.main.gen.Value;
import compilerxyz.main.gen.codec.ArtifactExprCodec;
import compilerxyz.main.langhelp.ParkRequested;
import compilerxyz.main.safejson.JsonValues;
import compilerxyz.main.syntax.BinaryOperator;
import compilerxyz.prelude.annotations.BuiltinPath;
import compilerxyz.prelude.util.IOrderedMap;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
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
    private sealed interface ImportTaskOutcome {
        record Done(EResult<ImportRun.SpecOutcome> result) implements ImportTaskOutcome {}

        record Parked(ParkRequested park) implements ImportTaskOutcome {}
    }

    private ConstEval() {}

    public static final ConstKey PIPE_SELF_KEY = new ConstKey.Str("self");

    public static EResult<EvalRes> constEval(ExprContext xx, Expr expr) {
        var loc = exprLoc(xx, expr);
        var sited = expr.loc().site().optIsSome()
                ? new ExprContext(xx.scope, xx.target, xx.vx, xx.compileConfig, xx.currentExceptionType, loc.site())
                : xx;
        return constEvalAt(sited, loc, expr);
    }

    public static QExprId exprLoc(ExprContext xx, Expr expr) {
        var stamped = expr.loc().site();
        if (stamped.optIsSome()) return expr.loc();
        return expr.loc().withSite(xx.site);
    }

    public static EResult<CodeValue> lowerValue(ExprContext xx, QExprId loc, Value value) {
        var lower = GenAspectLower.getMaybe(xx, value.valueType());
        if (lower.optIsSome()) return lower.optUnwrap().aspectLowerLower(xx, loc, value);
        return xx.target.targetLower(xx, loc, value);
    }

    public static EResult<EvalRes> constEvalAt(ExprContext xx, QExprId loc, Expr expr) {
        return switch (expr.variant()) {
            case Expr.Lowered variant -> {
                yield switch (lowerValue(xx, loc, variant.value().loweredValueValue())) {
                    case EResult.Ok<CodeValue> result -> EResult.ok(EvalRes.of(result.value(), xx.scope));
                    case EResult.Failed<CodeValue> result -> result.failedReerr();
                };
            }
            case Expr.ScopeUse variant -> {
                var erb = new Erb(loc);
                var foundOpt = scopeUseEntry(xx, loc, erb, variant);
                if (foundOpt.optIsNone()) yield EResult.errs(erb.errors());
                var found = foundOpt.optUnwrap();
                var setter = new ScopeEntrySetter(found.entry().emission);
                var useOpt = erb.mustEr(found.entry().binding.bindingUse(xx, loc, setter, found.keyCode()));
                if (useOpt.optIsNone()) yield EResult.errs(erb.errors());
                yield EResult.ok(EvalRes.of(useOpt.optUnwrap(), xx.scope));
            }
            case Expr.Call variant -> {
                var erb = new Erb(loc);
                int operandBase = xx.scope.levelCount();
                var fopt = constEvalOperandPending(xx, erb, variant.func());
                var aopt = erb.mustCv(xx, constEvalOperand(xx, variant.arg()));
                var pendingBlocks = operandPendingClose(xx, operandBase);
                if (fopt.optIsNone() || aopt.optIsNone()) yield EResult.errs(erb.errors());
                var operandCodes = new TList<Code>();
                var func = codeHoisted(loc, operandCodes, fopt.optUnwrap());
                var arg = codeHoisted(loc, operandCodes, aopt.optUnwrap());
                var callOut = callValues(
                        xx, loc, erb, operandCodes, func, arg, Opt.none(), exprLoc(xx, variant.arg()), pendingBlocks);
                if (callOut.optIsNone()) yield EResult.errs(erb.errors());
                yield EResult.ok(EvalRes.of(callOut.optUnwrap(), xx.scope));
            }
            case Expr.Pipe variant -> {
                var erb = new Erb(loc);
                int operandBase = xx.scope.levelCount();
                var sopt = constEvalOperandPending(xx, erb, variant.self());
                var fopt = constEvalOperandPending(xx, erb, variant.func());
                var aopt = erb.mustCv(xx, constEvalOperand(xx, variant.arg()));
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
                var callOut = callValues(
                        xx,
                        loc,
                        erb,
                        operandCodes,
                        func,
                        combinedCv,
                        Opt.some(exprLoc(xx, variant.self())),
                        exprLoc(xx, variant.arg()),
                        pendingBlocks);
                if (callOut.optIsNone()) yield EResult.errs(erb.errors());
                yield EResult.ok(EvalRes.of(callOut.optUnwrap(), xx.scope));
            }
            case Expr.Set variant -> {
                var erb = new Erb(loc);
                int operandBase = xx.scope.levelCount();
                Opt<CodeValue> bopt;
                if (exprIsBindingPlace(variant.base())) {
                    bopt = erb.mustCv(xx, constEvalOperand(xx, variant.base()));
                    if (bopt.optIsSome() && bopt.optUnwrap().value().optIsSome()) {
                        xx.scope.pushPlace(bopt.optUnwrap().value().optUnwrap());
                    }
                } else {
                    bopt = constEvalOperandPending(xx, erb, variant.base());
                }
                var vopt = erb.mustCv(xx, constEvalOperand(xx, variant.value()));
                var pendingBlocks = operandPendingClose(xx, operandBase);
                if (bopt.optIsNone() || vopt.optIsNone()) yield EResult.errs(erb.errors());
                var base = bopt.optUnwrap();
                var value = vopt.optUnwrap();
                var bv = (Opt.Some<Value>) base.value();
                var baseType = bv.value().valueType();
                var setOpt = erb.mustEr(GenAspectSet.get(xx, loc, baseType));
                if (setOpt.optIsNone()) yield EResult.errs(erb.errors());
                var out = erb.mustEr(setOpt.optUnwrap().aspectSetSet(xx, loc, base, value));
                if (out.optIsNone()) yield EResult.errs(erb.errors());
                var setCv = out.optUnwrap();
                if (setCv.value().optIsSome()) {
                    erb.errPush("set: assignment must not yield a value");
                    yield EResult.errs(erb.errors());
                }
                var setOut = withPendingBlocks(xx, loc, erb, setCv, pendingBlocks);
                if (setOut.optIsNone()) yield EResult.errs(erb.errors());
                yield EResult.ok(EvalRes.of(setOut.optUnwrap(), xx.scope));
            }
            case Expr.Field variant -> {
                var erb = new Erb(loc);
                var suOpt = fieldBaseScopeUse(variant.base());
                if (suOpt.optIsSome()) {
                    var su = suOpt.optUnwrap();
                    var fopt = erb.mustCv(xx, constEvalOperand(xx, variant.key()));
                    if (fopt.optIsNone()) yield EResult.errs(erb.errors());
                    var field = fopt.optUnwrap();
                    if (!field.code().codeIsNone()) {
                        erb.errPush("Field: the key is a constant; it runs no code");
                        yield EResult.errs(erb.errors());
                    }
                    var keyOpt = erb.mustEr(Eval.extractConstKey(xx, loc, ((Opt.Some<Value>) field.value()).value()));
                    if (keyOpt.optIsNone()) yield EResult.errs(erb.errors());
                    var foundOpt = scopeUseEntry(xx, exprLoc(xx, variant.base()), erb, su);
                    if (foundOpt.optIsNone()) yield EResult.errs(erb.errors());
                    var found = foundOpt.optUnwrap();
                    Opt<BindingRecord> partsOpt = switch (found.entry().binding) {
                        case BindingRecord br
                        when br.fields().getOpt(keyOpt.optUnwrap()).optIsSome() -> Opt.some(br);
                        default -> Opt.none();
                    };
                    if (partsOpt.optIsSome()) {
                        var br = partsOpt.optUnwrap();
                        traceFieldUse(xx, loc, Opt.none(), keyOpt.optUnwrap(), field);
                        var setter = new ScopeEntrySetter(found.entry().emission);
                        var useOpt = erb.mustErCv(br.fieldUse(xx, loc, setter, found.keyCode(), keyOpt.optUnwrap()));
                        if (useOpt.optIsNone()) yield EResult.errs(erb.errors());
                        yield EResult.ok(EvalRes.of(useOpt.optUnwrap(), xx.scope));
                    }
                }
                var bopt = erb.mustCv(xx, constEvalOperand(xx, variant.base()));
                var fopt = erb.mustCv(xx, constEvalOperand(xx, variant.key()));
                if (bopt.optIsNone() || fopt.optIsNone()) yield EResult.errs(erb.errors());
                var base = bopt.optUnwrap();
                var field = fopt.optUnwrap();
                if (!field.code().codeIsNone()) {
                    erb.errPush("Field: the key is a constant; it runs no code");
                    yield EResult.errs(erb.errors());
                }
                var keyOpt = erb.mustEr(Eval.extractConstKey(xx, loc, ((Opt.Some<Value>) field.value()).value()));
                if (keyOpt.optIsNone()) yield EResult.errs(erb.errors());
                var bv = (Opt.Some<Value>) base.value();
                var baseType = bv.value().valueType();
                traceFieldUse(xx, loc, Opt.some(baseType), keyOpt.optUnwrap(), field);
                var aspectFieldOpt = erb.mustEr(GenAspectField.get(xx, loc, baseType));
                if (aspectFieldOpt.optIsNone()) yield EResult.errs(erb.errors());
                var aspectFieldField = aspectFieldOpt.optUnwrap();
                var primaryOpt = erb.mustErCv(aspectFieldField.aspectFieldField(xx, loc, base, keyOpt.optUnwrap()));
                if (primaryOpt.optIsNone()) yield EResult.errs(erb.errors());
                yield EResult.ok(EvalRes.of(primaryOpt.optUnwrap(), xx.scope));
            }
            case Expr.Bind variant -> EResult.err(loc, "Bind expression must be directly inside a block");
            case Expr.ImportOverride variant -> EResult.err(loc, "import_override must be directly inside a block");
            case Expr.RegisterMetadataSupplementer variant ->
                EResult.err(loc, "register_metadata_supplementer must be directly inside a block");
            case Expr.Import variant -> {
                var argErrors = new TList<ExprErr>();
                EvalRes argEv;
                switch (constEval(xx, variant.arg())) {
                    case EResult.Ok<EvalRes> result -> argEv = result.value();
                    case EResult.Errs<EvalRes> result -> {
                        yield result.failedReerr();
                    }
                    case EResult.Mixed<EvalRes> result -> {
                        argErrors.addAll(result.failedErrors());
                        argEv = result.value();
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
                    if (fieldCv.value().optIsNone()) {
                        erb.errPush("import: entry '" + key.constKeyToCanonical() + "' has no value");
                        continue;
                    }
                    var specOpt = erb.mustEr(SourceSpecs.constSpec(
                            xx, loc, fieldCv.value().optUnwrap(), "import: entry '" + key.constKeyToCanonical() + "'"));
                    if (specOpt.optIsNone()) continue;
                    var spec = specOpt.optUnwrap();
                    var requestOpt = erb.mustEr(CompileConfigRegistry.importApply(xx, loc, spec));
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
                    var pool = Executors.newFixedThreadPool(
                            Math.min(keys.size(), Runtime.getRuntime().availableProcessors()));
                    try {
                        var futures = new ArrayList<Future<ImportTaskOutcome>>(keys.size());
                        for (var key : keys) {
                            var request = requests.getOpt(key).optUnwrap();
                            futures.add(pool.submit(() -> {
                                try {
                                    return new ImportTaskOutcome.Done(ImportRun.compileRequest(xx, loc, request));
                                } catch (ParkRequested e) {
                                    return new ImportTaskOutcome.Parked(e);
                                }
                            }));
                        }
                        for (var future : futures) {
                            ImportTaskOutcome outcome;
                            try {
                                outcome = future.get();
                            } catch (InterruptedException e) {
                                Thread.currentThread().interrupt();
                                throw new RuntimeException("import: interrupted", e);
                            } catch (ExecutionException e) {
                                throw new RuntimeException("import task failed", e.getCause());
                            }
                            switch (outcome) {
                                case ImportTaskOutcome.Done outcomeVariant -> outcomes.add(outcomeVariant.result());
                                case ImportTaskOutcome.Parked outcomeVariant -> throw outcomeVariant.park();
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
            case Expr.Seq variant -> constEvalSeq(xx, loc, variant, false);
            case Expr.Stage variant -> {
                var lowers = new TList<Expr>();
                findMatchedLowersInner(variant.expr(), 0, 0, lowers);
                var grafts = new TList<Expr>();
                findMatchedGraftsInner(variant.expr(), 0, grafts);
                var tree = xx.site.optIsSome()
                        ? new Expr(
                                variant.expr().loc().withSite(xx.site),
                                variant.expr().variant())
                        : variant.expr();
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
            case Expr.Lower variant -> constEval(xx, variant.expr());
            case Expr.Spliced variant -> constEval(xx, variant.expr());
            case Expr.Graft.Evaluated variant -> EResult.ok(EvalRes.of(variant.value(), xx.scope));
            case Expr.Graft.Pending variant ->
                EResult.err(loc, "Graft outside of stage processing — its inner was never evaluated");
            case Expr.Tuple variant -> {
                var erb = new Erb(loc);
                var elements = new TList<EResult<CodeValue>>(variant.elements().size());
                var codes = new TList<Code>();
                int operandBase = xx.scope.levelCount();
                for (int ei = 0; ei < variant.elements().size(); ei++) {
                    var elExpr = variant.elements().get(ei);
                    var elOpt = erb.mustEr(
                            ei == variant.elements().size() - 1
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
                var spliceOpt = blocksSplice(xx, loc, pendingBlocks, erb, true);
                if (spliceOpt.optIsNone()) yield EResult.errs(erb.errors());
                codes.add(spliceOpt.optUnwrap());
                yield switch (xx.target.targetSeq(loc, codes)) {
                    case EResult.Ok<Code> result ->
                        EResult.ok(EvalRes.of(
                                xx.target.targetRecord(xx, loc, result.value(), ConstKey.indexed(elements)), xx.scope));
                    case EResult.Failed<Code> result -> result.failedReerr();
                };
            }
            case Expr.Record variant -> {
                var entries = new TOrderedMap<ConstKey, EResult<CodeValue>>();
                var codes = new TList<Code>();
                var erb = new Erb(loc);
                var errors = erb.errors();
                int operandBase = xx.scope.levelCount();
                for (int ei = 0; ei < variant.entries().size(); ei++) {
                    var entry = variant.entries().get(ei);
                    var kCvOpt = erb.mustEr(elementResult(xx, constEvalOperand(xx, entry.key())));
                    Opt<ConstKey> keyOpt = Opt.none();
                    if (kCvOpt.optIsSome()) {
                        var kCv = kCvOpt.optUnwrap();
                        if (!kCv.code().codeIsNone()) codes.add(kCv.code());
                        if (kCv.value().optIsNone()) {
                            errors.add(new ExprErr(
                                    loc, TList.of(new ExprSubErr.Opaque("Record: key has no compile-time value"))));
                        } else {
                            switch (Eval.extractConstKey(xx, loc, kCv.value().optUnwrap())) {
                                case EResult.Ok<ConstKey> result -> {
                                    keyOpt = Opt.some(result.value());
                                    traceFieldUse(xx, exprLoc(xx, entry.key()), Opt.none(), result.value(), kCv);
                                }
                                case EResult.Failed<ConstKey> result -> errors.addAll(result.failedErrors());
                            }
                        }
                    }
                    var valOpt = erb.mustEr(
                            ei == variant.entries().size() - 1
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
                var spliceOpt = blocksSplice(xx, loc, pendingBlocks, erb, true);
                if (spliceOpt.optIsNone()) yield EResult.errs(erb.errors());
                codes.add(spliceOpt.optUnwrap());
                yield switch (xx.target.targetSeq(loc, codes)) {
                    case EResult.Ok<Code> result ->
                        EResult.ok(EvalRes.of(xx.target.targetRecord(xx, loc, result.value(), entries), xx.scope));
                    case EResult.Failed<Code> result -> result.failedReerr();
                };
            }
            case Expr.OperatorBinary variant -> {
                var erb = new Erb(loc);
                int operandBase = xx.scope.levelCount();
                var bopt = constEvalOperandPending(xx, erb, variant.base());
                Opt<CodeValue> ropt;
                if (bopt.optIsSome()
                        && (variant.op() == BinaryOperator.AND || variant.op() == BinaryOperator.OR)
                        && GenAspectBoolDynamic.getMaybe(
                                        xx, bopt.optUnwrap().value().optUnwrap().valueType())
                                .optIsSome()) {
                    var refScope = xx.scope.fork();
                    var refXx = new ExprContext(
                            refScope, xx.target, xx.vx, xx.compileConfig, xx.currentExceptionType, xx.site);
                    ropt = erb.mustCv(refXx, constEvalOperand(refXx, variant.reference()));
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
                    ropt = erb.mustCv(xx, constEvalOperand(xx, variant.reference()));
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
                var out = switch (variant.op()) {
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
            case Expr.OperatorUnary variant -> {
                var erb = new Erb(loc);
                var bopt = erb.mustCv(xx, constEvalOperand(xx, variant.base()));
                if (bopt.optIsNone()) yield EResult.errs(erb.errors());
                var base = bopt.optUnwrap();
                var bv = (Opt.Some<Value>) base.value();
                var baseType = bv.value().valueType();
                var out = switch (variant.op()) {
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
            case Expr.Loop variant -> {
                int baseLevelCount = xx.scope.levelCount();
                var level = xx.scope.pushMergeLabeled(loc);
                EResult<EvalRes> res;
                loopCompute:
                {
                    var erb = new Erb(loc);
                    var bodyScope = xx.scope.fork();
                    var bodyXx = new ExprContext(
                            bodyScope, xx.target, xx.vx, xx.compileConfig, xx.currentExceptionType, xx.site);
                    xx.vx.ix.statementNote(variant.body());
                    var bodyResultKept = erb.mustErKeep(constEval(bodyXx, variant.body()));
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
                        var dropOpt = erb.mustEr(Eval.discardValue(xx, loc, bodyCv));
                        if (dropOpt.optIsNone()) {
                            res = EResult.errs(erb.errors());
                            break loopCompute;
                        }
                        var bodyParts = TList.of(new CodeValue(bodyCv.code(), EvalOutcome.NO_VALUE));
                        if (dropOpt.optUnwrap().optIsSome())
                            bodyParts.add(dropOpt.optUnwrap().optUnwrap());
                        var droppedOpt = erb.mustEr(Eval.dropSeq(xx, loc, bodyParts));
                        if (droppedOpt.optIsNone()) {
                            res = EResult.errs(erb.errors());
                            break loopCompute;
                        }
                        bodyCv = droppedOpt.optUnwrap();
                    }
                    var out = erb.mustEr(xx.target.targetLoop(xx, loc, bodyCv));
                    if (out.optIsNone()) {
                        res = EResult.errs(erb.errors());
                        break loopCompute;
                    }
                    var loopRes = EvalRes.of(out.optUnwrap(), xx.scope);
                    res = erb.errors().isEmpty() ? EResult.ok(loopRes) : EResult.mixed(loopRes, erb.errors());
                }
                yield labeledConsume(xx, loc, level, baseLevelCount, res);
            }
            case Expr.Match variant -> {
                int baseLevelCount = xx.scope.levelCount();
                var level = xx.scope.pushMergeLabeled(loc);
                EResult<EvalRes> res;
                matchCompute:
                {
                    var erb = new Erb(loc);
                    var bopt = erb.mustCv(xx, constEvalOperand(xx, variant.base()));
                    var ekopt = erb.mustCv(xx, constEvalOperand(xx, variant.elementKey()));
                    if (bopt.optIsNone() || ekopt.optIsNone()) {
                        res = EResult.errs(erb.errors());
                        break matchCompute;
                    }
                    var base = bopt.optUnwrap();
                    var ekCv = ekopt.optUnwrap();
                    var ekv = (Opt.Some<Value>) ekCv.value();
                    var ekOpt = erb.mustEr(Eval.extractConstKey(xx, loc, ekv.value()));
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
                    var active = new TList<Integer>();
                    for (int i = 0; i < variants.size(); i++) {
                        if (union.aspectUnionActive(i)) active.add(i);
                    }
                    var caseTags = new TList<ConstKey>();
                    var caseIndices = new TList<Integer>();
                    boolean tagsFailed = false;
                    for (var c : variant.cases()) {
                        var condOpt = erb.mustCv(xx, constEvalOperand(xx, c.condition()));
                        if (condOpt.optIsNone()) {
                            tagsFailed = true;
                            continue;
                        }
                        var cv = (Opt.Some<Value>) condOpt.optUnwrap().value();
                        var tagOpt = erb.mustEr(Eval.extractConstKey(xx, loc, cv.value()));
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
                    if (!exhaustive && variant.fallback().optIsNone()) {
                        for (var idx : active) {
                            if (!caseIndices.contains(idx)) {
                                erb.errPush("Non-exhaustive match: missing case for tag '"
                                        + variants.get(idx).key() + "'");
                            }
                        }
                        res = EResult.errs(erb.errors());
                        break matchCompute;
                    }
                    if (exhaustive && variant.fallback().optIsSome()) {
                        erb.errPush("Exhaustive match must not have a fallback");
                        res = EResult.errs(erb.errors());
                        break matchCompute;
                    }
                    if (variant.fallback().optIsSome() && !union.aspectUnionFallbackAllowed()) {
                        erb.errPush("A match on an eresult names every variant (ok, errs, mixed): no fallback");
                        res = EResult.errs(erb.errors());
                        break matchCompute;
                    }
                    var remaining = new TList<Integer>();
                    for (var idx : active) {
                        if (!caseIndices.contains(idx)) remaining.add(idx);
                    }
                    var unionConst = GenAspectUnionConst.getMaybe(xx, baseType);
                    if (unionConst.optIsSome()) {
                        int taken = unionConst.optUnwrap().aspectUnionConstVariant(xx, bv.value());
                        int takenCase = -1;
                        for (int i = 0; i < caseIndices.size(); i++) {
                            if (caseIndices.get(i) == taken) {
                                takenCase = i;
                                break;
                            }
                        }
                        CodeValue element;
                        Expr takenBody;
                        if (takenCase >= 0) {
                            var payloadOpt =
                                    erb.mustEr(unionConst.optUnwrap().aspectUnionConstPayload(xx, loc, bv.value()));
                            if (payloadOpt.optIsNone()) {
                                res = EResult.errs(erb.errors());
                                break matchCompute;
                            }
                            element = payloadOpt.optUnwrap();
                            takenBody = variant.cases().get(takenCase).body();
                        } else {
                            if (variant.fallback().optIsNone()) {
                                throw new IllegalStateException(
                                        "const match: the value's variant has no case and the match no fallback");
                            }
                            var narrowedOpt = erb.mustEr(union.aspectUnionNarrow(xx, loc, baseValue, remaining));
                            if (narrowedOpt.optIsNone()) {
                                res = EResult.errs(erb.errors());
                                break matchCompute;
                            }
                            element = narrowedOpt.optUnwrap();
                            takenBody = variant.fallback().optUnwrap();
                        }
                        var armOpt = matchArm(xx, loc, erb, xx, elementKey, element, takenBody);
                        if (armOpt.optIsNone()) {
                            res = EResult.errs(erb.errors());
                            break matchCompute;
                        }
                        var arm = armOpt.optUnwrap();
                        var carriedSeq = seqCode(
                                xx, loc, erb, TList.of(base.code(), arm.cv().code()));
                        if (carriedSeq.optIsNone()) {
                            res = EResult.errs(erb.errors());
                            break matchCompute;
                        }
                        var constRes = EvalRes.of(
                                new CodeValue(carriedSeq.optUnwrap(), arm.cv().outcome()), arm.scope());
                        res = erb.errors().isEmpty() ? EResult.ok(constRes) : EResult.mixed(constRes, erb.errors());
                        break matchCompute;
                    }
                    var initialScope = xx.scope.fork();
                    var branchScopes = new TList<Scope>();
                    var caseTests = new TList<CodeValue>(variant.cases().size());
                    var arms = new TList<Arm>(variant.cases().size() + 1);
                    boolean casesFailed = false;
                    for (int i = 0; i < variant.cases().size(); i++) {
                        int variantIdx = caseIndices.get(i);
                        var caseXx = new ExprContext(
                                initialScope.fork(),
                                xx.target,
                                xx.vx,
                                xx.compileConfig,
                                xx.currentExceptionType,
                                xx.site);
                        var testResOk = erb.mustEr(union.aspectUnionTest(caseXx, loc, baseValue, variantIdx));
                        if (testResOk.optIsNone()) {
                            casesFailed = true;
                            continue;
                        }
                        var payloadResOk = erb.mustEr(union.aspectUnionExtract(caseXx, loc, baseValue, variantIdx));
                        if (payloadResOk.optIsNone()) {
                            casesFailed = true;
                            continue;
                        }
                        var armOpt = matchArm(
                                xx,
                                loc,
                                erb,
                                caseXx,
                                elementKey,
                                payloadResOk.optUnwrap(),
                                variant.cases().get(i).body());
                        if (armOpt.optIsNone()) {
                            casesFailed = true;
                            continue;
                        }
                        var arm = armOpt.optUnwrap();
                        if (!arm.cv().controlEnded()) branchScopes.add(arm.scope());
                        caseTests.add(testResOk.optUnwrap());
                        arms.add(new Arm(armContext(xx, arm.scope()), arm.cv()));
                    }
                    boolean hasFallback = false;
                    if (variant.fallback().optIsSome()) {
                        fallbackBody:
                        {
                            var fallbackXx = new ExprContext(
                                    initialScope.fork(),
                                    xx.target,
                                    xx.vx,
                                    xx.compileConfig,
                                    xx.currentExceptionType,
                                    xx.site);
                            var fallbackValueResOk =
                                    erb.mustEr(union.aspectUnionNarrow(fallbackXx, loc, baseValue, remaining));
                            if (fallbackValueResOk.optIsNone()) {
                                casesFailed = true;
                                break fallbackBody;
                            }
                            var armOpt = matchArm(
                                    xx,
                                    loc,
                                    erb,
                                    fallbackXx,
                                    elementKey,
                                    fallbackValueResOk.optUnwrap(),
                                    variant.fallback().optUnwrap());
                            if (armOpt.optIsNone()) {
                                casesFailed = true;
                                break fallbackBody;
                            }
                            var arm = armOpt.optUnwrap();
                            if (!arm.cv().controlEnded()) branchScopes.add(arm.scope());
                            arms.add(new Arm(armContext(xx, arm.scope()), arm.cv()));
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
                    var out = erb.mustEr(xx.target.targetMatch(xx, loc, base, matchCases, fallbackCv));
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
            case Expr.If variant -> {
                int baseLevelCount = xx.scope.levelCount();
                var level = xx.scope.pushMergeLabeled(loc);
                EResult<EvalRes> res;
                ifCompute:
                {
                    var erb = new Erb(loc);
                    var conditionsEvaluated = new TList<IfEval>();
                    boolean allConst = true;
                    boolean condsFailed = false;
                    for (var branch : variant.conditions()) {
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
                                xx.vx.ix.statementNote(ie.body);
                                var bodyResultKept = erb.mustErKeep(constEval(xx, ie.body));
                                if (bodyResultKept.optIsNone()) {
                                    res = EResult.errs(erb.errors());
                                    break ifCompute;
                                }
                                var bodyEv = bodyResultKept.optUnwrap();
                                var bodyOpt = variant.else_().optIsSome()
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
                        if (variant.else_().optIsSome()) {
                            xx.vx.ix.statementNote(variant.else_().optUnwrap());
                            var elseResultKept =
                                    erb.mustErKeep(constEval(xx, variant.else_().optUnwrap()));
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
                                xx.compileConfig,
                                xx.currentExceptionType,
                                xx.site);
                        xx.vx.ix.statementNote(ie.body);
                        var bodyResultKept = erb.mustErKeep(constEval(branchXx, ie.body));
                        if (bodyResultKept.optIsNone()) {
                            branchesFailed = true;
                            continue;
                        }
                        var bodyEv = bodyResultKept.optUnwrap();
                        if (!bodyEv.cv().controlEnded()) branchScopes.add(bodyEv.scope());
                        var bodyCvOpt = variant.else_().optIsSome()
                                ? Opt.some(bodyEv.cv())
                                : ifRequireNoValueWithoutElse(erb, bodyEv.cv());
                        if (bodyCvOpt.optIsNone()) {
                            branchesFailed = true;
                            continue;
                        }
                        arms.add(new Arm(armContext(xx, bodyEv.scope()), bodyCvOpt.optUnwrap()));
                    }
                    if (variant.else_().optIsSome()) {
                        elseBody:
                        {
                            var elseXx = new ExprContext(
                                    initialScope.fork(),
                                    xx.target,
                                    xx.vx,
                                    xx.compileConfig,
                                    xx.currentExceptionType,
                                    xx.site);
                            xx.vx.ix.statementNote(variant.else_().optUnwrap());
                            var elseResultKept = erb.mustErKeep(
                                    constEval(elseXx, variant.else_().optUnwrap()));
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
                            variant.else_().optIsSome() ? Opt.some(joined.get(conditionsEvaluated.size())) : Opt.none();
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
                    var out = erb.mustEr(xx.target.targetIf(xx, loc, branches, elseCv));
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
            case Expr.As variant -> {
                var erb = new Erb(loc);
                var bopt = erb.mustCv(xx, constEvalOperand(xx, variant.base()));
                var topt = erb.mustCv(xx, constEvalOperand(xx, variant.target()));
                if (bopt.optIsNone() || topt.optIsNone()) yield EResult.errs(erb.errors());
                var base = bopt.optUnwrap();
                var target = topt.optUnwrap();
                if (!target.code().codeIsNone()) {
                    yield EResult.err(
                            exprLoc(xx, variant.target()), "As: the target type is a constant; it runs no code");
                }
                var tv = (Opt.Some<Value>) target.value();
                var targetMeta = tv.value().valueType();
                var aspectTypeOpt = erb.mustEr(GenAspectType.get(xx, loc, targetMeta));
                if (aspectTypeOpt.optIsNone()) yield EResult.errs(erb.errors());
                var targetType = aspectTypeOpt.optUnwrap().aspectTypeType(tv.value());
                var converted = erb.mustErCv(Eval.typecheckConvert(xx, loc, targetType, base));
                if (converted.optIsNone()) yield EResult.errs(erb.errors());
                yield EResult.ok(EvalRes.of(converted.optUnwrap(), xx.scope));
            }
            case Expr.Try variant -> {
                if (variant.catchClause().optIsNone() && variant.finallyBlock().optIsNone()) {
                    yield EResult.err(loc, "Try requires at least one of catch/finally");
                }
                var erb = new Erb(loc);
                Opt<Type> bodyExcType;
                if (variant.catchClause().optIsSome()) {
                    var catchObj = variant.catchClause().optUnwrap();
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
                if (variant.finallyBlock().optIsSome()) {
                    finallyLevel = xx.scope.pushFinally();
                }
                ScopeLevel.Catch catchLevel = null;
                JumpKey handlerKey = null;
                if (variant.catchClause().optIsSome()) {
                    handlerKey = new JumpKey();
                    catchLevel = xx.scope.pushCatch(
                            handlerKey,
                            exprLoc(xx, variant.catchClause().optUnwrap().body()));
                }
                var bodyXx = new ExprContext(xx.scope.fork(), xx.target, xx.vx, xx.compileConfig, bodyExcType, xx.site);
                var bodyResultKept = erb.mustErKeep(constEval(bodyXx, variant.body()));
                if (bodyResultKept.optIsNone()) {
                    if (catchLevel != null) {
                        popByBox(xx.scope, catchLevel);
                        var catchArrivals = catchLevel.landing.arrivals;
                        if (!catchArrivals.isEmpty()) {
                            var entryOpt = catchEntryScope(xx, loc, erb, catchArrivals);
                            if (entryOpt.optIsSome()) {
                                catchBodyEval(
                                        xx,
                                        loc,
                                        erb,
                                        variant.catchClause().optUnwrap(),
                                        bodyExcType.optUnwrap(),
                                        entryOpt.optUnwrap());
                            }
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
                    var entryOpt = catchEntryScope(xx, loc, erb, catchArrivals);
                    if (entryOpt.optIsNone()) yield EResult.errs(erb.errors());
                    catchEntry = entryOpt;
                }
                Opt<TryCatchClause> catch_ = Opt.none();
                Opt<Type> resultType = bodyCv.value().optMap(Value::valueType);
                if (variant.catchClause().optIsSome()) {
                    var catchScope = ((Opt.Some<Scope>) catchEntry).value();
                    var catchEvalOpt = catchBodyEval(
                            xx, loc, erb, variant.catchClause().optUnwrap(), bodyExcType.optUnwrap(), catchScope);
                    if (catchEvalOpt.optIsNone()) yield EResult.errs(erb.errors());
                    var catchEval = catchEvalOpt.optUnwrap();
                    var payloadEntry = catchEval.payloadEntry();
                    var catchRanScope = catchEval.ev().scope();
                    var catchCv = catchEval.ev().cv();
                    var catchXx = armContext(xx, catchRanScope);
                    var payloadDropOpt = entryDrop(xx, loc, erb, catchRanScope, payloadEntry, catchCv.controlEnded());
                    if (payloadDropOpt.optIsNone()) yield EResult.errs(erb.errors());
                    if (payloadDropOpt.optUnwrap().controlEnded()) {
                        catchCv = new CodeValue(catchCv.code(), EvalOutcome.CONTROL_ENDED);
                    }
                    var payloadSpliceOpt = blocksSplice(
                            catchXx, loc, payloadEntry.scopeLevelEmission().blocks(), erb, !catchCv.controlEnded());
                    if (payloadSpliceOpt.optIsNone()) yield EResult.errs(erb.errors());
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
                            TList.of(new Arm(armContext(xx, bodyRanScope), bodyCv), new Arm(catchXx, catchCv)));
                    if (joinedOpt.optIsNone()) yield EResult.errs(erb.errors());
                    var joined = joinedOpt.optUnwrap();
                    bodyCv = joined.arms().get(0);
                    var joinedCatch = joined.arms().get(1);
                    var catchSeq = seqCode(
                            xx,
                            loc,
                            erb,
                            TList.of(
                                    joinedCatch.code(),
                                    payloadDropOpt.optUnwrap().code(),
                                    payloadSpliceOpt.optUnwrap()));
                    if (catchSeq.optIsNone()) yield EResult.errs(erb.errors());
                    catchCv = new CodeValue(catchSeq.optUnwrap(), joinedCatch.outcome());
                    resultType = joined.join();
                    if (bodyFalls && catchFalls) {
                        if (!erb.mustMerge(bodyRanScope.merge(xx, loc, TList.of(catchRanScope)))) {
                            yield EResult.errs(erb.errors());
                        }
                    } else if (catchFalls) {
                        bodyRanScope = catchRanScope;
                    }
                    catch_ = Opt.some(new TryCatchClause(catchEval.bind().slot(), bodyExcType.optUnwrap(), catchCv));
                }
                xx.scope.adopt(bodyRanScope);
                Opt<Code> finallyNormal = Opt.none();
                if (finallyLevel != null) {
                    popByBox(xx.scope, finallyLevel);
                    var finExpr = ((Opt.Some<Expr>) variant.finallyBlock()).value();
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
                                siteScope, xx.target, xx.vx, xx.compileConfig, xx.currentExceptionType, xx.site);
                        var siteOpt = constEvalFinally(siteXx, loc, finExpr, erb);
                        if (siteOpt.optIsNone()) yield EResult.errs(erb.errors());
                        var nextOpt =
                                erb.mustEr(ScopeChains.exitDest(siteXx, loc, pendingEntry.exit, pendingEntry.unwind));
                        if (nextOpt.optIsNone()) yield EResult.errs(erb.errors());
                        var next = nextOpt.optUnwrap();
                        EResult<Code> nodeRes;
                        if (pendingEntry.exit.optIsSome()) {
                            nodeRes = xx.target.targetExitTrampoline(
                                    xx,
                                    loc,
                                    pendingEntry.self,
                                    pendingEntry.exit.optUnwrap().argument(),
                                    new CodeValue(siteOpt.optUnwrap(), EvalOutcome.NO_VALUE),
                                    next.optUnwrap());
                        } else {
                            nodeRes = xx.target.targetExcCleanup(
                                    xx,
                                    loc,
                                    pendingEntry.self,
                                    new CodeValue(siteOpt.optUnwrap(), EvalOutcome.NO_VALUE),
                                    next);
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
                var tryOpt = erb.mustEr(xx.target.targetTryCatchFinally(
                        xx,
                        loc,
                        bodyCv,
                        catch_,
                        handlerKey == null ? Opt.<JumpKey>none() : Opt.some(handlerKey),
                        resultType,
                        finallyNormal));
                if (tryOpt.optIsNone()) yield EResult.errs(erb.errors());
                var tryCv = tryOpt.optUnwrap();
                Code tryCode = tryCv.code();
                if (finallyLevel != null) {
                    var finSpliceOpt = blocksSplice(
                            xx, loc, finallyLevel.scopeLevelEmission().blocks(), erb, !tryCv.controlEnded());
                    if (finSpliceOpt.optIsNone()) yield EResult.errs(erb.errors());
                    var finSplice = finSpliceOpt.optUnwrap();
                    var finSeq = seqCode(xx, loc, erb, TList.of(tryCode, finSplice));
                    if (finSeq.optIsNone()) yield EResult.errs(erb.errors());
                    tryCode = finSeq.optUnwrap();
                }
                if (catchLevel != null) {
                    var catchSpliceOpt = blocksSplice(
                            xx, loc, catchLevel.scopeLevelEmission().blocks(), erb, !tryCv.controlEnded());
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
            case Expr.Labeled variant -> {
                int baseLevelCount = xx.scope.levelCount();
                var level = xx.scope.pushLabeled(Opt.some(variant.label()), variant.returnStop(), false, loc);
                yield labeledConsume(xx, loc, level, baseLevelCount, constEval(xx, variant.inner()));
            }
            case Expr.Return variant -> {
                var erb = new Erb(loc);
                CodeValue valCv;
                if (variant.value().optIsSome()) {
                    var vevOpt = erb.mustErKeep(constEval(xx, variant.value().optUnwrap()));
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
                        case ScopeLevel.Labeled scopeLevel -> {
                            if (variant.label().optIsSome()) {
                                if (scopeLevel.label.optIsSome()
                                        && scopeLevel
                                                .label
                                                .optUnwrap()
                                                .equals(variant.label().optUnwrap())) {
                                    target = scopeLevel;
                                }
                            } else if (scopeLevel.returnStop) {
                                target = scopeLevel;
                            }
                        }
                        case ScopeLevel.Entry scopeLevel -> {}
                        case ScopeLevel.Temp scopeLevel -> {}
                        case ScopeLevel.Place scopeLevel -> {}
                        case ScopeLevel.Catch scopeLevel -> {}
                        case ScopeLevel.Finally scopeLevel -> {}
                    }
                }
                if (target == null) {
                    erb.errPush(
                            variant.label().optIsSome()
                                    ? "return: no enclosing scope with label '"
                                            + variant.label().optUnwrap() + "'"
                                    : "return: no enclosing control scope");
                    yield EResult.errs(erb.errors());
                }
                xx.vx.ix.trace.flow(loc, new TraceFlow.Exit(CompileTrace.at(target.at)));
                if (target.function) {
                    var retOpt = erb.mustErKeep(xx.target.targetReturnFunction(xx, loc, valCv));
                    if (retOpt.optIsNone()) yield EResult.errs(erb.errors());
                    valCv = retOpt.optUnwrap();
                }
                Opt<Value> retValue;
                switch (valCv.outcome()) {
                    case EvalOutcome.HasValue evalOutcome -> retValue = Opt.some(evalOutcome.value());
                    case EvalOutcome.ControlEnded evalOutcome -> {
                        var cv = new CodeValue(valCv.code(), EvalOutcome.CONTROL_ENDED);
                        var res = EvalRes.of(cv, xx.scope);
                        yield erb.errors().isEmpty() ? EResult.ok(res) : EResult.mixed(res, erb.errors());
                    }
                    case EvalOutcome.NoValue evalOutcome -> retValue = Opt.none();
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
                        case EvalOutcome.HasValue evalOutcome -> retValue = Opt.some(evalOutcome.value());
                        case EvalOutcome.NoValue evalOutcome ->
                            throw new AssertionError("return conversion lost value");
                        case EvalOutcome.ControlEnded evalOutcome ->
                            throw new AssertionError("return conversion lost value");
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
                                target, retValue.optIsSome() ? new JumpKey() : target.end, argument, retValue)),
                        false));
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
            Opt<QExprId> selfLoc,
            QExprId argLoc,
            TList<Code> pendingBlocks) {
        var fv = (Opt.Some<Value>) func.value();
        var funcType = fv.value().valueType();
        if (!xx.vx.ix.trace.callSeen(loc)) {
            var calleeMetadata = GenAspectMetadata.getMaybe(xx, funcType);
            if (calleeMetadata.optIsSome()) {
                var calleeArtifact = erb.mustEr(calleeMetadata.optUnwrap().aspectMetadataArtifact(xx, loc));
                if (calleeArtifact.optIsNone()) return Opt.none();
                xx.vx.ix.trace.call(
                        loc,
                        calleeMetadata.optUnwrap().aspectMetadataIdentity(),
                        calleeArtifact.optUnwrap(),
                        selfLoc,
                        argLoc);
            }
        }
        var aspectFnOpt = erb.mustEr(GenAspectFunction.get(xx, loc, funcType));
        if (aspectFnOpt.optIsNone()) return Opt.none();
        var aspectFn = aspectFnOpt.optUnwrap();
        var calleeExc = aspectFn.aspectFunctionExceptionType(xx, loc, func);
        if (calleeExc.optIsSome()) {
            Opt<ArtifactExpr.ArtifactQExprId> handler = Opt.none();
            handlerSearch:
            for (int i = xx.scope.levelCount() - 1; i >= 0; i--) {
                switch (xx.scope.levelAt(i)) {
                    case ScopeLevel.Catch scopeLevel -> {
                        handler = Opt.some(CompileTrace.at(scopeLevel.at));
                        break handlerSearch;
                    }
                    case ScopeLevel.Labeled scopeLevel -> {
                        if (scopeLevel.function) break handlerSearch;
                    }
                    case ScopeLevel.Entry scopeLevel -> {}
                    case ScopeLevel.Temp scopeLevel -> {}
                    case ScopeLevel.Place scopeLevel -> {}
                    case ScopeLevel.Finally scopeLevel -> {}
                }
            }
            xx.vx.ix.trace.flow(loc, new TraceFlow.Throws(handler));
        }
        var callOpt = erb.mustEr(aspectFn.aspectFunctionCall(xx, loc, func, arg));
        if (callOpt.optIsNone()) return Opt.none();
        Opt<CodeValue> wrapped;
        {
            var callCv = callOpt.optUnwrap();
            boolean unwinds = xx.target.targetCallsUnwind() && !callCv.code().codeIsNone();
            var landingXx = xx;
            if ((unwinds || calleeExc.optIsSome()) && callCv.value().optIsSome()) {
                var result = callCv.value().optUnwrap();
                var placeOpt = GenAspectPlace.getMaybe(xx, result.valueType());
                if (placeOpt.optIsSome()) {
                    landingXx = new ExprContext(
                            xx.scope.fork(), xx.target, xx.vx, xx.compileConfig, xx.currentExceptionType, xx.site);
                    var releaseOpt = erb.mustEr(placeOpt.optUnwrap()
                            .aspectPlaceRelease(
                                    landingXx, loc, new CodeValue(Code.none(loc), EvalOutcome.ofValue(result))));
                    if (releaseOpt.optIsNone()) return Opt.none();
                    if (!releaseOpt.optUnwrap().codeIsNone()) {
                        erb.errPush("call: releasing the result's holds for the landing of a call that throws emitted"
                                + " code; the result never exists on that path, so its release must be compile-time"
                                + " only");
                        return Opt.none();
                    }
                }
            }
            Opt<JumpKey> unwindDest = Opt.none();
            if (unwinds) {
                var unwindDestOk = erb.mustEr(ScopeChains.exitDest(landingXx, loc, Opt.none(), true));
                if (unwindDestOk.optIsNone()) return Opt.none();
                unwindDest = unwindDestOk.optUnwrap();
            }
            if (calleeExc.optIsNone()) {
                var unwoundOpt = unwindGuarded(xx, loc, erb, unwindDest, callCv.code());
                wrapped = unwoundOpt.optIsNone()
                        ? Opt.none()
                        : Opt.some(new CodeValue(unwoundOpt.optUnwrap(), callCv.outcome()));
            } else {
                var excType = calleeExc.optUnwrap();
                if (xx.currentExceptionType.optIsNone()) {
                    erb.errPush(
                            "Cannot call a function that may throw from a function that did not declare an exception type");
                    wrapped = Opt.none();
                } else {
                    var exc = xx.currentExceptionType.optUnwrap();
                    var destResOk = erb.mustEr(ScopeChains.excDest(landingXx, loc));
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
                            var landOpt = erb.mustEr(xx.target.targetLand(xx, loc, skip, Opt.none()));
                            if (opt.optIsNone() || landOpt.optIsNone()) {
                                wrapped = Opt.none();
                            } else {
                                var guardedOpt = erb.mustEr(xx.target.targetGuarded(loc, siteKey, callCv.code()));
                                var wrappedOpt = guardedOpt.optIsNone()
                                        ? Opt.<Code>none()
                                        : unwindGuarded(xx, loc, erb, unwindDest, guardedOpt.optUnwrap());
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
                            Opt<Code> guardedOpt;
                            if (chainDest.optIsNone()) {
                                guardedOpt = Opt.some(callCv.code());
                            } else {
                                guardedOpt =
                                        erb.mustEr(xx.target.targetGuarded(loc, chainDest.optUnwrap(), callCv.code()));
                            }
                            Opt<Code> unwoundOpt;
                            if (guardedOpt.optIsNone()) {
                                unwoundOpt = Opt.none();
                            } else if (chainDest.optIsSome()
                                    && unwindDest.optIsSome()
                                    && chainDest.optUnwrap() == unwindDest.optUnwrap()) {
                                unwoundOpt = guardedOpt;
                            } else {
                                unwoundOpt = unwindGuarded(xx, loc, erb, unwindDest, guardedOpt.optUnwrap());
                            }
                            wrapped = unwoundOpt.optIsNone()
                                    ? Opt.none()
                                    : Opt.some(new CodeValue(unwoundOpt.optUnwrap(), callCv.outcome()));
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

    private static Opt<Code> unwindGuarded(ExprContext xx, QExprId loc, Erb erb, Opt<JumpKey> unwindDest, Code code) {
        if (unwindDest.optIsNone()) return Opt.some(code);
        return erb.mustEr(xx.target.targetGuarded(loc, unwindDest.optUnwrap(), code));
    }

    private static CodeValue codeHoisted(QExprId loc, TList<Code> codes, CodeValue cv) {
        if (!cv.code().codeIsNone()) codes.add(cv.code());
        return new CodeValue(Code.none(loc), cv.outcome());
    }

    private static EResult<CodeValue> elementResult(ExprContext xx, EResult<EvalRes> r) {
        return switch (r) {
            case EResult.Ok<EvalRes> result -> {
                xx.scope.adopt(result.value().scope());
                yield EResult.ok(result.value().cv());
            }
            case EResult.Errs<EvalRes> result -> result.failedReerr();
            case EResult.Mixed<EvalRes> result -> {
                xx.scope.adopt(result.value().scope());
                var copied = new TList<ExprErr>();
                copied.addAll(result.failedErrors());
                yield EResult.mixed(result.value().cv(), copied);
            }
        };
    }

    public static EResult<EvalRes> constEvalSeq(ExprContext xx, QExprId loc, Expr.Seq e, boolean function) {
        var erb = new Erb(loc);
        int baseLevelCount = xx.scope.levelCount();
        var consumer = xx.scope.pushLabeled(Opt.<String>none(), e.returnStop(), function, loc);
        var codes = new TList<Code>();
        var entries = new TList<ScopeLevel.Entry>();
        Opt<Value> lastVal = Opt.none();
        CodeValue pendingDiscard = null;
        QExprId pendingDiscardLoc = loc;
        boolean controlEnded = false;
        boolean failed = false;
        var sx = xx;
        for (var entry : e.exprs()) {
            if (controlEnded) {
                erb.errors()
                        .add(new ExprErr(
                                exprLoc(xx, entry),
                                TList.of(
                                        new ExprSubErr.Opaque("Unreachable: control flow ended at prior expression"))));
                continue;
            }
            if (pendingDiscard != null) {
                var discardOpt = seqDiscard(xx, erb, codes, pendingDiscardLoc, pendingDiscard);
                if (discardOpt.optIsNone()) {
                    failed = true;
                } else if (discardOpt.optUnwrap()) {
                    controlEnded = true;
                    lastVal = Opt.none();
                    pendingDiscard = null;
                    erb.errors()
                            .add(new ExprErr(
                                    exprLoc(xx, entry),
                                    TList.of(new ExprSubErr.Opaque(
                                            "Unreachable: control flow ended at the prior expression's drop"))));
                    continue;
                }
                pendingDiscard = null;
            }
            var sub = splicedNoted(xx, entry);
            Opt<BlockDirective> directiveOpt = switch (sub.variant()) {
                case Expr.ImportOverride variant -> Opt.some(new BlockDirective.ImportOverride(variant.body()));
                case Expr.RegisterMetadataSupplementer variant ->
                    Opt.some(new BlockDirective.MetadataSupplementer(variant.key(), variant.body()));
                case Expr.Bind variant -> Opt.none();
                case Expr.Import variant -> Opt.none();
                case Expr.As variant -> Opt.none();
                case Expr.Call variant -> Opt.none();
                case Expr.Pipe variant -> Opt.none();
                case Expr.Field variant -> Opt.none();
                case Expr.Loop variant -> Opt.none();
                case Expr.Graft.Pending variant -> Opt.none();
                case Expr.Graft.Evaluated variant -> Opt.none();
                case Expr.If variant -> Opt.none();
                case Expr.Labeled variant -> Opt.none();
                case Expr.Lowered variant -> Opt.none();
                case Expr.Lower variant -> Opt.none();
                case Expr.Spliced variant -> Opt.none();
                case Expr.Match variant -> Opt.none();
                case Expr.OperatorBinary variant -> Opt.none();
                case Expr.OperatorUnary variant -> Opt.none();
                case Expr.Record variant -> Opt.none();
                case Expr.Return variant -> Opt.none();
                case Expr.ScopeUse variant -> Opt.none();
                case Expr.Seq variant -> Opt.none();
                case Expr.Set variant -> Opt.none();
                case Expr.Stage variant -> Opt.none();
                case Expr.Try variant -> Opt.none();
                case Expr.Tuple variant -> Opt.none();
            };
            if (directiveOpt.optIsSome()) {
                xx.vx.ix.statementNote(sub);
                var directive = directiveOpt.optUnwrap();
                var directiveLoc = exprLoc(sx, sub);
                var body = directive.blockDirectiveBody();
                var declaringIx = sx.vx.ix;
                var artOpt = erb.mustEr(ExprArtifacts.exprToArtifact(sx, body));
                if (artOpt.optIsNone()) return EResult.errs(erb.errors());
                var serialized = JsonValues.serialize(ArtifactExprCodec.toValue(artOpt.optUnwrap()));
                var kind = switch (directive) {
                    case BlockDirective.ImportOverride blockDirective -> "import_override";
                    case BlockDirective.MetadataSupplementer blockDirective -> "register_metadata_supplementer";
                };
                Opt<String> supplementerKey = Opt.none();
                switch (directive) {
                    case BlockDirective.ImportOverride blockDirective -> {}
                    case BlockDirective.MetadataSupplementer blockDirective -> {
                        var keyCv = erb.mustCv(sx, constEvalOperand(sx, blockDirective.key()));
                        if (keyCv.optIsNone()) return EResult.errs(erb.errors());
                        var keyValue = (Opt.Some<Value>) keyCv.optUnwrap().value();
                        var keyConst = erb.mustEr(
                                Eval.extractConstKey(sx, exprLoc(sx, blockDirective.key()), keyValue.value()));
                        if (keyConst.optIsNone()) return EResult.errs(erb.errors());
                        switch (keyConst.optUnwrap()) {
                            case ConstKey.Str key -> supplementerKey = Opt.some(key.value());
                            case ConstKey.Int key -> {}
                            case ConstKey.Bool key -> {}
                            case ConstKey.Uniq key -> {}
                            case ConstKey.Record key -> {}
                        }
                        if (supplementerKey.optIsNone()) {
                            erb.errPush("register_metadata_supplementer: the key must be a string");
                            return EResult.errs(erb.errors());
                        }
                        if (supplementerKey.optUnwrap().startsWith(TypeMetadata.KEY_PREFIX)) {
                            erb.errPush("register_metadata_supplementer: keys under '" + TypeMetadata.KEY_PREFIX
                                    + "' are written by the compiler");
                            return EResult.errs(erb.errors());
                        }
                        if (declaringIx.gx.compileConfigRegistry.compileConfigRegistrySupplementerRegistered(
                                sx.compileConfig, supplementerKey.optUnwrap())) {
                            erb.errPush("register_metadata_supplementer: a supplementer with key '"
                                    + supplementerKey.optUnwrap() + "' is already registered in this compile config");
                            return EResult.errs(erb.errors());
                        }
                    }
                }
                var keyText = declaringIx.currentSpec.sourceSpecAbsoluteSpecKey() + "\n" + kind + "\n"
                        + supplementerKey.optUnwrapOr("") + "\n" + serialized;
                String configKey;
                try {
                    configKey = HexFormat.of()
                            .formatHex(MessageDigest.getInstance("SHA-256")
                                    .digest(keyText.getBytes(StandardCharsets.UTF_8)));
                } catch (NoSuchAlgorithmException noSha) {
                    throw new RuntimeException("SHA-256 unavailable", noSha);
                }
                var parentState = sx.compileConfig;
                var nextState = declaringIx.gx.compileConfigs.compileConfigsIntern(
                        parentState, configKey, declaringIx.sourceId);
                var registry = declaringIx.gx.compileConfigRegistry;
                if (!registry.compileConfigRegistryRegistered(nextState)) {
                    var set = new DefinitionSet(declaringIx.defSetIdNext(directiveLoc));
                    var directiveFunction = new SourceFunctionData(
                            kind, set, DynRuntime.freshUnique(sx.vx, directiveLoc), "_0", directiveLoc);
                    set.functions.add(directiveFunction);
                    switch (directive) {
                        case BlockDirective.ImportOverride blockDirective -> {
                            var requestType = GenImportRequest.dynamicType();
                            directiveFunction.argType = Opt.some(requestType);
                            directiveFunction.retType = Opt.some(requestType);
                        }
                        case BlockDirective.MetadataSupplementer blockDirective -> {
                            directiveFunction.argType = Opt.some(GenSupplementInput.dynamicType());
                            directiveFunction.retType = Opt.some(GenArtifact.dynamicType());
                        }
                    }
                    directiveFunction.implExpr = Opt.some(body);
                    CallRecords.called(xx, directiveFunction);
                    var builderVx = new EvalContext(declaringIx, xx.vx.body);
                    var builderXx = new ExprContext(
                            new Scope(builderVx),
                            new TargetDynamic(Opt.none()),
                            builderVx,
                            parentState,
                            Opt.some(new TypeStringConst()),
                            Opt.some(directiveLoc));
                    switch (set.finish(builderXx)) {
                        case DefinitionSet.FinishOutcome.Done outcome -> {}
                        case DefinitionSet.FinishOutcome.Incomplete outcome -> {
                            for (var problem : outcome.problems()) {
                                erb.errors().add(ExprErr.opaque(directiveLoc, problem));
                            }
                            return EResult.errs(erb.errors());
                        }
                        case DefinitionSet.FinishOutcome.Failed outcome -> {
                            erb.errors().addAll(outcome.errors());
                            return EResult.errs(erb.errors());
                        }
                    }
                    CompileConfigEntry configEntry = switch (directive) {
                        case BlockDirective.ImportOverride blockDirective ->
                            new CompileConfigEntry.ImportOverride(parentState, set, directiveFunction);
                        case BlockDirective.MetadataSupplementer blockDirective ->
                            new CompileConfigEntry.MetadataSupplementer(
                                    parentState, set, directiveFunction, supplementerKey.optUnwrap());
                    };
                    registry.compileConfigRegistryRegister(nextState, configEntry);
                }
                sx = new ExprContext(xx.scope, xx.target, xx.vx, nextState, xx.currentExceptionType, xx.site);
                continue;
            }
            Opt<Expr.Bind> bindOpt = switch (sub.variant()) {
                case Expr.Bind variant -> Opt.some(variant);
                case Expr.Import variant -> Opt.none();
                case Expr.ImportOverride variant -> Opt.none();
                case Expr.RegisterMetadataSupplementer variant -> Opt.none();
                case Expr.As variant -> Opt.none();
                case Expr.Call variant -> Opt.none();
                case Expr.Pipe variant -> Opt.none();
                case Expr.Field variant -> Opt.none();
                case Expr.Loop variant -> Opt.none();
                case Expr.Graft.Pending variant -> Opt.none();
                case Expr.Graft.Evaluated variant -> Opt.none();
                case Expr.If variant -> Opt.none();
                case Expr.Labeled variant -> Opt.none();
                case Expr.Lowered variant -> Opt.none();
                case Expr.Lower variant -> Opt.none();
                case Expr.Spliced variant -> Opt.none();
                case Expr.Match variant -> Opt.none();
                case Expr.OperatorBinary variant -> Opt.none();
                case Expr.OperatorUnary variant -> Opt.none();
                case Expr.Record variant -> Opt.none();
                case Expr.Return variant -> Opt.none();
                case Expr.ScopeUse variant -> Opt.none();
                case Expr.Seq variant -> Opt.none();
                case Expr.Set variant -> Opt.none();
                case Expr.Stage variant -> Opt.none();
                case Expr.Try variant -> Opt.none();
                case Expr.Tuple variant -> Opt.none();
            };
            var statementBase = xx.scope.levelCount();
            if (bindOpt.optIsSome()) {
                var bind = bindOpt.optUnwrap();
                var bindLoc = exprLoc(xx, sub);
                xx.vx.ix.bindNote(CallRecords.bindSiteOf(bindLoc), BindUse.EVALUATED);
                boolean isBound = false;
                bound:
                {
                    var bopt = erb.mustCv(xx, constEvalOperand(sx, bind.base()));
                    var vevOpt = erb.mustErKeep(constEval(sx, bind.value()));
                    if (vevOpt.optIsNone()) break bound;
                    var vev = vevOpt.optUnwrap();
                    xx.scope.adopt(vev.scope());
                    if (bopt.optIsNone()) break bound;
                    var base = bopt.optUnwrap();
                    var value = vev.cv();
                    if (base.value().optIsNone()) {
                        erb.errPush("Bind: base has no compile-time value");
                        break bound;
                    }
                    var ckOpt = erb.mustEr(
                            Eval.extractConstKey(xx, loc, base.value().optUnwrap()));
                    if (ckOpt.optIsNone()) break bound;
                    codes.add(base.code());
                    if (value.value().optIsNone()) {
                        erb.errors()
                                .add(new ExprErr(
                                        exprLoc(xx, sub),
                                        TList.of(new ExprSubErr.Opaque(
                                                value.controlEnded()
                                                        ? "Cannot bind result of expression that ends control flow"
                                                        : "Cannot bind an expression that yields no value"))));
                        break bound;
                    }
                    var valType = value.value().optUnwrap().valueType();
                    Opt<Unique> bindIdentity = Opt.none();
                    Opt<Artifact> bindMetadata = Opt.none();
                    var metadataAspect = GenAspectMetadata.getMaybe(sx, valType);
                    if (metadataAspect.optIsSome()) {
                        bindIdentity = metadataAspect.optUnwrap().aspectMetadataIdentity();
                        bindMetadata = erb.mustEr(metadataAspect.optUnwrap().aspectMetadataArtifact(sx, bindLoc));
                        if (bindMetadata.optIsNone()) break bound;
                    }
                    var bindStateId = GenAspectState.getMaybe(sx, valType).optMap(AspectState::aspectStateId);
                    Opt<Unique> bindValueTypeId = Opt.none();
                    var valueAsType = GenAspectType.getMaybe(sx, valType);
                    if (valueAsType.optIsSome()) {
                        var denoted = valueAsType
                                .optUnwrap()
                                .aspectTypeType(value.value().optUnwrap());
                        var denotedMetadata = GenAspectMetadata.getMaybe(sx, denoted);
                        if (denotedMetadata.optIsSome()) {
                            bindValueTypeId = denotedMetadata.optUnwrap().aspectMetadataIdentity();
                        }
                    }
                    var supplements = erb.mustEr(sx.vx.ix.gx.compileConfigRegistry.compileConfigRegistrySupplement(
                            sx, bindLoc, new SupplementInput(value, bindIdentity, bindStateId, bindMetadata)));
                    if (supplements.optIsNone()) break bound;
                    xx.vx.ix.trace.bind(
                            bindLoc,
                            DynUtil.literalOrigin(sx, base),
                            bindIdentity,
                            bindStateId,
                            bindValueTypeId,
                            valType.typeDesc(),
                            GenBuiltinPaths.pathOf(sx, TypeForms.registerForm(sx, valType)),
                            bindMetadata,
                            supplements.optUnwrap());
                    var bindAspectOpt = erb.mustEr(GenAspectBind.get(sx, exprLoc(sx, sub), valType));
                    if (bindAspectOpt.optIsNone()) break bound;
                    var brOpt = erb.mustEr(bindAspectOpt.optUnwrap().aspectBindBind(sx, exprLoc(sx, sub), value));
                    if (brOpt.optIsNone()) break bound;
                    var br = brOpt.optUnwrap();
                    codes.add(br.code());
                    entries.add(xx.scope.pushBound(ckOpt.optUnwrap(), br.binding(), bindLoc));
                    isBound = true;
                }
                if (!isBound) {
                    xx.scope.popToLevelCount(statementBase);
                    failed = true;
                    break;
                }
            } else {
                xx.vx.ix.statementNote(sub);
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
                    case EvalOutcome.ControlEnded evalOutcome -> {
                        controlEnded = true;
                        lastVal = Opt.none();
                        continue;
                    }
                    case EvalOutcome.NoValue evalOutcome -> {}
                    case EvalOutcome.HasValue evalOutcome -> {}
                }
                pendingDiscard = new CodeValue(Code.none(exprLoc(xx, sub)), r.outcome());
                pendingDiscardLoc = exprLoc(xx, sub);
            }
        }
        if (pendingDiscard != null) {
            var discardOpt = seqDiscard(xx, erb, codes, pendingDiscardLoc, pendingDiscard);
            if (discardOpt.optIsNone()) {
                failed = true;
            } else if (discardOpt.optUnwrap()) {
                controlEnded = true;
                lastVal = Opt.none();
            }
        }
        boolean dropEnded = false;
        for (int i = entries.size() - 1; i >= 0; i--) {
            var top = xx.scope.levelTop();
            ScopeLevel.Entry current;
            switch (top) {
                case ScopeLevel.Entry scopeLevel -> current = scopeLevel;
                case ScopeLevel.Labeled scopeLevel ->
                    throw new AssertionError("seq unwind: top level is not the expected entry");
                case ScopeLevel.Temp scopeLevel ->
                    throw new AssertionError("seq unwind: top level is not the expected entry");
                case ScopeLevel.Place scopeLevel ->
                    throw new AssertionError("seq unwind: top level is not the expected entry");
                case ScopeLevel.Catch scopeLevel ->
                    throw new AssertionError("seq unwind: top level is not the expected entry");
                case ScopeLevel.Finally scopeLevel ->
                    throw new AssertionError("seq unwind: top level is not the expected entry");
            }
            if (current.scopeLevelEmission().id != entries.get(i).scopeLevelEmission().id) {
                throw new AssertionError("seq unwind: top level is not the expected entry");
            }
            int dropLevel = xx.scope.levelCount() - 1;
            var dropOpt = controlEnded
                    ? Opt.some(Opt.<CodeValue>none())
                    : erb.mustEr(Eval.dropBinding(xx, loc, current.binding, dropLevel));
            Opt<CodeValue> guardedOpt = Opt.some(new CodeValue(Code.none(loc), EvalOutcome.NO_VALUE));
            if (dropOpt.optIsSome() && dropOpt.optUnwrap().optIsSome()) {
                guardedOpt = erb.mustEr(ScopeChains.dropGuarded(
                        xx, loc, dropLevel, dropOpt.optUnwrap().optUnwrap()));
            }
            if (guardedOpt.optIsSome() && guardedOpt.optUnwrap().controlEnded()) {
                controlEnded = true;
                dropEnded = true;
            }
            var spliceOpt = blocksSplice(xx, loc, current.scopeLevelEmission().blocks(), erb, !controlEnded);
            xx.scope.pop();
            if (dropOpt.optIsNone() || guardedOpt.optIsNone() || spliceOpt.optIsNone()) {
                failed = true;
                continue;
            }
            entryDropNote(xx, current, dropOpt.optUnwrap());
            codes.add(guardedOpt.optUnwrap().code());
            codes.add(spliceOpt.optUnwrap());
        }
        var seqOpt = failed ? Opt.<Code>none() : erb.mustEr(xx.target.targetSeq(loc, codes));
        if (seqOpt.optIsNone()) return labeledConsume(xx, loc, consumer, baseLevelCount, EResult.errs(erb.errors()));
        EvalOutcome innerOutcome;
        if (dropEnded) {
            innerOutcome = EvalOutcome.CONTROL_ENDED;
        } else if (lastVal.optIsSome()) {
            innerOutcome = EvalOutcome.ofValue(lastVal.optUnwrap());
        } else {
            innerOutcome = controlEnded ? EvalOutcome.CONTROL_ENDED : EvalOutcome.NO_VALUE;
        }
        var innerCv = new CodeValue(seqOpt.optUnwrap(), innerOutcome);
        var innerRes = EvalRes.of(innerCv, xx.scope);
        return labeledConsume(
                xx,
                loc,
                consumer,
                baseLevelCount,
                erb.errors().isEmpty() ? EResult.ok(innerRes) : EResult.mixed(innerRes, erb.errors()));
    }

    private static Opt<Boolean> seqDiscard(ExprContext xx, Erb erb, TList<Code> codes, QExprId loc, CodeValue cv) {
        var dropOpt = erb.mustEr(Eval.discardValue(xx, loc, cv));
        if (dropOpt.optIsNone()) return Opt.none();
        if (dropOpt.optUnwrap().optIsNone()) return Opt.some(false);
        var guardedOpt = erb.mustEr(ScopeChains.dropGuarded(
                xx, loc, xx.scope.levelCount(), dropOpt.optUnwrap().optUnwrap()));
        if (guardedOpt.optIsNone()) return Opt.none();
        codes.add(guardedOpt.optUnwrap().code());
        return Opt.some(guardedOpt.optUnwrap().controlEnded());
    }

    @BuiltinPath(value = "eval.scope_with", scopeId = 5128L)
    public static EResult<CodeValue> scopeWith(
            ExprContext xx, QExprId loc, TOrderedMap<ConstKey, Binding> entries, StagedExprCell staged) {
        var exprAst = MustCast.mustCast(Expr.class, staged.value());
        var sited =
                new ExprContext(xx.scope, xx.target, xx.vx, xx.compileConfig, xx.currentExceptionType, Opt.some(loc));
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
        boolean ended = cv.controlEnded();
        for (int i = pushed.size() - 1; i >= 0; i--) {
            var entry = pushed.get(i);
            var dropOpt = entryDrop(xx, loc, erb, ran, entry, ended);
            if (dropOpt.optIsNone()) return erb.failed();
            ended = ended || dropOpt.optUnwrap().controlEnded();
            var spliceOpt = blocksSplice(xx, loc, entry.scopeLevelEmission().blocks(), erb, !ended);
            if (spliceOpt.optIsNone()) return erb.failed();
            parts.add(dropOpt.optUnwrap().code());
            parts.add(spliceOpt.optUnwrap());
            popByBox(ran, entry);
        }
        var seqOpt = seqCode(xx, loc, erb, parts);
        if (seqOpt.optIsNone()) return erb.failed();
        return EResult.ok(new CodeValue(seqOpt.optUnwrap(), ended ? EvalOutcome.CONTROL_ENDED : cv.outcome()));
    }

    @BuiltinPath(value = "eval.const_eval_function", scopeId = 5055L)
    public static EResult<CodeValue> constEvalFunction(ExprContext xx, StagedExprCell staged) {
        return BuiltinBodies.constEvalResult(constEvalFunctionBody(xx, MustCast.mustCast(Expr.class, staged.value())));
    }

    private static Opt<Expr.ScopeUse> fieldBaseScopeUse(Expr base) {
        return switch (base.variant()) {
            case Expr.ScopeUse variant -> Opt.some(variant);
            case Expr.Bind variant -> Opt.none();
            case Expr.Import variant -> Opt.none();
            case Expr.ImportOverride variant -> Opt.none();
            case Expr.RegisterMetadataSupplementer variant -> Opt.none();
            case Expr.As variant -> Opt.none();
            case Expr.Call variant -> Opt.none();
            case Expr.Pipe variant -> Opt.none();
            case Expr.Field variant -> Opt.none();
            case Expr.Loop variant -> Opt.none();
            case Expr.Graft.Pending variant -> Opt.none();
            case Expr.Graft.Evaluated variant -> Opt.none();
            case Expr.If variant -> Opt.none();
            case Expr.Labeled variant -> Opt.none();
            case Expr.Lowered variant -> Opt.none();
            case Expr.Lower variant -> Opt.none();
            case Expr.Spliced variant -> fieldBaseScopeUse(variant.expr());
            case Expr.Match variant -> Opt.none();
            case Expr.OperatorBinary variant -> Opt.none();
            case Expr.OperatorUnary variant -> Opt.none();
            case Expr.Record variant -> Opt.none();
            case Expr.Return variant -> Opt.none();
            case Expr.Seq variant -> Opt.none();
            case Expr.Set variant -> Opt.none();
            case Expr.Stage variant -> Opt.none();
            case Expr.Try variant -> Opt.none();
            case Expr.Tuple variant -> Opt.none();
        };
    }

    private static Expr splicedNoted(ExprContext xx, Expr entry) {
        return switch (entry.variant()) {
            case Expr.Spliced variant -> {
                xx.vx.ix.statementNote(entry);
                yield splicedNoted(xx, variant.expr());
            }
            default -> entry;
        };
    }

    private static Expr splicedInner(Expr expr) {
        return switch (expr.variant()) {
            case Expr.Spliced variant -> splicedInner(variant.expr());
            default -> expr;
        };
    }

    public static EResult<EvalRes> constEvalFunctionBody(ExprContext xx, Expr spliced) {
        var expr = splicedInner(spliced);
        var loc = exprLoc(xx, expr);
        var sited = expr.loc().site().optIsSome()
                ? new ExprContext(xx.scope, xx.target, xx.vx, xx.compileConfig, xx.currentExceptionType, loc.site())
                : xx;
        var res = switch (expr.variant()) {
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
            var spliceOpt = blocksSplice(
                    sited,
                    loc,
                    level.scopeLevelEmission().blocks(),
                    erb,
                    !ev.cv().controlEnded());
            if (spliceOpt.optIsNone()) return EResult.errs(erb.errors());
            codes.add(spliceOpt.optUnwrap());
        }
        if (!landings) return res;
        var seqOpt = erb.mustEr(sited.target.targetSeq(loc, codes));
        if (seqOpt.optIsNone()) return EResult.errs(erb.errors());
        var out = EvalRes.of(new CodeValue(seqOpt.optUnwrap(), ev.cv().outcome()), ev.scope());
        return erb.errors().isEmpty() ? EResult.ok(out) : EResult.mixed(out, erb.errors());
    }

    private sealed interface BlockDirective {
        Expr blockDirectiveBody();

        record ImportOverride(Expr body) implements BlockDirective {
            @Override
            public Expr blockDirectiveBody() {
                return body;
            }
        }

        record MetadataSupplementer(Expr key, Expr body) implements BlockDirective {
            @Override
            public Expr blockDirectiveBody() {
                return body;
            }
        }
    }

    private static void traceFieldUse(ExprContext xx, QExprId loc, Opt<Type> receiver, ConstKey key, CodeValue keyCv) {
        Opt<Unique> identity = Opt.none();
        Opt<QExprId> definition = Opt.none();
        if (receiver.optIsSome()) {
            var metadataAspect = GenAspectMetadata.getMaybe(xx, receiver.optUnwrap());
            if (metadataAspect.optIsSome()) {
                var denotes = metadataAspect.optUnwrap().aspectMetadataDenotes();
                if (denotes.optIsSome()) {
                    var denotedAspect = GenAspectMetadata.getMaybe(xx, denotes.optUnwrap());
                    if (denotedAspect.optIsSome()) metadataAspect = denotedAspect;
                }
                identity = metadataAspect.optUnwrap().aspectMetadataIdentity();
                definition = metadataAspect.optUnwrap().aspectMetadataDefinition(key);
            }
        }
        xx.vx.ix.trace.fieldUse(loc, identity, key, definition, DynUtil.literalOrigin(xx, keyCv));
    }

    private record ScopeUseFound(ScopeLevel.Entry entry, Code keyCode) {}

    private static Opt<ScopeUseFound> scopeUseEntry(ExprContext xx, QExprId loc, Erb erb, Expr.ScopeUse p) {
        var keyOpt = erb.mustCv(xx, constEvalOperand(xx, p.key()));
        if (keyOpt.optIsNone()) return Opt.none();
        var key = keyOpt.optUnwrap();
        var keyVal = (Opt.Some<Value>) key.value();
        var keyConstOpt = erb.mustEr(Eval.extractConstKey(xx, exprLoc(xx, p.key()), keyVal.value()));
        if (keyConstOpt.optIsNone()) return Opt.none();
        var ck = keyConstOpt.optUnwrap();
        var found = xx.scope.entryNamed(ck);
        if (found.optIsSome()) {
            var site = found.optUnwrap().site;
            if (site.optIsSome()) {
                xx.vx.ix.bindNote(CallRecords.bindSiteOf(site.optUnwrap()), BindUse.READ);
                xx.vx.ix.trace.scopeUse(loc, site.optUnwrap(), DynUtil.literalOrigin(xx, key));
            }
            return Opt.some(new ScopeUseFound(found.optUnwrap(), key.code()));
        }
        erb.errPush("No bound value named " + ck.constKeyToCanonical());
        return Opt.none();
    }

    static void entryDropNote(ExprContext xx, ScopeLevel.Entry entry, Opt<CodeValue> drop) {
        if (drop.optIsSome() && entry.site.optIsSome()) {
            xx.vx.ix.bindNote(CallRecords.bindSiteOf(entry.site.optUnwrap()), BindUse.DROPPED);
        }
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
        if (drop.optIsNone() || drop.optUnwrap().code().codeIsNone()) return Opt.some(finCv.code());
        if (drop.optUnwrap().controlEnded()) {
            erb.errPush("finally: the block must fall through (its value's drop ends control)");
            return Opt.none();
        }
        return erb.mustEr(
                xx.target.targetSeq(loc, TList.of(finCv.code(), drop.optUnwrap().code())));
    }

    private static Opt<CodeValue> constEvalOperandPending(ExprContext xx, Erb erb, Expr expr) {
        var opt = erb.mustCv(xx, constEvalOperand(xx, expr));
        if (opt.optIsNone()) return opt;
        var cv = opt.optUnwrap();
        if (cv.value().optIsSome()) xx.scope.pushTemp(cv.value().optUnwrap());
        return opt;
    }

    private static boolean exprIsBindingPlace(Expr expr) {
        return switch (expr.variant()) {
            case Expr.ScopeUse variant -> true;
            case Expr.Field variant -> exprIsBindingPlace(variant.base());
            case Expr.Spliced variant -> exprIsBindingPlace(variant.expr());
            case Expr.Bind variant -> false;
            case Expr.Import variant -> false;
            case Expr.ImportOverride variant -> false;
            case Expr.RegisterMetadataSupplementer variant -> false;
            case Expr.As variant -> false;
            case Expr.Call variant -> false;
            case Expr.Pipe variant -> false;
            case Expr.Loop variant -> false;
            case Expr.Graft.Pending variant -> false;
            case Expr.Graft.Evaluated variant -> false;
            case Expr.If variant -> false;
            case Expr.Labeled variant -> false;
            case Expr.Lowered variant -> false;
            case Expr.Lower variant -> false;
            case Expr.Match variant -> false;
            case Expr.OperatorBinary variant -> false;
            case Expr.OperatorUnary variant -> false;
            case Expr.Record variant -> false;
            case Expr.Return variant -> false;
            case Expr.Seq variant -> false;
            case Expr.Set variant -> false;
            case Expr.Stage variant -> false;
            case Expr.Try variant -> false;
            case Expr.Tuple variant -> false;
        };
    }

    private static TList<Code> operandPendingClose(ExprContext xx, int operandBase) {
        var blocks = new TList<Code>();
        for (int i = operandBase; i < xx.scope.levelCount(); i++) {
            switch (xx.scope.levelAt(i)) {
                case ScopeLevel.Temp scopeLevel ->
                    blocks.addAll(scopeLevel.scopeLevelEmission().blocks());
                case ScopeLevel.Place scopeLevel ->
                    blocks.addAll(scopeLevel.scopeLevelEmission().blocks());
                case ScopeLevel.Entry scopeLevel ->
                    throw new AssertionError(
                            "pending operand close: level above the operand base is not a pending operand");
                case ScopeLevel.Labeled scopeLevel ->
                    throw new AssertionError(
                            "pending operand close: level above the operand base is not a pending operand");
                case ScopeLevel.Catch scopeLevel ->
                    throw new AssertionError(
                            "pending operand close: level above the operand base is not a pending operand");
                case ScopeLevel.Finally scopeLevel ->
                    throw new AssertionError(
                            "pending operand close: level above the operand base is not a pending operand");
            }
        }
        xx.scope.popToLevelCount(operandBase);
        return blocks;
    }

    private static Opt<CodeValue> withPendingBlocks(
            ExprContext xx, QExprId loc, Erb erb, CodeValue cv, TList<Code> blocks) {
        if (blocks.isEmpty()) return Opt.some(cv);
        var spliceOpt = blocksSplice(xx, loc, blocks, erb, !cv.controlEnded());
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
            case EResult.Ok<CodeValue> result -> cv = result.value();
            case EResult.Errs<CodeValue> result -> {
                return res;
            }
            case EResult.Mixed<CodeValue> result -> cv = result.value();
        }
        if (cv.value().optIsSome()) xx.scope.pushTemp(cv.value().optUnwrap());
        return res;
    }

    private static Opt<Scope> catchEntryScope(ExprContext xx, QExprId loc, Erb erb, TList<Scope> arrivals) {
        var tryLevelCount = xx.scope.levelCount();
        for (var arrival : arrivals) arrival.popToLevelCount(tryLevelCount);
        var first = arrivals.get(0);
        var rest = new TList<Scope>(arrivals.size() - 1);
        for (int ai = 1; ai < arrivals.size(); ai++) rest.add(arrivals.get(ai));
        if (!erb.mustMerge(first.merge(xx, loc, rest))) return Opt.none();
        return Opt.some(first);
    }

    private record CatchBodyEval(ScopeLevel.Entry payloadEntry, Target.InitialBindResult bind, EvalRes ev) {}

    private static Opt<CatchBodyEval> catchBodyEval(
            ExprContext xx, QExprId loc, Erb erb, Expr.TryCatch catchObj, Type excType, Scope catchScope) {
        xx.vx.ix.statementNote(catchObj.body());
        var nameCvOpt = erb.mustCv(xx, constEvalOperand(xx, catchObj.bindingName()));
        if (nameCvOpt.optIsNone()) return Opt.none();
        var nameValue = (Opt.Some<Value>) nameCvOpt.optUnwrap().value();
        var nameKeyOpt = erb.mustEr(Eval.extractConstKey(xx, loc, nameValue.value()));
        if (nameKeyOpt.optIsNone()) return Opt.none();
        var bindOpt = erb.mustEr(xx.target.targetInitialBind(xx, loc, excType));
        if (bindOpt.optIsNone()) return Opt.none();
        var bind = bindOpt.optUnwrap();
        var payloadEntry = catchScope.pushNamed(nameKeyOpt.optUnwrap(), bind.binding());
        var evOpt = erb.mustErKeep(constEval(armContext(xx, catchScope), catchObj.body()));
        if (evOpt.optIsNone()) return Opt.none();
        return Opt.some(new CatchBodyEval(payloadEntry, bind, evOpt.optUnwrap()));
    }

    private static Opt<CodeValue> entryDrop(
            ExprContext xx, QExprId loc, Erb erb, Scope ranScope, ScopeLevel.Entry entry, boolean ended) {
        var top = ranScope.levelTop();
        ScopeLevel.Entry current;
        switch (top) {
            case ScopeLevel.Entry scopeLevel -> current = scopeLevel;
            case ScopeLevel.Labeled scopeLevel ->
                throw new AssertionError("entry drop: top level is not the expected entry");
            case ScopeLevel.Temp scopeLevel ->
                throw new AssertionError("entry drop: top level is not the expected entry");
            case ScopeLevel.Place scopeLevel ->
                throw new AssertionError("entry drop: top level is not the expected entry");
            case ScopeLevel.Catch scopeLevel ->
                throw new AssertionError("entry drop: top level is not the expected entry");
            case ScopeLevel.Finally scopeLevel ->
                throw new AssertionError("entry drop: top level is not the expected entry");
        }
        if (current.scopeLevelEmission().id != entry.scopeLevelEmission().id) {
            throw new AssertionError("entry drop: top level is not the expected entry");
        }
        if (ended) return Opt.some(new CodeValue(Code.none(loc), EvalOutcome.NO_VALUE));
        var ranXx = new ExprContext(ranScope, xx.target, xx.vx, xx.compileConfig, xx.currentExceptionType, xx.site);
        int dropLevel = ranScope.levelCount() - 1;
        var dropResOk = erb.mustEr(Eval.dropBinding(ranXx, loc, current.binding, dropLevel));
        if (dropResOk.optIsNone()) return Opt.none();
        entryDropNote(xx, current, dropResOk.optUnwrap());
        if (dropResOk.optUnwrap().optIsNone()) return Opt.some(new CodeValue(Code.none(loc), EvalOutcome.NO_VALUE));
        return erb.mustEr(ScopeChains.dropGuarded(
                ranXx, loc, dropLevel, dropResOk.optUnwrap().optUnwrap()));
    }

    private static void popByBox(Scope scope, ScopeLevel level) {
        var top = scope.pop();
        if (top.scopeLevelEmission().id != level.scopeLevelEmission().id) {
            throw new AssertionError("scope level pop does not match the owning level");
        }
    }

    private static Opt<Code> seqCode(ExprContext xx, QExprId loc, Erb erb, TList<Code> parts) {
        return erb.mustEr(xx.target.targetSeq(loc, parts));
    }

    private static Opt<Code> blocksSplice(ExprContext xx, QExprId loc, TList<Code> blocks, Erb erb, boolean reachable) {
        if (blocks.isEmpty()) return Opt.some(Code.none(loc));
        if (!reachable) {
            var parts = new TList<Code>();
            parts.addAll(blocks);
            blocks.clear();
            return seqCode(xx, loc, erb, parts);
        }
        var skip = new JumpKey();
        var jumpOpt = erb.mustEr(xx.target.targetJump(loc, skip));
        var landOpt = erb.mustEr(xx.target.targetLand(xx, loc, skip, Opt.none()));
        if (jumpOpt.optIsNone() || landOpt.optIsNone()) return Opt.none();
        var parts = new TList<Code>();
        parts.add(jumpOpt.optUnwrap());
        parts.addAll(blocks);
        blocks.clear();
        parts.add(landOpt.optUnwrap().code());
        return seqCode(xx, loc, erb, parts);
    }

    private static ExprContext armContext(ExprContext xx, Scope scope) {
        return new ExprContext(scope, xx.target, xx.vx, xx.compileConfig, xx.currentExceptionType, xx.site);
    }

    private static CodeValue siteValue(CodeValue land, Opt<Value> value, Opt<Type> argument) {
        if (argument.optIsSome()) return land;
        return switch (value) {
            case Opt.None<Value> opt -> land;
            case Opt.Some<Value> opt -> new CodeValue(land.code(), EvalOutcome.ofValue(opt.value()));
        };
    }

    private record MatchArm(CodeValue cv, Scope scope) {}

    private static Opt<MatchArm> matchArm(
            ExprContext xx,
            QExprId loc,
            Erb erb,
            ExprContext armXx,
            ConstKey elementKey,
            CodeValue element,
            Expr body) {
        xx.vx.ix.statementNote(body);
        var bindAspectOpt = erb.mustEr(
                GenAspectBind.get(armXx, loc, element.value().optUnwrap().valueType()));
        if (bindAspectOpt.optIsNone()) return Opt.none();
        var bindOpt = erb.mustEr(bindAspectOpt.optUnwrap().aspectBindBind(armXx, loc, element));
        if (bindOpt.optIsNone()) return Opt.none();
        var bind = bindOpt.optUnwrap();
        var entry = armXx.scope.pushNamed(elementKey, bind.binding());
        var bodyOpt = erb.mustErKeep(constEval(armXx, body));
        if (bodyOpt.optIsNone()) return Opt.none();
        var bodyEv = bodyOpt.optUnwrap();
        var ranScope = bodyEv.scope();
        var bodyCv = bodyEv.cv();
        if (bodyCv.value().optIsSome()) {
            var exitOpt = erb.mustEr(xx.target.targetExitValue(armXx, loc, bodyCv));
            if (exitOpt.optIsNone()) return Opt.none();
            bodyCv = exitOpt.optUnwrap().cv();
        }
        var dropOpt = entryDrop(xx, loc, erb, ranScope, entry, bodyCv.controlEnded());
        if (dropOpt.optIsNone()) return Opt.none();
        boolean ended = bodyCv.controlEnded() || dropOpt.optUnwrap().controlEnded();
        var spliceOpt = blocksSplice(armXx, loc, entry.scopeLevelEmission().blocks(), erb, !ended);
        if (spliceOpt.optIsNone()) return Opt.none();
        var seq = seqCode(
                xx,
                loc,
                erb,
                TList.of(bind.code(), bodyCv.code(), dropOpt.optUnwrap().code(), spliceOpt.optUnwrap()));
        if (seq.optIsNone()) return Opt.none();
        popByBox(ranScope, entry);
        return Opt.some(new MatchArm(
                new CodeValue(seq.optUnwrap(), ended ? EvalOutcome.CONTROL_ENDED : bodyCv.outcome()), ranScope));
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
            case ScopeLevel.Labeled scopeLevel -> top = scopeLevel;
            case ScopeLevel.Entry scopeLevel ->
                throw new AssertionError("labeledConsume: consumer level is not on top");
            case ScopeLevel.Temp scopeLevel -> throw new AssertionError("labeledConsume: consumer level is not on top");
            case ScopeLevel.Place scopeLevel ->
                throw new AssertionError("labeledConsume: consumer level is not on top");
            case ScopeLevel.Catch scopeLevel ->
                throw new AssertionError("labeledConsume: consumer level is not on top");
            case ScopeLevel.Finally scopeLevel ->
                throw new AssertionError("labeledConsume: consumer level is not on top");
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
        boolean fallsThrough = switch (innerCv.outcome()) {
            case EvalOutcome.ControlEnded evalOutcome -> false;
            case EvalOutcome.NoValue evalOutcome -> true;
            case EvalOutcome.HasValue evalOutcome -> true;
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
                var landOpt = erb.mustEr(xx.target.targetLand(xx, loc, level.end, Opt.none()));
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
            var landOpt = erb.mustEr(xx.target.targetLand(xx, loc, level.end, Opt.none()));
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
            var siteLandOpt = erb.mustEr(xx.target.targetLand(siteXx, loc, a.stub(), a.argument()));
            if (siteLandOpt.optIsNone()) return EResult.errs(erb.errors());
            arms.add(new Arm(siteXx, siteValue(siteLandOpt.optUnwrap(), a.value(), a.argument())));
        }
        var fallStub = new JumpKey();
        if (fallsThrough) {
            var fallLandOpt = erb.mustEr(xx.target.targetLand(xx, loc, fallStub, fallArgument));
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
        var landOpt = erb.mustEr(xx.target.targetLand(xx, loc, level.end, argument));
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
            case Expr.Lower variant -> {
                int newLd = ld + 1;
                if (newLd - sd == 1) {
                    out.add(variant.expr());
                } else {
                    findMatchedLowersInner(variant.expr(), sd, newLd, out);
                }
            }
            case Expr.Stage variant -> findMatchedLowersInner(variant.expr(), sd + 1, ld, out);
            case Expr.Import variant -> findMatchedLowersInner(variant.arg(), sd, ld, out);
            case Expr.ImportOverride variant -> findMatchedLowersInner(variant.body(), sd + 1, ld, out);
            case Expr.RegisterMetadataSupplementer variant -> {
                findMatchedLowersInner(variant.key(), sd, ld, out);
                findMatchedLowersInner(variant.body(), sd + 1, ld, out);
            }
            case Expr.Graft.Pending variant -> findMatchedLowersInner(variant.expr(), sd, ld, out);
            case Expr.Graft.Evaluated variant -> {}
            case Expr.Lowered variant -> {}
            case Expr.Spliced variant -> findMatchedLowersInner(variant.expr(), sd, ld, out);
            case Expr.ScopeUse variant -> findMatchedLowersInner(variant.key(), sd, ld, out);
            case Expr.Labeled variant -> findMatchedLowersInner(variant.inner(), sd, ld, out);
            case Expr.Return variant -> {
                if (variant.value().optIsSome())
                    findMatchedLowersInner(variant.value().optUnwrap(), sd, ld, out);
            }
            case Expr.As variant -> {
                findMatchedLowersInner(variant.base(), sd, ld, out);
                findMatchedLowersInner(variant.target(), sd, ld, out);
            }
            case Expr.Call variant -> {
                findMatchedLowersInner(variant.func(), sd, ld, out);
                findMatchedLowersInner(variant.arg(), sd, ld, out);
            }
            case Expr.Pipe variant -> {
                findMatchedLowersInner(variant.self(), sd, ld, out);
                findMatchedLowersInner(variant.func(), sd, ld, out);
                findMatchedLowersInner(variant.arg(), sd, ld, out);
            }
            case Expr.Bind variant -> {
                findMatchedLowersInner(variant.base(), sd, ld, out);
                findMatchedLowersInner(variant.value(), sd, ld, out);
            }
            case Expr.Set variant -> {
                findMatchedLowersInner(variant.base(), sd, ld, out);
                findMatchedLowersInner(variant.value(), sd, ld, out);
            }
            case Expr.Field variant -> {
                findMatchedLowersInner(variant.base(), sd, ld, out);
                findMatchedLowersInner(variant.key(), sd, ld, out);
            }
            case Expr.Seq variant -> {
                for (var sub : variant.exprs()) findMatchedLowersInner(sub, sd, ld, out);
            }
            case Expr.Tuple variant -> {
                for (var el : variant.elements()) findMatchedLowersInner(el, sd, ld, out);
            }
            case Expr.Record variant -> {
                for (var entry : variant.entries()) {
                    findMatchedLowersInner(entry.key(), sd, ld, out);
                    findMatchedLowersInner(entry.value(), sd, ld, out);
                }
            }
            case Expr.If variant -> {
                for (var b : variant.conditions()) {
                    findMatchedLowersInner(b.condition(), sd, ld, out);
                    findMatchedLowersInner(b.body(), sd, ld, out);
                }
                if (variant.else_().optIsSome()) {
                    findMatchedLowersInner(variant.else_().optUnwrap(), sd, ld, out);
                }
            }
            case Expr.OperatorBinary variant -> {
                findMatchedLowersInner(variant.base(), sd, ld, out);
                findMatchedLowersInner(variant.reference(), sd, ld, out);
            }
            case Expr.OperatorUnary variant -> findMatchedLowersInner(variant.base(), sd, ld, out);
            case Expr.Loop variant -> findMatchedLowersInner(variant.body(), sd, ld, out);
            case Expr.Match variant -> {
                findMatchedLowersInner(variant.base(), sd, ld, out);
                findMatchedLowersInner(variant.elementKey(), sd, ld, out);
                for (var c : variant.cases()) {
                    findMatchedLowersInner(c.condition(), sd, ld, out);
                    findMatchedLowersInner(c.body(), sd, ld, out);
                }
                if (variant.fallback().optIsSome()) {
                    findMatchedLowersInner(variant.fallback().optUnwrap(), sd, ld, out);
                }
            }
            case Expr.Try variant -> {
                findMatchedLowersInner(variant.body(), sd, ld, out);
                if (variant.catchClause().optIsSome()) {
                    var cs = variant.catchClause().optUnwrap();
                    findMatchedLowersInner(cs.bindingName(), sd, ld, out);
                    findMatchedLowersInner(cs.exceptionType(), sd, ld, out);
                    findMatchedLowersInner(cs.body(), sd, ld, out);
                }
                if (variant.finallyBlock().optIsSome()) {
                    findMatchedLowersInner(variant.finallyBlock().optUnwrap(), sd, ld, out);
                }
            }
        }
    }

    private static void findMatchedGraftsInner(Expr expr, int sd, TList<Expr> out) {
        switch (expr.variant()) {
            case Expr.Graft.Pending variant -> {
                if (sd == 0) out.add(variant.expr());
                else findMatchedGraftsInner(variant.expr(), sd, out);
            }
            case Expr.Graft.Evaluated variant -> {}
            case Expr.Stage variant -> findMatchedGraftsInner(variant.expr(), sd + 1, out);
            case Expr.Import variant -> findMatchedGraftsInner(variant.arg(), sd, out);
            case Expr.ImportOverride variant -> findMatchedGraftsInner(variant.body(), sd + 1, out);
            case Expr.RegisterMetadataSupplementer variant -> {
                findMatchedGraftsInner(variant.key(), sd, out);
                findMatchedGraftsInner(variant.body(), sd + 1, out);
            }
            case Expr.Lower variant -> findMatchedGraftsInner(variant.expr(), sd, out);
            case Expr.Lowered variant -> {}
            case Expr.Spliced variant -> findMatchedGraftsInner(variant.expr(), sd, out);
            case Expr.ScopeUse variant -> findMatchedGraftsInner(variant.key(), sd, out);
            case Expr.Labeled variant -> findMatchedGraftsInner(variant.inner(), sd, out);
            case Expr.Return variant -> {
                if (variant.value().optIsSome())
                    findMatchedGraftsInner(variant.value().optUnwrap(), sd, out);
            }
            case Expr.As variant -> {
                findMatchedGraftsInner(variant.base(), sd, out);
                findMatchedGraftsInner(variant.target(), sd, out);
            }
            case Expr.Call variant -> {
                findMatchedGraftsInner(variant.func(), sd, out);
                findMatchedGraftsInner(variant.arg(), sd, out);
            }
            case Expr.Pipe variant -> {
                findMatchedGraftsInner(variant.self(), sd, out);
                findMatchedGraftsInner(variant.func(), sd, out);
                findMatchedGraftsInner(variant.arg(), sd, out);
            }
            case Expr.Bind variant -> {
                findMatchedGraftsInner(variant.base(), sd, out);
                findMatchedGraftsInner(variant.value(), sd, out);
            }
            case Expr.Set variant -> {
                findMatchedGraftsInner(variant.base(), sd, out);
                findMatchedGraftsInner(variant.value(), sd, out);
            }
            case Expr.Field variant -> {
                findMatchedGraftsInner(variant.base(), sd, out);
                findMatchedGraftsInner(variant.key(), sd, out);
            }
            case Expr.Seq variant -> {
                for (var sub : variant.exprs()) findMatchedGraftsInner(sub, sd, out);
            }
            case Expr.Tuple variant -> {
                for (var el : variant.elements()) findMatchedGraftsInner(el, sd, out);
            }
            case Expr.Record variant -> {
                for (var entry : variant.entries()) {
                    findMatchedGraftsInner(entry.key(), sd, out);
                    findMatchedGraftsInner(entry.value(), sd, out);
                }
            }
            case Expr.If variant -> {
                for (var b : variant.conditions()) {
                    findMatchedGraftsInner(b.condition(), sd, out);
                    findMatchedGraftsInner(b.body(), sd, out);
                }
                if (variant.else_().optIsSome()) {
                    findMatchedGraftsInner(variant.else_().optUnwrap(), sd, out);
                }
            }
            case Expr.OperatorBinary variant -> {
                findMatchedGraftsInner(variant.base(), sd, out);
                findMatchedGraftsInner(variant.reference(), sd, out);
            }
            case Expr.OperatorUnary variant -> findMatchedGraftsInner(variant.base(), sd, out);
            case Expr.Loop variant -> findMatchedGraftsInner(variant.body(), sd, out);
            case Expr.Match variant -> {
                findMatchedGraftsInner(variant.base(), sd, out);
                findMatchedGraftsInner(variant.elementKey(), sd, out);
                for (var c : variant.cases()) {
                    findMatchedGraftsInner(c.condition(), sd, out);
                    findMatchedGraftsInner(c.body(), sd, out);
                }
                if (variant.fallback().optIsSome()) {
                    findMatchedGraftsInner(variant.fallback().optUnwrap(), sd, out);
                }
            }
            case Expr.Try variant -> {
                findMatchedGraftsInner(variant.body(), sd, out);
                if (variant.catchClause().optIsSome()) {
                    var cs = variant.catchClause().optUnwrap();
                    findMatchedGraftsInner(cs.bindingName(), sd, out);
                    findMatchedGraftsInner(cs.exceptionType(), sd, out);
                    findMatchedGraftsInner(cs.body(), sd, out);
                }
                if (variant.finallyBlock().optIsSome()) {
                    findMatchedGraftsInner(variant.finallyBlock().optUnwrap(), sd, out);
                }
            }
        }
    }
}
