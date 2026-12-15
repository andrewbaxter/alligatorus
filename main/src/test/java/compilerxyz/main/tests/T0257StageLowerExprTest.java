package compilerxyz.main.tests;

import static compilerxyz.main.tests.T0130DropThrowTest.compileOk;
import static compilerxyz.main.tests.T0130DropThrowTest.messages;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;

import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import org.junit.jupiter.api.Test;

public final class T0257StageLowerExprTest {
    private static SourceExpr intArg(TestMbShorthand e) {
        return e.mb.as(e.n(0.), e.mb.typesInt());
    }

    static TMap<String, SourceModule> modules(TestMbShorthand e, TList<SourceExpr> extra, SourceExpr result) {
        var mb = e.mb;
        var body = new TList<SourceExpr>();
        body.add(e.let(
                "xs", e.listNew(mb.typesExpr(), mb.as(e.stage(e.call(mb.log(), e.dstr("hit"))), mb.typesExpr()))));
        body.add(e.let(
                "x",
                e.call(
                        e.evalBuiltin("expr_seq"),
                        e.rec(
                                e.p("loc", e.call(e.evalBuiltin("expr_loc"), e.stage(e.tup()))),
                                e.p("exprs", e.v("xs")),
                                e.p("return_stop", e.b(true))))));
        body.addAll(extra);
        body.add(e.ret(result));
        var defineF = e.lower(e.seq(
                e.let("d", e.define()),
                e.let("fb", e.defFunc(e.v("d"), "f")),
                e.funcImpl(
                        e.v("fb"), mb.typesInt(), e.retSome(mb.typesExpr()), mb.optNoneType(), e.stage(e.mb.seq(body))),
                e.finish(e.v("d")),
                e.ret(e.fld(e.v("fb"), "func"))));
        var defineG = e.lower(e.seq(
                e.let("f", defineF),
                e.let("built", e.call(e.v("f"), intArg(e))),
                e.let("d2", e.define()),
                e.let("gb", e.defFunc(e.v("d2"), "g")),
                e.funcImpl(e.v("gb"), mb.typesInt(), mb.optNoneType(), mb.optNoneType(), e.v("built")),
                e.finish(e.v("d2")),
                e.ret(e.fld(e.v("gb"), "func"))));
        var main = TList.of(e.let("g", defineG), e.call(e.v("g"), intArg(e)));
        var modules = new TMap<String, SourceModule>();
        modules.put("main", new SourceModule.V1(main));
        return modules;
    }

    @Test
    public void test00000RuntimeExprLoweredInsideStageIsAValueNotSpliced() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var messages = messages(compileOk(modules(
                e, TList.of(e.let("_", mb.as(e.stage(e.lower(e.v("x"))), mb.typesExpr()))), e.v("x"))));
        assertIterableEquals(TList.of("hit"), messages);
    }

    @Test
    public void test00100RuntimeExprAsStagedBodyDirectly() {
        var e = new TestMbShorthand();
        var messages = messages(compileOk(modules(e, TList.of(), e.v("x"))));
        assertIterableEquals(TList.of("hit"), messages);
    }
}
