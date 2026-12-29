package compilerxyz.main.tests;

import compilerxyz.main.langhelp.tools.ToolModule;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.main.safejson.JsonValueArray;
import compilerxyz.main.safejson.JsonValueObject;
import compilerxyz.main.safejson.JsonValueString;
import compilerxyz.main.syntax.BinaryOperator;
import compilerxyz.main.syntax.ExprId;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceLiteral;
import compilerxyz.main.syntax.UnaryOperator;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;
import java.util.function.Function;

public final class TestMb {
    private long nextPhraseId = 0;

    public ExprId id() {
        return new ExprId(nextPhraseId++);
    }

    public SourceExpr num(double v) {
        return new SourceExpr(id(), new SourceExpr.Literal(new SourceLiteral.Number(v)));
    }

    public SourceExpr str(String s) {
        return new SourceExpr(id(), new SourceExpr.Literal(new SourceLiteral.Str(s)));
    }

    public SourceExpr bool(boolean v) {
        return new SourceExpr(id(), new SourceExpr.Literal(new SourceLiteral.Bool(v)));
    }

    public SourceExpr annotationAttached(TList<JsonValue> annotations, SourceExpr child) {
        return new SourceExpr(id(), new SourceExpr.AnnotationAttached(annotations, child));
    }

    public SourceExpr annotatedAll(SourceExpr expr) {
        var inner =
                ToolModule.rewrite(expr, sub -> sub.id().equals(expr.id()) ? Opt.none() : Opt.some(annotatedAll(sub)));
        var text = new TOrderedMap<String, JsonValue>();
        text.put("text", new JsonValueString("about " + expr.id().value()));
        var paragraph = new TOrderedMap<String, JsonValue>();
        paragraph.put("paragraph", new JsonValueArray(TList.of(new JsonValueObject(text))));
        var comment = new TOrderedMap<String, JsonValue>();
        comment.put("comment", new JsonValueArray(TList.of(new JsonValueObject(paragraph))));
        return annotationAttached(TList.of(new JsonValueObject(comment)), inner);
    }

    public SourceExpr annotationStandalone(JsonValue annotation) {
        return new SourceExpr(id(), new SourceExpr.AnnotationStandalone(annotation));
    }

    public SourceExpr as(SourceExpr base, SourceExpr target) {
        return new SourceExpr(id(), new SourceExpr.As(base, target));
    }

    public SourceExpr bind(String key, SourceExpr value) {
        return new SourceExpr(id(), new SourceExpr.Bind(str(key), value));
    }

    public SourceExpr bindKey(SourceExpr key, SourceExpr value) {
        return new SourceExpr(id(), new SourceExpr.Bind(key, value));
    }

    public SourceExpr scopeUseKey(SourceExpr key) {
        return new SourceExpr(id(), new SourceExpr.ScopeUse(key));
    }

    public SourceExpr call(SourceExpr func, SourceExpr arg) {
        return new SourceExpr(id(), new SourceExpr.Call(func, arg));
    }

    public SourceExpr field(SourceExpr base, SourceExpr key) {
        return new SourceExpr(id(), new SourceExpr.Field(base, key));
    }

    public SourceExpr pipe(SourceExpr self, SourceExpr func, SourceExpr arg) {
        return new SourceExpr(id(), new SourceExpr.Pipe(self, func, arg));
    }

    public SourceExpr foreach(SourceExpr base, SourceExpr elementKey, SourceExpr body) {
        return new SourceExpr(id(), new SourceExpr.Foreach(base, elementKey, body));
    }

    public SourceExpr graft(SourceExpr expr) {
        return new SourceExpr(id(), new SourceExpr.Graft(expr));
    }

    public SourceExpr importExpr(SourceExpr spec) {
        var entry = new SourceExpr.RecordEntry(str("v"), call(builtin("source", "virtual"), spec));
        var rec = record(TList.of(entry));
        return field(new SourceExpr(id(), new SourceExpr.Import(rec)), str("v"));
    }

    public SourceExpr sourceLocal(SourceExpr path) {
        return call(builtin("source", "local"), path);
    }

    public SourceExpr sourceRemote(SourceExpr url, SourceExpr hash) {
        return call(builtin("source", "remote", "http"), tuple(TList.of(url, hash)));
    }

    public SourceExpr sourceGit(SourceExpr url, SourceExpr commit) {
        return call(builtin("source", "remote", "git"), tuple(TList.of(url, commit)));
    }

    public SourceExpr importRecord(TList<SourceExpr.RecordEntry> entries) {
        return new SourceExpr(id(), new SourceExpr.Import(record(entries)));
    }

    public SourceExpr importOverride(SourceExpr body) {
        return new SourceExpr(id(), new SourceExpr.ImportOverride(body));
    }

    public SourceExpr registerMetadataSupplementer(SourceExpr key, SourceExpr body) {
        return new SourceExpr(id(), new SourceExpr.RegisterMetadataSupplementer(key, body));
    }

    public SourceExpr loop(SourceExpr body) {
        return new SourceExpr(id(), new SourceExpr.Loop(body));
    }

    public SourceExpr labeled(String label, SourceExpr inner) {
        return new SourceExpr(id(), new SourceExpr.Labeled(label, inner));
    }

    public SourceExpr return_(Opt<String> label, Opt<SourceExpr> value) {
        return new SourceExpr(id(), new SourceExpr.Return(label, value));
    }

    public SourceExpr return_(SourceExpr value) {
        return return_(Opt.none(), Opt.some(value));
    }

    public SourceExpr return_(String label, SourceExpr value) {
        return return_(Opt.some(label), Opt.some(value));
    }

    public SourceExpr returnLabel(String label) {
        return return_(Opt.some(label), Opt.none());
    }

    public SourceExpr returnEmpty() {
        return return_(Opt.none(), Opt.none());
    }

    public SourceExpr lower(SourceExpr expr) {
        return new SourceExpr(id(), new SourceExpr.Lower(expr));
    }

    public SourceExpr operatorBinary(BinaryOperator op, SourceExpr base, SourceExpr reference) {
        return new SourceExpr(id(), new SourceExpr.OperatorBinary(op, base, reference));
    }

    public SourceExpr operatorUnary(UnaryOperator op, SourceExpr base) {
        return new SourceExpr(id(), new SourceExpr.OperatorUnary(op, base));
    }

    public SourceExpr operatorAdd(SourceExpr base, SourceExpr reference) {
        return operatorBinary(BinaryOperator.ADD, base, reference);
    }

    public SourceExpr operatorSub(SourceExpr base, SourceExpr reference) {
        return operatorBinary(BinaryOperator.SUB, base, reference);
    }

    public SourceExpr operatorMul(SourceExpr base, SourceExpr reference) {
        return operatorBinary(BinaryOperator.MUL, base, reference);
    }

    public SourceExpr operatorDiv(SourceExpr base, SourceExpr reference) {
        return operatorBinary(BinaryOperator.DIV, base, reference);
    }

    public SourceExpr operatorMod(SourceExpr base, SourceExpr reference) {
        return operatorBinary(BinaryOperator.MOD, base, reference);
    }

    public SourceExpr operatorAnd(SourceExpr base, SourceExpr reference) {
        return operatorBinary(BinaryOperator.AND, base, reference);
    }

    public SourceExpr operatorOr(SourceExpr base, SourceExpr reference) {
        return operatorBinary(BinaryOperator.OR, base, reference);
    }

    public SourceExpr operatorXor(SourceExpr base, SourceExpr reference) {
        return operatorBinary(BinaryOperator.XOR, base, reference);
    }

    public SourceExpr operatorShl(SourceExpr base, SourceExpr reference) {
        return operatorBinary(BinaryOperator.SHL, base, reference);
    }

    public SourceExpr operatorShr(SourceExpr base, SourceExpr reference) {
        return operatorBinary(BinaryOperator.SHR, base, reference);
    }

    public SourceExpr operatorUshr(SourceExpr base, SourceExpr reference) {
        return operatorBinary(BinaryOperator.USHR, base, reference);
    }

    public SourceExpr operatorEq(SourceExpr base, SourceExpr reference) {
        return operatorBinary(BinaryOperator.EQ, base, reference);
    }

    public SourceExpr operatorNe(SourceExpr base, SourceExpr reference) {
        return operatorBinary(BinaryOperator.NE, base, reference);
    }

    public SourceExpr operatorLt(SourceExpr base, SourceExpr reference) {
        return operatorBinary(BinaryOperator.LT, base, reference);
    }

    public SourceExpr operatorLe(SourceExpr base, SourceExpr reference) {
        return operatorBinary(BinaryOperator.LE, base, reference);
    }

    public SourceExpr operatorGt(SourceExpr base, SourceExpr reference) {
        return operatorBinary(BinaryOperator.GT, base, reference);
    }

    public SourceExpr operatorGe(SourceExpr base, SourceExpr reference) {
        return operatorBinary(BinaryOperator.GE, base, reference);
    }

    public SourceExpr operatorNeg(SourceExpr base) {
        return operatorUnary(UnaryOperator.NEG, base);
    }

    public SourceExpr operatorBitNot(SourceExpr base) {
        return operatorUnary(UnaryOperator.BITNOT, base);
    }

    public SourceExpr record(TList<SourceExpr.RecordEntry> entries) {
        return new SourceExpr(id(), new SourceExpr.Record(entries));
    }

    public SourceExpr scopeUse(String key) {
        return new SourceExpr(id(), new SourceExpr.ScopeUse(str(key)));
    }

    public SourceExpr seq(TList<SourceExpr> exprs) {
        return new SourceExpr(id(), new SourceExpr.Seq(exprs));
    }

    public SourceExpr set(SourceExpr base, SourceExpr value) {
        return new SourceExpr(id(), new SourceExpr.Set(base, value));
    }

    public SourceExpr stage(SourceExpr expr) {
        return new SourceExpr(id(), new SourceExpr.Stage(expr));
    }

    public SourceExpr tryExpr(SourceExpr body, Opt<SourceExpr.TryCatch> catchClause, Opt<SourceExpr> finallyBlock) {
        return new SourceExpr(id(), new SourceExpr.Try(body, catchClause, finallyBlock));
    }

    public SourceExpr tuple(TList<SourceExpr> values) {
        return new SourceExpr(id(), new SourceExpr.Tuple(values));
    }

    public SourceExpr builtin(String... path) {
        var expr = scopeUse("builtins");
        for (var segment : path) {
            expr = field(expr, str(segment));
        }
        return expr;
    }

    public SourceExpr log() {
        return builtin("log");
    }

    public SourceExpr panic(SourceExpr message) {
        return call(builtin("panic"), message);
    }

    public SourceExpr throw_(SourceExpr value) {
        return call(builtin("throw"), value);
    }

    public SourceExpr eresultCveOk(SourceExpr value) {
        return call(field(call(typesEresult(), typesCodeValue()), str("ok")), value);
    }

    public SourceExpr useValue(SourceExpr useResult) {
        return matchEr(useResult, "__use_r", scopeUse("__use_r"), errs -> panic(str("binding use failed")));
    }

    public SourceExpr setDone(SourceExpr setResult) {
        return matchEr(setResult, "__set_r", scopeUse("__set_r"), errs -> panic(str("binding set failed")));
    }

    public SourceExpr bindingDropViaUse() {
        return call(
                builtin("eval", "drop_value"),
                recordOf(TList.of(
                        new RecordPair("xx", field(scopeUse("arg"), str("xx"))),
                        new RecordPair("loc", field(scopeUse("arg"), str("loc"))),
                        new RecordPair(
                                "cv",
                                useValue(pipe(
                                        scopeUse("outer"),
                                        field(evalBinding(), str("use")),
                                        recordOf(TList.of(
                                                new RecordPair("xx", field(scopeUse("arg"), str("xx"))),
                                                new RecordPair("loc", field(scopeUse("arg"), str("loc"))),
                                                new RecordPair(
                                                        "setter",
                                                        call(builtin("eval", "binding_setter_consumed"), tupleOf())),
                                                new RecordPair(
                                                        "code",
                                                        call(
                                                                builtin("eval", "code_none"),
                                                                field(scopeUse("arg"), str("loc"))))))))))));
    }

    public SourceExpr define() {
        return builtin("define");
    }

    public SourceExpr evalAspectField() {
        return builtin("eval", "aspect_field");
    }

    public SourceExpr evalAspectLookup() {
        return builtin("eval", "aspect_lookup");
    }

    public SourceExpr evalAspectStringDynamic() {
        return builtin("eval", "aspect_string_dynamic");
    }

    public SourceExpr evalAspectDropDynamic() {
        return builtin("eval", "aspect_drop_dynamic");
    }

    public SourceExpr evalAspectConsumeDynamic() {
        return builtin("eval", "aspect_consume_dynamic");
    }

    public SourceExpr evalAspectDynamic() {
        return builtin("eval", "aspect_dynamic");
    }

    public SourceExpr evalAspectNumericDynamic() {
        return builtin("eval", "aspect_numeric_dynamic");
    }

    public SourceExpr evalAspectBindDynamic() {
        return builtin("eval", "aspect_bind_dynamic");
    }

    public SourceExpr evalAspectFieldUseDynamic() {
        return builtin("eval", "aspect_field_use_dynamic");
    }

    public SourceExpr evalAspectElementUseDynamic() {
        return builtin("eval", "aspect_element_use_dynamic");
    }

    public SourceExpr evalAspectSet() {
        return builtin("eval", "aspect_set");
    }

    public SourceExpr evalOperatorAdd() {
        return builtin("eval", "operator_add");
    }

    public SourceExpr mustReinterpret() {
        return builtin("must_reinterpret");
    }

    public SourceExpr reinterpret() {
        return builtin("reinterpret");
    }

    public SourceExpr evalValue() {
        return builtin("eval", "value");
    }

    public SourceExpr evalType() {
        return builtin("eval", "type");
    }

    public SourceExpr typeMergeDefault() {
        return call(
                builtin("eval", "type_merge_default"),
                recordOf(TList.of(
                        new RecordPair("xx", field(scopeUse("arg"), str("xx"))),
                        new RecordPair("loc", field(scopeUse("arg"), str("loc"))),
                        new RecordPair("self", scopeUse("outer")),
                        new RecordPair("others", field(scopeUse("arg"), str("others"))))));
    }

    public SourceExpr evalBinding() {
        return builtin("eval", "binding");
    }

    public SourceExpr evalAspectBind() {
        return builtin("eval", "aspect_bind");
    }

    public SourceExpr evalAspectInitialBind() {
        return builtin("eval", "aspect_initial_bind");
    }

    public SourceExpr evalAspectInt() {
        return builtin("eval", "aspect_int");
    }

    public SourceExpr evalAspectFloatConst() {
        return builtin("eval", "aspect_float_const");
    }

    public SourceExpr evalStrUtf8() {
        return builtin("eval", "str_utf8");
    }

    public SourceExpr evalOperatorBitNot() {
        return builtin("eval", "operator_bit_not");
    }

    public SourceExpr evalAspectBindId() {
        return builtin("eval", "aspect_bind_id");
    }

    public SourceExpr evalAspectDropDynamicId() {
        return builtin("eval", "aspect_drop_dynamic_id");
    }

    public SourceExpr evalAspectConsumeDynamicId() {
        return builtin("eval", "aspect_consume_dynamic_id");
    }

    public SourceExpr evalAspectElementUseDynamicId() {
        return builtin("eval", "aspect_element_use_dynamic_id");
    }

    public SourceExpr evalAspectDynamicId() {
        return builtin("eval", "aspect_dynamic_id");
    }

    public SourceExpr evalAspectNumericDynamicId() {
        return builtin("eval", "aspect_numeric_dynamic_id");
    }

    public SourceExpr evalAspectBindDynamicId() {
        return builtin("eval", "aspect_bind_dynamic_id");
    }

    public SourceExpr evalAspectInitialBindId() {
        return builtin("eval", "aspect_initial_bind_id");
    }

    public SourceExpr evalAspectSetId() {
        return builtin("eval", "aspect_set_id");
    }

    public SourceExpr evalOperatorAddId() {
        return builtin("eval", "aspect_operator_add_id");
    }

    public SourceExpr evalBindResult() {
        return builtin("eval", "bind_result");
    }

    public SourceExpr evalCodeValue() {
        return builtin("eval", "code_value");
    }

    public SourceExpr evalConstEval() {
        return builtin("eval", "const_eval");
    }

    public SourceExpr evalConstEvalFunction() {
        return builtin("eval", "const_eval_function");
    }

    public SourceExpr aspectDelegateDynamic(SourceExpr inner) {
        var option = call(typesOption(), typesAspect());
        var innerDynamic = field(
                call(evalAspectLookup(), tupleOf(inner, evalAspectDynamic(), field(scopeUse("arg"), str("xx")))),
                str("value"));
        return ifOf(
                TList.of(new Branch(
                        operatorEq(field(scopeUse("arg"), str("key")), evalAspectDynamicId()),
                        call(
                                field(option, str("some")),
                                call(mustReinterpret(), tupleOf(innerDynamic, typesAspect()))))),
                Opt.some(call(field(option, str("none")), tupleOf())));
    }

    public SourceExpr evalRetag(SourceExpr loc, SourceExpr cv, SourceExpr type) {
        var value = field(call(field(scopeUse("__retag_cv"), str("value")), tupleOf()), str("value"));
        var retagged = call(
                evalCodeValue(),
                recordOf(TList.of(
                        new RecordPair("code", field(scopeUse("__retag_cv"), str("code"))),
                        new RecordPair(
                                "value",
                                call(
                                        builtin("eval", "value_dynamic"),
                                        recordOf(TList.of(
                                                new RecordPair("source", field(scopeUse("__retag_d"), str("source"))),
                                                new RecordPair("type", type))))))));
        return labeled(
                "__retag",
                seqOf(
                        bind("__retag_cv", cv),
                        return_(
                                "__retag",
                                matchEr(
                                        call(reinterpret(), tupleOf(loc, value, builtin("types", "value_dynamic"))),
                                        "__retag_d",
                                        retagged,
                                        errs -> panic(str("retag: value is not a register"))))));
    }

    public SourceExpr evalTarget() {
        return builtin("eval", "target");
    }

    public SourceExpr typesAspect() {
        return builtin("types", "aspect");
    }

    public SourceExpr typesBool() {
        return builtin("types", "bool");
    }

    public SourceExpr typesBindResult() {
        return builtin("types", "bind_result");
    }

    public SourceExpr typesConstkey() {
        return builtin("types", "constkey");
    }

    public SourceExpr typesCodeValue() {
        return builtin("types", "code_value");
    }

    public SourceExpr typesEresult() {
        return builtin("types", "eresult");
    }

    public SourceExpr typesCode() {
        return builtin("types", "code");
    }

    public SourceExpr typesExpr() {
        return builtin("types", "expr");
    }

    public SourceExpr typesList() {
        return builtin("types", "list");
    }

    public SourceExpr typesArray() {
        return builtin("types", "array");
    }

    public SourceExpr typesMap() {
        return builtin("types", "map");
    }

    public SourceExpr typesObject() {
        return builtin("types", "object");
    }

    public SourceExpr typesIntBox() {
        return builtin("types", "int_box");
    }

    public SourceExpr typesInt() {
        return builtin("types", "int");
    }

    public SourceExpr typesByte() {
        return builtin("types", "byte");
    }

    public SourceExpr typesLong() {
        return builtin("types", "long");
    }

    public SourceExpr typesUbyte() {
        return builtin("types", "ubyte");
    }

    public SourceExpr typesUint() {
        return builtin("types", "uint");
    }

    public SourceExpr typesUlong() {
        return builtin("types", "ulong");
    }

    public SourceExpr typesOption() {
        return builtin("types", "option");
    }

    public SourceExpr optSomeType(SourceExpr typeExpr) {
        return call(field(call(typesOption(), evalType()), str("some")), typeExpr);
    }

    public SourceExpr optNoneType() {
        return call(field(call(typesOption(), evalType()), str("none")), tupleOf());
    }

    public SourceExpr optNoneString() {
        return call(field(call(typesOption(), typesString()), str("none")), tupleOf());
    }

    public SourceExpr typesString() {
        return builtin("types", "string");
    }

    @SafeVarargs
    public final SourceExpr seqOf(SourceExpr... exprs) {
        return seq(TList.of(exprs));
    }

    @SafeVarargs
    public final SourceExpr tupleOf(SourceExpr... values) {
        return tuple(TList.of(values));
    }

    public SourceExpr recordOf(TList<RecordPair> entries) {
        var out = new TList<SourceExpr.RecordEntry>(entries.size());
        for (var e : entries) {
            out.add(new SourceExpr.RecordEntry(str(e.key()), e.value()));
        }
        return record(out);
    }

    public SourceExpr ifOf(TList<Branch> cases, Opt<SourceExpr> elseBody) {
        var out = new TList<SourceExpr.IfBranch>(cases.size());
        for (var b : cases) out.add(new SourceExpr.IfBranch(b.condition(), b.body()));
        return new SourceExpr(id(), new SourceExpr.If(out, elseBody));
    }

    public SourceExpr matchOf(SourceExpr base, SourceExpr elementKey, TList<Branch> cases, Opt<SourceExpr> fallback) {
        var out = new TList<SourceExpr.MatchBranch>(cases.size());
        for (var b : cases) out.add(new SourceExpr.MatchBranch(b.condition(), b.body()));
        return new SourceExpr(id(), new SourceExpr.Match(base, elementKey, out, fallback));
    }

    public SourceExpr constEvalDropCode(SourceExpr constEvalCall) {
        var optionCodeValue = call(typesOption(), typesCodeValue());
        return matchEr(
                constEvalCall,
                "__ce_p",
                call(
                        field(call(typesEresult(), optionCodeValue), str("ok")),
                        call(field(optionCodeValue, str("some")), scopeUse("__ce_p"))),
                errs -> call(field(call(typesEresult(), call(typesOption(), typesCodeValue())), str("errs")), errs));
    }

    public SourceExpr tryCatchFinally(SourceExpr body, Opt<Catch> catchClause, Opt<SourceExpr> finallyBlock) {
        return tryExpr(
                body,
                catchClause.optIsNone()
                        ? Opt.none()
                        : Opt.some(new SourceExpr.TryCatch(
                                str(catchClause.optUnwrap().name()),
                                catchClause.optUnwrap().exceptionType(),
                                catchClause.optUnwrap().body())),
                finallyBlock);
    }

    public record RecordPair(String key, SourceExpr value) {}

    public record Branch(SourceExpr condition, SourceExpr body) {}

    public SourceExpr matchEr(SourceExpr base, String key, SourceExpr ok, Function<SourceExpr, SourceExpr> errs) {
        return matchOf(
                base,
                str(key),
                TList.of(
                        new Branch(str("ok"), ok),
                        new Branch(str("errs"), errs.apply(scopeUse(key))),
                        new Branch(str("mixed"), errs.apply(field(scopeUse(key), str("errs"))))),
                Opt.none());
    }

    public SourceExpr erValue(SourceExpr base) {
        return matchEr(base, "__er_v", scopeUse("__er_v"), errs -> panic(str("eresult has errors")));
    }

    public record Catch(String name, SourceExpr exceptionType, SourceExpr body) {}

    public SourceExpr delegateAspect(SourceExpr underlying, SourceExpr aspectRef, String method, String... argKeys) {
        SourceExpr lookupXx;
        Opt<SourceExpr> callArg;
        if (argKeys.length == 0) {
            lookupXx = field(scopeUse("arg"), str("xx"));
            callArg = Opt.none();
        } else if (argKeys.length == 1) {
            lookupXx = scopeUse("arg");
            callArg = Opt.some(scopeUse("arg"));
        } else {
            lookupXx = field(scopeUse("arg"), str("xx"));
            var args = new TList<RecordPair>(argKeys.length);
            for (var k : argKeys) {
                args.add(new RecordPair(k, field(scopeUse("arg"), str(k))));
            }
            callArg = Opt.some(recordOf(args));
        }
        var receiver = field(call(evalAspectLookup(), tupleOf(underlying, aspectRef, lookupXx)), str("value"));
        return pipe(receiver, field(aspectRef, str(method)), callArg.optIsSome() ? callArg.optUnwrap() : tupleOf());
    }

    public SourceExpr evalAspectArtifact() {
        return builtin("eval", "aspect_artifact");
    }

    public SourceExpr evalAspectDynamicConst() {
        return builtin("eval", "aspect_dynamic_const");
    }

    public SourceExpr artifactExporterImpl(String builderVar) {
        var xx = scopeUse("arg");
        var dynConst = field(
                call(
                        evalAspectLookup(),
                        tupleOf(lower(field(scopeUse(builderVar), str("type"))), evalAspectDynamicConst(), xx)),
                str("value"));
        var constForm = pipe(dynConst, field(evalAspectDynamicConst(), str("const_form")), xx);
        var aspect = field(call(evalAspectLookup(), tupleOf(constForm, evalAspectArtifact(), xx)), str("value"));
        return call(
                field(call(typesOption(), builtin("eval", "artifact_exporter")), str("some")),
                pipe(aspect, field(evalAspectArtifact(), str("exporter")), tupleOf()));
    }
}
