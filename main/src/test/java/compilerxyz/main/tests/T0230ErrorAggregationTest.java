package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertTrue;

import compilerxyz.main.eval.ExprErr;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import compilerxyz.prelude.util.TSet;
import org.junit.jupiter.api.Test;

public final class T0230ErrorAggregationTest {

    private static TSet<Long> errorExprs(TList<SourceExpr> exprs) {
        var modules = new TMap<String, SourceModule>();
        modules.put("main", new SourceModule.V1(exprs));
        var res = Helpers.compile(Helpers.newGx(modules), new SourceSpecAbsolute.Virtual("main"));
        var out = new TSet<Long>();
        switch (res) {
            case Result.Ok<?, TList<ExprErr>> result -> throw new AssertionError("compile must fail");
            case Result.Err<?, TList<ExprErr>> result -> {
                for (var e : result.error()) {
                    if (e.loc().expr().optIsSome()) out.add(e.loc().expr().optUnwrap());
                }
            }
        }
        return out;
    }

    private static void assertReported(TSet<Long> reported, SourceExpr... failing) {
        for (var f : failing) {
            assertTrue(
                    reported.contains(f.id().value()),
                    () -> "expression " + f.id().value() + " must be reported among " + reported);
        }
    }

    @Test
    public void test00000SeqReportsEveryFailedStatement() {
        var e = new TestMbShorthand();
        var a = e.v("missing_a");
        var b = e.v("missing_b");
        assertReported(errorExprs(TList.of(e.seq(a, b, e.seq()))), a, b);
    }

    @Test
    public void test00010IfReportsEveryFailedBranch() {
        var e = new TestMbShorthand();
        var a = e.v("missing_a");
        var b = e.v("missing_b");
        assertReported(
                errorExprs(TList.of(
                        e.ifElse(e.mb.operatorEq(e.dstr("a"), e.dstr("b")), e.seq(a, e.seq()), e.seq(b, e.seq())))),
                a,
                b);
    }

    @Test
    public void test00020MatchReportsEveryFailedCase() {
        var e = new TestMbShorthand();
        var a = e.v("missing_a");
        var b = e.v("missing_b");
        var c = e.v("missing_c");
        var value = e.eresultOk(e.mb.typesIntBox(), e.mb.as(e.mb.as(e.n(1), e.mb.typesInt()), e.mb.typesIntBox()));
        assertReported(
                errorExprs(TList.of(e.matchOf(
                        value,
                        "x",
                        new TestMbShorthand.P("ok", e.seq(a, e.seq())),
                        new TestMbShorthand.P("errs", e.seq(b, e.seq())),
                        new TestMbShorthand.P("mixed", e.seq(c, e.seq()))))),
                a,
                b,
                c);
    }

    @Test
    public void test00030StageReportsEveryFailedLower() {
        var e = new TestMbShorthand();
        var a = e.v("missing_a");
        var b = e.v("missing_b");
        assertReported(errorExprs(TList.of(e.let("s", e.stage(e.tup(e.lower(a), e.lower(b)))))), a, b);
    }

    @Test
    public void test00040DefinitionSetReportsEveryFailedBody() {
        var e = new TestMbShorthand();
        var a = e.v("missing_a");
        var b = e.v("missing_b");
        assertReported(
                errorExprs(TList.of(e.let(
                        "k",
                        e.lower(e.seq(
                                e.let("d", e.define()),
                                e.let("f", e.defFunc(e.v("d"), "f")),
                                e.funcImpl(
                                        e.v("f"),
                                        e.tup(),
                                        e.retSome(e.mb.typesString()),
                                        e.mb.optNoneType(),
                                        e.stage(a)),
                                e.let("g", e.defFunc(e.v("d"), "g")),
                                e.funcImpl(
                                        e.v("g"),
                                        e.tup(),
                                        e.retSome(e.mb.typesString()),
                                        e.mb.optNoneType(),
                                        e.stage(b)),
                                e.finish(e.v("d")),
                                e.ret(e.tup())))))),
                a,
                b);
    }
}
