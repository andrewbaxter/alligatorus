package compilerxyz.main.tests;

import static compilerxyz.main.tests.T0130DropThrowTest.compileOk;
import static compilerxyz.main.tests.T0130DropThrowTest.dynTrue;
import static compilerxyz.main.tests.T0130DropThrowTest.messages;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;

import compilerxyz.main.langhelp.Compile;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import org.junit.jupiter.api.Test;

public final class T0254CallArgumentCodeTest {
    private static SourceExpr arg(TestMbShorthand e, String key) {
        return e.fld(e.v("arg"), key);
    }

    private static SourceExpr cveValue(TestMbShorthand e, SourceExpr cv) {
        return e.fld(e.call(e.fld(cv, "value"), e.tup()), "value");
    }

    private static SourceExpr argumentFields(TestMbShorthand e) {
        var mb = e.mb;
        var argument = arg(e, "argument");
        var type = e.pipe(cveValue(e, argument), e.fld(mb.evalValue(), "type"), e.tup());
        var aspectRecord = mb.builtin("eval", "aspect_record");
        var lookup = e.call(mb.evalAspectLookup(), e.tup(type, aspectRecord, arg(e, "xx")));
        return e.pipe(
                e.fld(lookup, "value"),
                e.fld(aspectRecord, "take_fields"),
                e.rec(e.p("xx", arg(e, "xx")), e.p("loc", arg(e, "loc")), e.p("value", cveValue(e, argument))));
    }

    private static SourceExpr part(TestMbShorthand e, SourceExpr key) {
        return e.mb.erValue(e.callM(e.v("fs"), "get", key));
    }

    private static SourceExpr keyInt(TestMbShorthand e, int index) {
        return e.call(e.mb.builtin("eval", "constkey_int"), e.mb.num(index));
    }

    private static SourceExpr constEvalStaged(TestMbShorthand e, SourceExpr staged) {
        return e.call(
                e.mb.evalConstEval(),
                e.rec(e.p("xx", arg(e, "xx")), e.p("loc", arg(e, "loc")), e.p("staged", e.stage(staged))));
    }

    private static SourceExpr constFuncImpl(TestMbShorthand e, String name, SourceExpr body) {
        return e.callM(
                e.v(name),
                "impl",
                e.rec(
                        e.p("impl_body", e.stage(body)),
                        e.p("exception_type", e.mb.optNoneType()),
                        e.p("description", e.optNone(e.mb.typesString()))));
    }

    private static SourceExpr body(TestMbShorthand e, SourceExpr... statements) {
        var exprs = new TList<SourceExpr>();
        for (int i = 0; i < statements.length - 1; i++) exprs.add(statements[i]);
        exprs.add(e.mb.return_("m", statements[statements.length - 1]));
        return e.mb.labeled("m", e.mb.seq(exprs));
    }

    private static TList<String> run(TestMbShorthand e, SourceExpr... main) {
        var le = new TestMbShorthand();
        var lmb = le.mb;
        var add = body(
                le,
                le.let("fs", argumentFields(le)),
                le.let("c", part(le, keyInt(le, 0))),
                le.let("r", part(le, keyInt(le, 1))),
                constEvalStaged(le, le.push(lmb.graft(le.v("c")), lmb.graft(le.v("r")))));
        var first = body(
                le,
                le.let("fs", argumentFields(le)),
                le.let("c", part(le, lmb.as(le.s("c"), lmb.typesConstkey()))),
                constEvalStaged(le, le.push(lmb.graft(le.v("c")), le.s("z"))));
        var whole = constEvalStaged(le, lmb.graft(arg(le, "argument")));
        var lib = new SourceModule.V1(TList.of(le.ret(le.lower(le.seq(
                le.let("d", le.define()),
                le.let("add", le.callM(le.v("d"), "const_func", le.s("add"))),
                constFuncImpl(le, "add", add),
                le.let("first", le.callM(le.v("d"), "const_func", le.s("first"))),
                constFuncImpl(le, "first", first),
                le.let("whole", le.callM(le.v("d"), "const_func", le.s("whole"))),
                constFuncImpl(le, "whole", whole),
                le.finish(le.v("d")),
                le.ret(le.rec(
                        le.p("add", le.fld(le.v("add"), "func")),
                        le.p("first", le.fld(le.v("first"), "func")),
                        le.p("whole", le.fld(le.v("whole"), "func")))))))));
        var modules = new TMap<String, SourceModule>();
        modules.put("lib", lib);
        var mainExprs = new TList<SourceExpr>();
        mainExprs.add(e.let("lib", e.mb.importExpr(e.s("lib"))));
        for (var expr : main) mainExprs.add(expr);
        modules.put("main", new SourceModule.V1(mainExprs));
        return messages(compileOk(modules));
    }

    private static SourceExpr lng(TestMb mb, double value) {
        return mb.as(mb.num(value), mb.typesLong());
    }

    private static SourceExpr logStr(TestMbShorthand e, SourceExpr value) {
        return e.call(e.mb.log(), e.toStr(value));
    }

    private static SourceExpr collectorRecord(TestMbShorthand e) {
        return e.let("s", e.rec(e.p("c", e.strList(e.s("a"))), e.p("name", e.dstr("n"))));
    }

    private static SourceExpr collector(TestMbShorthand e) {
        return e.fld(e.v("s"), "c");
    }

    private static SourceExpr result(TestMbShorthand e) {
        return e.cat(e.s("x"), e.fld(e.v("s"), "name"));
    }

    private static SourceExpr logCollector(TestMbShorthand e) {
        return e.call(e.mb.log(), e.join(collector(e), ","));
    }

    @Test
    public void test00000TuplePartsGraftedByCall() {
        var e = new TestMbShorthand();
        var messages = run(
                e,
                collectorRecord(e),
                e.call(e.fld(e.v("lib"), "add"), e.tup(collector(e), result(e))),
                logCollector(e));
        assertIterableEquals(TList.of("a,xn"), messages);
    }

    @Test
    public void test00010TuplePartsGraftedByMethodCall() {
        var e = new TestMbShorthand();
        var messages =
                run(e, collectorRecord(e), e.callM(e.v("lib"), "add", e.tup(collector(e), result(e))), logCollector(e));
        assertIterableEquals(TList.of("a,xn"), messages);
    }

    @Test
    public void test00020TuplePartsGraftedByPipe() {
        var e = new TestMbShorthand();
        var messages =
                run(e, collectorRecord(e), e.pipe(collector(e), e.fld(e.v("lib"), "add"), result(e)), logCollector(e));
        assertIterableEquals(TList.of("a,xn"), messages);
    }

    @Test
    public void test00030RecordPartGraftedWithLaterLabeledExit() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var earlyReturn = mb.labeled("out", e.ifElse(dynTrue(mb), mb.return_("out", lng(mb, 1)), lng(mb, 2)));
        var messages = run(
                e,
                collectorRecord(e),
                e.call(e.fld(e.v("lib"), "first"), e.rec(e.p("c", collector(e)), e.p("lvl", earlyReturn))),
                logCollector(e));
        assertIterableEquals(TList.of("a,z"), messages);
    }

    @Test
    public void test00040WholeArgumentGraftedRunsArgumentOnce() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var effect = mb.labeled("eff", e.seq(e.call(mb.log(), e.s("eff")), mb.return_("eff", lng(mb, 5))));
        var messages = run(
                e,
                e.let("t", e.call(e.fld(e.v("lib"), "whole"), e.tup(effect, lng(mb, 6)))),
                logStr(e, mb.field(e.v("t"), mb.num(0))),
                logStr(e, mb.field(e.v("t"), mb.num(1))));
        assertIterableEquals(TList.of("eff", "5", "6"), messages);
    }

    private static SourceExpr logDyn(TestMbShorthand e, String message) {
        return e.call(e.mb.log(), e.dstr(message));
    }

    private static SourceExpr fxFunc(TestMbShorthand e, String name) {
        return e.fld(e.v("fx"), name);
    }

    private static SourceExpr fxCall0(TestMbShorthand e, String name) {
        return e.call(fxFunc(e, name), e.tup());
    }

    private static SourceExpr getfn(TestMbShorthand e, SourceExpr function) {
        return e.mb.labeled("fn", e.seq(logDyn(e, "getfn"), e.mb.return_("fn", function)));
    }

    private static TList<String> runFx(TestMbShorthand e, SourceExpr... main) {
        var le = new TestMbShorthand();
        var lmb = le.mb;
        var thingType = le.fld(le.v("thing"), "type");
        var fx = new SourceModule.V1(TList.of(le.ret(le.lower(le.seq(
                le.let("d", le.define()),
                le.let("thing", le.defObject(le.v("d"), "thing")),
                le.objectImpl(le.v("thing"), lmb.typesString()),
                le.methodImpl(
                        le.v("thing"),
                        "use",
                        lmb.typesLong(),
                        lmb.optNoneType(),
                        le.mb.optNoneType(),
                        le.stage(logDyn(le, "use"))),
                le.let("make", le.defFunc(le.v("d"), "make")),
                le.funcImpl(
                        le.v("make"),
                        le.tup(),
                        le.retSome(thingType),
                        lmb.optNoneType(),
                        le.stage(le.seq(
                                logDyn(le, "make"),
                                le.ret(le.call(le.lower(le.fld(le.v("thing"), "new")), le.dstr("v")))))),
                le.let("f", le.defFunc(le.v("d"), "f")),
                le.funcImpl(
                        le.v("f"),
                        le.tup(),
                        le.retSome(lmb.typesLong()),
                        lmb.optNoneType(),
                        le.stage(le.seq(logDyn(le, "f"), le.ret(lng(lmb, 1))))),
                le.let("g", le.defFunc(le.v("d"), "g")),
                le.funcImpl(
                        le.v("g"),
                        le.call(lmb.builtin("types", "tuple"), le.listNew(lmb.evalType(), thingType, lmb.typesLong())),
                        lmb.optNoneType(),
                        lmb.optNoneType(),
                        le.stage(logDyn(le, "g"))),
                le.let("h", le.defFunc(le.v("d"), "h")),
                le.funcImpl(
                        le.v("h"), lmb.typesLong(), lmb.optNoneType(), lmb.optNoneType(), le.stage(logDyn(le, "h"))),
                le.finish(le.v("d")),
                le.ret(le.rec(
                        le.p("make", le.fld(le.v("make"), "func")),
                        le.p("f", le.fld(le.v("f"), "func")),
                        le.p("g", le.fld(le.v("g"), "func")),
                        le.p("h", le.fld(le.v("h"), "func")))))))));
        var modules = new TMap<String, SourceModule>();
        modules.put("fx", fx);
        var mainExprs = new TList<SourceExpr>();
        mainExprs.add(e.let("fx", e.mb.importExpr(e.s("fx"))));
        for (var expr : main) mainExprs.add(expr);
        modules.put("main", new SourceModule.V1(mainExprs));
        return messages(compileOk(modules));
    }

    @Test
    public void test00050MethodCallOperandsRunInSourceOrder() {
        var e = new TestMbShorthand();
        var messages = runFx(e, e.callM(fxCall0(e, "make"), "use", fxCall0(e, "f")));
        assertIterableEquals(TList.of("make", "f", "use"), messages);
    }

    @Test
    public void test00060CallFunctionOperandCodeRunsBeforeArgument() {
        var e = new TestMbShorthand();
        var messages = runFx(e, e.call(getfn(e, fxFunc(e, "h")), fxCall0(e, "f")));
        assertIterableEquals(TList.of("getfn", "f", "h"), messages);
    }

    @Test
    public void test00070PipeOperandsRunSelfFunctionArgument() {
        var e = new TestMbShorthand();
        var messages = runFx(e, e.pipe(fxCall0(e, "make"), getfn(e, fxFunc(e, "g")), fxCall0(e, "f")));
        assertIterableEquals(TList.of("make", "getfn", "f", "g"), messages);
    }

    @Test
    public void test00080GraftOfNonCodeValueIsAnError() {
        var le = new TestMbShorthand();
        var lmb = le.mb;
        var bad = body(le, constEvalStaged(le, lmb.graft(lmb.as(lmb.num(3), lmb.typesInt()))));
        var lib = new SourceModule.V1(TList.of(le.ret(le.lower(le.seq(
                le.let("d", le.define()),
                le.let("bad", le.callM(le.v("d"), "const_func", le.s("bad"))),
                constFuncImpl(le, "bad", bad),
                le.finish(le.v("d")),
                le.ret(le.rec(le.p("bad", le.fld(le.v("bad"), "func")))))))));
        var e = new TestMbShorthand();
        var modules = new TMap<String, SourceModule>();
        modules.put("lib", lib);
        modules.put(
                "main",
                new SourceModule.V1(TList.of(
                        e.let("lib", e.mb.importExpr(e.s("lib"))), e.call(e.fld(e.v("lib"), "bad"), e.tup()))));
        switch (Helpers.compile(Helpers.newGx(modules), new SourceSpecAbsolute.Virtual("main"))) {
            case Result.Ok<Compile.CompileResult, ?> result -> throw new AssertionError("expected a compile error");
            case Result.Err<Compile.CompileResult, ?> result -> {}
        }
    }
}
