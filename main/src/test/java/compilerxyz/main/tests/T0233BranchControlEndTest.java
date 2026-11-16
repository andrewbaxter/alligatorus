package compilerxyz.main.tests;

import static compilerxyz.main.tests.T0130DropThrowTest.canaryInstance;
import static compilerxyz.main.tests.T0130DropThrowTest.compileOk;
import static compilerxyz.main.tests.T0130DropThrowTest.dynTrue;
import static compilerxyz.main.tests.T0130DropThrowTest.makeCanaryInstance;
import static compilerxyz.main.tests.T0130DropThrowTest.messages;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;

import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import org.junit.jupiter.api.Test;

public final class T0233BranchControlEndTest {
    private static TList<String> run(TList<SourceExpr> body) {
        var modules = new TMap<String, SourceModule>();
        modules.put("main", new SourceModule.V1(body));
        return messages(compileOk(modules));
    }

    private static SourceExpr canaryDef(TestMb mb) {
        return mb.bind("ca", mb.lower(makeCanaryInstance(mb, "CanaryCa", "dropped_a")));
    }

    private static SourceExpr log(TestMb mb, String text) {
        return mb.call(mb.log(), mb.str(text));
    }

    private static SourceExpr returnM(TestMb mb) {
        return mb.return_(Opt.some("m"), Opt.none());
    }

    private static SourceExpr guarded(TestMb mb, SourceExpr inner, String afterText) {
        return mb.labeled("m", mb.seqOf(mb.bind("c", canaryInstance(mb, "ca", "a")), inner, log(mb, afterText)));
    }

    private static SourceExpr matchReturningOnSome(TestMbShorthand e, SourceExpr option) {
        var mb = e.mb;
        return e.matchOf(
                option,
                "p",
                e.p("some", mb.seqOf(mb.call(mb.log(), e.v("p")), returnM(mb))),
                e.p("none", log(mb, "none")));
    }

    @Test
    public void test00000MatchEndedCaseReturnsAndOtherFallsThrough() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var strT = mb.typesString();
        var logs = run(TList.of(
                canaryDef(mb),
                guarded(mb, matchReturningOnSome(e, e.optSome(strT, e.dstr("v"))), "after_match"),
                log(mb, "between"),
                guarded(mb, matchReturningOnSome(e, e.optNone(strT)), "after_match"),
                log(mb, "after")));
        assertIterableEquals(TList.of("v", "dropped_a", "between", "none", "after_match", "dropped_a", "after"), logs);
    }

    @Test
    public void test00100IfBranchReturns() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var logs = run(TList.of(
                canaryDef(mb),
                guarded(mb, e.ifElse(dynTrue(mb), mb.seqOf(log(mb, "then"), returnM(mb)), log(mb, "else")), "after_if"),
                log(mb, "between"),
                guarded(
                        mb,
                        e.ifElse(
                                mb.operatorNe(mb.as(mb.num(1.0), mb.typesLong()), mb.as(mb.num(1.0), mb.typesLong())),
                                mb.seqOf(log(mb, "then"), returnM(mb)),
                                log(mb, "else")),
                        "after_if"),
                log(mb, "after")));
        assertIterableEquals(TList.of("then", "dropped_a", "between", "else", "after_if", "dropped_a", "after"), logs);
    }

    @Test
    public void test00200TryOnlyCatchFallsThrough() {
        var mb = new TestMb();
        var tried = mb.tryCatchFinally(
                mb.seqOf(log(mb, "body"), mb.throw_(mb.str("boom"))),
                Opt.some(new TestMb.Catch("err", mb.typesString(), mb.call(mb.log(), mb.scopeUse("err")))),
                Opt.none());
        var logs = run(TList.of(canaryDef(mb), guarded(mb, tried, "after_try"), log(mb, "after")));
        assertIterableEquals(TList.of("body", "boom", "after_try", "dropped_a", "after"), logs);
    }

    @Test
    public void test00300MatchCaseCompositeValuesExit() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var strT = mb.typesString();
        var logs = run(TList.of(
                mb.bind(
                        "t",
                        e.matchOf(
                                e.optSome(strT, e.dstr("v")),
                                "p",
                                e.p("some", e.tup(e.v("p"), e.dstr("s"))),
                                e.p("none", e.tup(e.dstr("n"), e.dstr("x"))))),
                mb.call(mb.log(), mb.field(mb.scopeUse("t"), mb.num(0))),
                mb.call(mb.log(), mb.field(mb.scopeUse("t"), mb.num(1)))));
        assertIterableEquals(TList.of("v", "s"), logs);
    }
}
