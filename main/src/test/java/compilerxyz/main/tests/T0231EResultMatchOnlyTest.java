package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertIterableEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import compilerxyz.main.eval.ExprErr;
import compilerxyz.main.langhelp.Compile;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import compilerxyz.prelude.util.TSet;
import org.junit.jupiter.api.Test;

public final class T0231EResultMatchOnlyTest {

    private static Result<Compile.CompileResult, TList<ExprErr>> compile(TList<SourceExpr> exprs) {
        var modules = new TMap<String, SourceModule>();
        modules.put("main", new SourceModule.V1(exprs));
        return Helpers.compile(Helpers.newGx(modules), new SourceSpecAbsolute.Virtual("main"));
    }

    private static void assertReported(TList<SourceExpr> exprs, SourceExpr failing) {
        var reported = new TSet<Long>();
        switch (compile(exprs)) {
            case Result.Ok<Compile.CompileResult, TList<ExprErr>> result ->
                throw new AssertionError("compile must fail");
            case Result.Err<Compile.CompileResult, TList<ExprErr>> result -> {
                for (var e : result.error()) {
                    if (e.loc().expr().optIsSome()) reported.add(e.loc().expr().optUnwrap());
                }
            }
        }
        assertTrue(
                reported.contains(failing.id().value()),
                () -> "expression " + failing.id().value() + " must be reported among " + reported);
    }

    private static SourceExpr ok(TestMbShorthand e) {
        return e.eresultOk(e.mb.typesString(), e.dstr("v"));
    }

    private static SourceExpr readEvery(TestMbShorthand e, SourceExpr result) {
        return e.matchOf(
                result,
                "_",
                e.p("ok", e.call(e.mb.log(), e.s("ok"))),
                e.p("errs", e.call(e.mb.log(), e.s("errs"))),
                e.p("mixed", e.call(e.mb.log(), e.s("mixed"))));
    }

    @Test
    public void test00000MatchNamingEveryVariantReadsTheState() {
        var e = new TestMbShorthand();
        var errs = e.eresultErr(e.mb.typesString(), e.call(e.evalBuiltin("expr_loc"), e.stage(e.tup())), e.dstr("bad"));
        var logs = new TList<String>();
        switch (compile(TList.of(readEvery(e, ok(e)), readEvery(e, errs)))) {
            case Result.Ok<Compile.CompileResult, TList<ExprErr>> result -> {
                for (var log : result.value().logs()) logs.add(log.message());
            }
            case Result.Err<Compile.CompileResult, TList<ExprErr>> result ->
                throw new AssertionError("compile failed: " + result.error());
        }
        assertIterableEquals(TList.of("ok", "errs"), logs);
    }

    @Test
    public void test00010MatchMissingMixedFails() {
        var e = new TestMbShorthand();
        var match = e.matchOf(ok(e), "_", e.p("ok", e.seq()), e.p("errs", e.seq()));
        assertReported(TList.of(match), match);
    }

    @Test
    public void test00020MatchWithFallbackFails() {
        var e = new TestMbShorthand();
        var match = e.mb.matchOf(
                ok(e), e.mb.str("_"), TList.of(new TestMb.Branch(e.mb.str("ok"), e.seq())), Opt.some(e.seq()));
        assertReported(TList.of(match), match);
    }

    @Test
    public void test00030DiscardedEResultFails() {
        var e = new TestMbShorthand();
        var discarded = ok(e);
        assertReported(TList.of(e.seq(discarded, e.seq())), discarded);
    }

    @Test
    public void test00040EResultHasNoFields() {
        var e = new TestMbShorthand();
        var read = e.fld(ok(e), "value");
        assertReported(TList.of(e.call(e.mb.log(), read)), read);
    }
}
