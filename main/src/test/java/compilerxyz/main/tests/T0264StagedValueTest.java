package compilerxyz.main.tests;

import static compilerxyz.main.tests.T0130DropThrowTest.compileOk;
import static compilerxyz.main.tests.T0130DropThrowTest.messages;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;

import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import org.junit.jupiter.api.Test;

public final class T0264StagedValueTest {
    private static SourceExpr constFuncImpl(TestMbShorthand e, String name, SourceExpr body) {
        return e.callM(
                e.v(name),
                "impl",
                e.rec(
                        e.p("impl_body", e.stage(body)),
                        e.p("exception_type", e.mb.optNoneType()),
                        e.p("description", e.optNone(e.mb.typesString()))));
    }

    private static SourceExpr constEvalStaged(TestMbShorthand e, SourceExpr staged) {
        return e.call(
                e.mb.evalConstEval(),
                e.rec(
                        e.p("xx", e.fld(e.v("arg"), "xx")),
                        e.p("loc", e.fld(e.v("arg"), "loc")),
                        e.p("staged", e.stage(staged))));
    }

    private static TList<String> run(SourceModule lib, SourceExpr... main) {
        var modules = new TMap<String, SourceModule>();
        modules.put("lib", lib);
        modules.put("main", new SourceModule.V1(TList.of(main)));
        return messages(compileOk(modules));
    }

    @Test
    public void test00000ConstFuncGraftsConstFuncOfEarlierSet() {
        var le = new TestMbShorthand();
        var outerBody = le.mb.labeled(
                "m",
                le.seq(
                        le.let("inner", le.lower(le.fld(le.v("inner_definition"), "func"))),
                        le.mb.return_(
                                "m",
                                constEvalStaged(
                                        le,
                                        le.call(
                                                le.mb.graft(le.v("inner")),
                                                le.mb.graft(le.fld(le.v("arg"), "argument")))))));
        var lib = new SourceModule.V1(TList.of(le.ret(le.lower(le.seq(
                le.let("first", le.define()),
                le.let("inner_definition", le.callM(le.v("first"), "const_func", le.s("inner"))),
                constFuncImpl(
                        le, "inner_definition", le.eresultOk(le.mb.typesCodeValue(), le.fld(le.v("arg"), "argument"))),
                le.finish(le.v("first")),
                le.let("second", le.define()),
                le.let("outer_definition", le.callM(le.v("second"), "const_func", le.s("outer"))),
                constFuncImpl(le, "outer_definition", outerBody),
                le.finish(le.v("second")),
                le.ret(le.rec(le.p("outer", le.fld(le.v("outer_definition"), "func")))))))));
        var e = new TestMbShorthand();
        var messages = run(
                lib,
                e.let("lib", e.mb.importExpr(e.s("lib"))),
                e.call(e.mb.log(), e.call(e.fld(e.v("lib"), "outer"), e.s("grafted"))));
        assertIterableEquals(TList.of("grafted"), messages);
    }

    @Test
    public void test00100DynamicStageInConstFuncRecordArgumentReachesExprParameter() {
        var le = new TestMbShorthand();
        var takeBody = le.mb.labeled(
                "m",
                le.seq(
                        le.let("take", le.lower(le.fld(le.v("take_definition"), "func"))),
                        le.mb.return_(
                                "m",
                                constEvalStaged(
                                        le,
                                        le.mb.labeled(
                                                "module",
                                                le.seq(
                                                        le.let(
                                                                "argument",
                                                                le.mb.graft(le.fld(le.v("arg"), "argument"))),
                                                        le.mb.return_(
                                                                "module",
                                                                le.call(
                                                                        le.lower(le.v("take")),
                                                                        le.rec(le.p(
                                                                                "body",
                                                                                le.fld(
                                                                                        le.v("argument"),
                                                                                        "body")))))))))));
        var lib = new SourceModule.V1(TList.of(le.ret(le.lower(le.seq(
                le.let("functions", le.define()),
                le.let("take_definition", le.defFunc(le.v("functions"), "take")),
                le.funcImpl(
                        le.v("take_definition"),
                        le.rec(le.p("body", le.mb.typesExpr())),
                        le.retSome(le.mb.typesString()),
                        le.mb.optNoneType(),
                        le.stage(le.s("taken"))),
                le.finish(le.v("functions")),
                le.let("consts", le.define()),
                le.let("take_body_definition", le.callM(le.v("consts"), "const_func", le.s("take_body"))),
                constFuncImpl(le, "take_body_definition", takeBody),
                le.finish(le.v("consts")),
                le.ret(le.rec(le.p("take_body", le.fld(le.v("take_body_definition"), "func")))))))));
        var e = new TestMbShorthand();
        var messages = run(
                lib,
                e.let("lib", e.mb.importExpr(e.s("lib"))),
                e.let("v", e.dstr("x")),
                e.let("argument", e.rec(e.p("label", e.v("v")), e.p("body", e.stage(e.lowerV("v"))))),
                e.call(e.mb.log(), e.call(e.fld(e.v("lib"), "take_body"), e.v("argument"))));
        assertIterableEquals(TList.of("taken"), messages);
    }

    @Test
    public void test00200LoweredDynamicStageEmbedsAsExprValue() {
        var e = new TestMbShorthand();
        var statements = new TList<SourceExpr>();
        statements.add(e.let("v", e.dstr("x")));
        statements.add(e.let("s", e.stage(e.lowerV("v"))));
        statements.add(e.let("functions", e.define()));
        statements.add(e.let("take", e.defFunc(e.v("functions"), "take")));
        statements.add(e.funcImpl(
                e.v("take"),
                e.rec(e.p("body", e.mb.typesExpr())),
                e.retSome(e.mb.typesString()),
                e.mb.optNoneType(),
                e.stage(e.s("taken"))));
        statements.add(e.finish(e.v("functions")));
        statements.add(e.let("callers", e.define()));
        statements.add(e.let("f", e.defFunc(e.v("callers"), "f")));
        statements.add(e.funcImpl(
                e.v("f"),
                e.mb.typesString(),
                e.retSome(e.mb.typesString()),
                e.mb.optNoneType(),
                e.stage(e.call(e.lower(e.fld(e.v("take"), "func")), e.rec(e.p("body", e.lowerV("s")))))));
        statements.add(e.finish(e.v("callers")));
        statements.add(e.ret(e.fld(e.v("f"), "func")));
        var modules = new TMap<String, SourceModule>();
        modules.put(
                "main",
                new SourceModule.V1(TList.of(
                        e.let("f", e.lower(e.mb.seq(statements))),
                        e.call(e.mb.log(), e.call(e.v("f"), e.dstr("arg"))))));
        assertIterableEquals(TList.of("taken"), messages(compileOk(modules)));
    }
}
