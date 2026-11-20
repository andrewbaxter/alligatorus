package compilerxyz.main.tests;

import static compilerxyz.main.tests.T0165MutableDropForkTest.bindEvenOddType;
import static compilerxyz.main.tests.T0165MutableDropForkTest.compileAndRun;
import static compilerxyz.main.tests.T0165MutableDropForkTest.maybeThrow;
import static compilerxyz.main.tests.T0165MutableDropForkTest.moduleSeq;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import org.junit.jupiter.api.Test;

public final class T0236FinallyExceptionScopeTest {
    private static SourceExpr canary(TestMb mb, double value) {
        return mb.as(mb.num(value), mb.scopeUse("even_type"));
    }

    private static SourceExpr setA(TestMb mb, double value) {
        return mb.set(mb.scopeUse("a"), mb.num(value));
    }

    private static SourceExpr observeA(TestMb mb) {
        return mb.seqOf(mb.bind("c", mb.scopeUse("a")), mb.tupleOf());
    }

    private static SourceExpr log(TestMb mb, String text) {
        return mb.call(mb.log(), mb.str(text));
    }

    private static TestMb.Catch catchLog(TestMb mb, SourceExpr... after) {
        var body = new TList<SourceExpr>();
        body.add(mb.call(mb.log(), mb.scopeUse("e")));
        for (var e : after) body.add(e);
        body.add(mb.tupleOf());
        return new TestMb.Catch("e", mb.typesString(), mb.seq(body));
    }

    private static TList<String> run(TestMb mb, SourceExpr... main) {
        return compileAndRun(moduleSeq(bindEvenOddType(mb, "MutCanary"), main));
    }

    @Test
    public void test00000ObserveSanity() {
        var mb = new TestMb();
        assertIterableEquals(
                TList.of("drop_odd", "after", "drop_odd"),
                run(mb, mb.bind("a", canary(mb, 2)), setA(mb, 3), observeA(mb), log(mb, "after")));
    }

    @Test
    public void test00100CatchSeesFinallyMutationOnExceptionPath() {
        var mb = new TestMb();
        var messages = run(
                mb,
                mb.bind("a", canary(mb, 2)),
                mb.tryCatchFinally(
                        mb.seqOf(mb.tryCatchFinally(
                                maybeThrow(mb, true, "boom"),
                                Opt.none(),
                                Opt.some(mb.seqOf(setA(mb, 3), mb.tupleOf())))),
                        Opt.some(catchLog(mb, observeA(mb))),
                        Opt.none()),
                log(mb, "after"));
        assertIterableEquals(TList.of("boom", "drop_odd", "after", "drop_odd"), messages);
    }

    @Test
    public void test00200FinallyStartsFromThrowSiteScope() {
        var mb = new TestMb();
        var messages = run(
                mb,
                mb.bind("a", canary(mb, 2)),
                mb.tryCatchFinally(
                        mb.tryCatchFinally(
                                mb.seqOf(maybeThrow(mb, true, "boom"), setA(mb, 3)),
                                Opt.none(),
                                Opt.some(observeA(mb))),
                        Opt.some(catchLog(mb, setA(mb, 3))),
                        Opt.none()),
                log(mb, "after"));
        assertIterableEquals(TList.of("drop_even", "boom", "after", "drop_odd"), messages);
    }

    @Test
    public void test00300NestedFinallySeesInnerFinallyMutation() {
        var mb = new TestMb();
        var messages = run(
                mb,
                mb.bind("a", canary(mb, 2)),
                mb.tryCatchFinally(
                        mb.tryCatchFinally(
                                mb.seqOf(
                                        mb.tryCatchFinally(
                                                maybeThrow(mb, true, "boom"),
                                                Opt.none(),
                                                Opt.some(mb.seqOf(setA(mb, 3), mb.tupleOf()))),
                                        setA(mb, 4)),
                                Opt.none(),
                                Opt.some(observeA(mb))),
                        Opt.some(catchLog(mb, setA(mb, 4))),
                        Opt.none()),
                log(mb, "after"));
        assertIterableEquals(TList.of("drop_odd", "boom", "after", "drop_even"), messages);
    }

    @Test
    public void test00400NestedFinallyStartsFromThrowSiteScope() {
        var mb = new TestMb();
        var messages = run(
                mb,
                mb.bind("a", canary(mb, 2)),
                mb.tryCatchFinally(
                        mb.tryCatchFinally(
                                mb.tryCatchFinally(
                                        mb.seqOf(maybeThrow(mb, true, "boom"), setA(mb, 3)),
                                        Opt.none(),
                                        Opt.some(mb.seqOf(log(mb, "inner"), mb.tupleOf()))),
                                Opt.none(),
                                Opt.some(observeA(mb))),
                        Opt.some(catchLog(mb, setA(mb, 3))),
                        Opt.none()),
                log(mb, "after"));
        assertIterableEquals(TList.of("inner", "drop_even", "boom", "after", "drop_odd"), messages);
    }

    @Test
    public void test00500ReturnThroughFinallyKeepsFinallyMutation() {
        var mb = new TestMb();
        var messages = run(
                mb,
                mb.bind("a", canary(mb, 2)),
                mb.labeled(
                        "out",
                        mb.tryCatchFinally(
                                mb.returnLabel("out"), Opt.none(), Opt.some(mb.seqOf(setA(mb, 3), mb.tupleOf())))),
                log(mb, "after"));
        assertIterableEquals(TList.of("after", "drop_odd"), messages);
    }

    @Test
    public void test00510ReturnValueThroughFinallyKeepsFinallyMutation() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var messages = run(
                mb,
                mb.bind("a", canary(mb, 2)),
                mb.bind(
                        "r",
                        mb.labeled(
                                "out",
                                mb.tryCatchFinally(
                                        mb.return_("out", mb.as(mb.num(5), mb.typesLong())),
                                        Opt.none(),
                                        Opt.some(mb.seqOf(setA(mb, 3), mb.tupleOf()))))),
                mb.call(mb.log(), e.toStr(e.v("r"))));
        assertIterableEquals(TList.of("5", "drop_odd"), messages);
    }

    @Test
    public void test00600BreakOutOfLoopThroughFinallyKeepsFinallyMutation() {
        var mb = new TestMb();
        var messages = run(
                mb,
                mb.bind("a", canary(mb, 2)),
                mb.labeled(
                        "brk",
                        mb.loop(mb.tryCatchFinally(
                                mb.returnLabel("brk"), Opt.none(), Opt.some(mb.seqOf(setA(mb, 3), mb.tupleOf()))))),
                log(mb, "after"));
        assertIterableEquals(TList.of("after", "drop_odd"), messages);
    }

    @Test
    public void test00610BreakOutOfLoopAfterMutation() {
        var mb = new TestMb();
        var messages = run(
                mb,
                mb.bind("a", canary(mb, 2)),
                mb.labeled("brk", mb.loop(mb.seqOf(setA(mb, 3), mb.returnLabel("brk")))),
                log(mb, "after"));
        assertIterableEquals(TList.of("after", "drop_odd"), messages);
    }

    @Test
    public void test00700ReturnThroughFinallyStartsFromReturnSiteScope() {
        var mb = new TestMb();
        var messages = run(
                mb,
                mb.bind("a", canary(mb, 2)),
                mb.labeled(
                        "out",
                        mb.seqOf(
                                mb.tryCatchFinally(
                                        mb.seqOf(
                                                mb.ifOf(
                                                        TList.of(
                                                                new TestMb.Branch(
                                                                        T0130DropThrowTest.dynTrue(mb),
                                                                        mb.returnLabel("out"))),
                                                        Opt.none()),
                                                setA(mb, 3)),
                                        Opt.none(),
                                        Opt.some(observeA(mb))),
                                setA(mb, 2),
                                mb.tupleOf())),
                log(mb, "after"));
        assertIterableEquals(TList.of("drop_even", "after", "drop_even"), messages);
    }

    @Test
    public void test00800RethrowFromCatchThroughFinally() {
        var mb = new TestMb();
        var messages = run(
                mb,
                mb.bind("a", canary(mb, 2)),
                mb.tryCatchFinally(
                        mb.tryCatchFinally(
                                maybeThrow(mb, true, "boom"),
                                Opt.some(new TestMb.Catch(
                                        "e", mb.typesString(), mb.seqOf(setA(mb, 3), mb.throw_(mb.scopeUse("e"))))),
                                Opt.some(observeA(mb))),
                        Opt.some(catchLog(mb, setA(mb, 4))),
                        Opt.none()),
                log(mb, "after"));
        assertIterableEquals(TList.of("drop_odd", "boom", "after", "drop_even"), messages);
    }

    @Test
    public void test00900SwallowThenFinally() {
        var mb = new TestMb();
        var messages = run(
                mb,
                mb.bind("a", canary(mb, 2)),
                mb.tryCatchFinally(
                        mb.seqOf(maybeThrow(mb, true, "boom"), setA(mb, 3)),
                        Opt.some(catchLog(mb, setA(mb, 3))),
                        Opt.some(observeA(mb))),
                log(mb, "after"));
        assertIterableEquals(TList.of("boom", "drop_odd", "after", "drop_odd"), messages);
    }

    @Test
    public void test01000MutationBeforeThrowingCallSeenByFinally() {
        var mb = new TestMb();
        var messages = run(
                mb,
                mb.bind("a", canary(mb, 2)),
                mb.tryCatchFinally(
                        mb.tryCatchFinally(
                                mb.seqOf(setA(mb, 3), maybeThrow(mb, true, "boom")),
                                Opt.none(),
                                Opt.some(observeA(mb))),
                        Opt.some(catchLog(mb)),
                        Opt.none()),
                log(mb, "after"));
        assertIterableEquals(TList.of("drop_odd", "boom", "after", "drop_odd"), messages);
    }

    @Test
    public void test01100ChainedDropsAfterFinallyPerSiteState() {
        for (var first : TList.of(true, false)) {
            var mb = new TestMb();
            var messages = run(
                    mb,
                    mb.tryCatchFinally(
                            mb.seqOf(
                                    mb.bind("a", canary(mb, 2)),
                                    mb.tryCatchFinally(
                                            mb.seqOf(
                                                    maybeThrow(mb, first, "b1"),
                                                    setA(mb, 3),
                                                    maybeThrow(mb, !first, "b2")),
                                            Opt.none(),
                                            Opt.some(observeA(mb)))),
                            Opt.some(catchLog(mb)),
                            Opt.none()),
                    log(mb, "after"));
            var expected = first
                    ? TList.of("drop_even", "drop_even", "b1", "after")
                    : TList.of("drop_odd", "drop_odd", "b2", "after");
            assertIterableEquals(expected, messages);
        }
    }

    @Test
    public void test01200FinallyMutationDroppedByChainAfterFinally() {
        var mb = new TestMb();
        var messages = run(
                mb,
                mb.tryCatchFinally(
                        mb.seqOf(
                                mb.bind("a", canary(mb, 2)),
                                mb.tryCatchFinally(
                                        maybeThrow(mb, true, "boom"),
                                        Opt.none(),
                                        Opt.some(mb.seqOf(setA(mb, 3), mb.tupleOf())))),
                        Opt.some(catchLog(mb)),
                        Opt.none()),
                log(mb, "after"));
        assertIterableEquals(TList.of("drop_odd", "boom", "after"), messages);
    }

    @Test
    public void test01300FinallySitesWithDivergedOuterStateRefused() {
        var mb = new TestMb();
        var modules = new TMap<String, SourceModule>();
        modules.put(
                "main",
                new SourceModule.V1(moduleSeq(
                        bindEvenOddType(mb, "MutCanary"),
                        mb.bind("a", canary(mb, 2)),
                        mb.tryCatchFinally(
                                mb.tryCatchFinally(
                                        mb.seqOf(maybeThrow(mb, true, "b1"), setA(mb, 3), maybeThrow(mb, false, "b2")),
                                        Opt.none(),
                                        Opt.some(mb.seqOf(log(mb, "fin"), mb.tupleOf()))),
                                Opt.some(catchLog(mb)),
                                Opt.none()))));
        assertRefused(modules);
    }

    @Test
    public void test01310CatchSitesWithDivergedOuterStateRefused() {
        var mb = new TestMb();
        var modules = new TMap<String, SourceModule>();
        modules.put(
                "main",
                new SourceModule.V1(moduleSeq(
                        bindEvenOddType(mb, "MutCanary"),
                        mb.bind("a", canary(mb, 2)),
                        mb.tryCatchFinally(
                                mb.seqOf(maybeThrow(mb, true, "b1"), setA(mb, 3), maybeThrow(mb, false, "b2")),
                                Opt.some(catchLog(mb)),
                                Opt.none()))));
        assertRefused(modules);
    }

    @Test
    public void test01400CatchOverBodyThatCannotThrowRefused() {
        var mb = new TestMb();
        var modules = new TMap<String, SourceModule>();
        modules.put(
                "main",
                new SourceModule.V1(TList.of(
                        mb.tryCatchFinally(mb.seqOf(log(mb, "body"), mb.tupleOf()), Opt.some(catchLog(mb)), Opt.none()),
                        log(mb, "after"))));
        assertRefused(modules);
    }

    @Test
    public void test01410CatchOverBodyWhoseThrowsAreAllCaughtInsideRefused() {
        var mb = new TestMb();
        var modules = new TMap<String, SourceModule>();
        modules.put(
                "main",
                new SourceModule.V1(TList.of(
                        mb.tryCatchFinally(
                                mb.tryCatchFinally(maybeThrow(mb, true, "inner"), Opt.some(catchLog(mb)), Opt.none()),
                                Opt.some(catchLog(mb)),
                                Opt.none()),
                        log(mb, "after"))));
        assertRefused(modules);
    }

    @Test
    public void test01420CatchOverBodyThrowingOnlyThroughFinallyAccepted() {
        var mb = new TestMb();
        var messages = run(
                mb,
                mb.tryCatchFinally(
                        mb.tryCatchFinally(
                                maybeThrow(mb, true, "boom"),
                                Opt.none(),
                                Opt.some(mb.seqOf(log(mb, "fin"), mb.tupleOf()))),
                        Opt.some(catchLog(mb)),
                        Opt.none()),
                log(mb, "after"));
        assertIterableEquals(TList.of("fin", "boom", "after"), messages);
    }

    private static SourceExpr dyn(TestMb mb, boolean value) {
        return mb.operatorEq(mb.as(mb.num(1.0), mb.typesLong()), mb.as(mb.num(value ? 1.0 : 2.0), mb.typesLong()));
    }

    private static SourceExpr ifDyn(TestMb mb, boolean value, SourceExpr then) {
        return mb.ifOf(TList.of(new TestMb.Branch(dyn(mb, value), then)), Opt.none());
    }

    private static TMap<String, SourceModule> program(TestMb mb, SourceExpr... main) {
        var modules = new TMap<String, SourceModule>();
        modules.put("main", new SourceModule.V1(moduleSeq(bindEvenOddType(mb, "MutCanary"), main)));
        return modules;
    }

    @Test
    public void test01500FinallyBodyThrowingRefused() {
        var mb = new TestMb();
        assertRefused(program(
                mb,
                mb.tryCatchFinally(
                        mb.tryCatchFinally(
                                maybeThrow(mb, true, "boom"), Opt.none(), Opt.some(mb.throw_(mb.str("fin")))),
                        Opt.some(catchLog(mb)),
                        Opt.none())));
    }

    @Test
    public void test01510FinallyBodyReturningRefused() {
        var mb = new TestMb();
        assertRefused(program(
                mb,
                mb.labeled(
                        "out",
                        mb.tryCatchFinally(
                                mb.seqOf(log(mb, "body"), mb.tupleOf()),
                                Opt.none(),
                                Opt.some(mb.returnLabel("out"))))));
    }

    @Test
    public void test01700ReturnCrossingTwoFinallies() {
        var mb = new TestMb();
        var messages = run(
                mb,
                mb.bind("a", canary(mb, 2)),
                mb.labeled(
                        "out",
                        mb.tryCatchFinally(
                                mb.tryCatchFinally(
                                        mb.returnLabel("out"),
                                        Opt.none(),
                                        Opt.some(mb.seqOf(setA(mb, 3), mb.tupleOf()))),
                                Opt.none(),
                                Opt.some(mb.seqOf(observeA(mb), setA(mb, 4), mb.tupleOf())))),
                log(mb, "after"));
        assertIterableEquals(TList.of("drop_odd", "after", "drop_even"), messages);
    }

    @Test
    public void test01710ReturnValueCrossingTwoFinallies() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var messages = run(
                mb,
                mb.bind("a", canary(mb, 2)),
                mb.bind(
                        "r",
                        mb.labeled(
                                "out",
                                mb.tryCatchFinally(
                                        mb.tryCatchFinally(
                                                mb.return_("out", mb.as(mb.num(5), mb.typesLong())),
                                                Opt.none(),
                                                Opt.some(mb.seqOf(setA(mb, 3), mb.tupleOf()))),
                                        Opt.none(),
                                        Opt.some(mb.seqOf(observeA(mb), setA(mb, 4), mb.tupleOf()))))),
                mb.call(mb.log(), e.toStr(e.v("r"))));
        assertIterableEquals(TList.of("drop_odd", "5", "drop_even"), messages);
    }

    @Test
    public void test01600ThrowSitesInsideNestedCatchBodyReachOuterCatch() {
        var mb = new TestMb();
        var messages = run(
                mb,
                mb.bind("a", canary(mb, 2)),
                mb.tryCatchFinally(
                        mb.tryCatchFinally(
                                maybeThrow(mb, true, "b1"),
                                Opt.some(new TestMb.Catch(
                                        "e",
                                        mb.typesString(),
                                        mb.seqOf(
                                                setA(mb, 3),
                                                ifDyn(mb, true, mb.throw_(mb.str("b2"))),
                                                mb.throw_(mb.str("b3"))))),
                                Opt.none()),
                        Opt.some(catchLog(mb, observeA(mb), setA(mb, 2))),
                        Opt.none()),
                log(mb, "after"));
        assertIterableEquals(TList.of("b2", "drop_odd", "after", "drop_even"), messages);
    }

    @Test
    public void test01800LoopBodyEndsBreakArrivalsWithDivergedStateRefused() {
        var mb = new TestMb();
        assertRefused(program(
                mb,
                mb.bind("a", canary(mb, 2)),
                mb.labeled(
                        "brk",
                        mb.loop(mb.seqOf(ifDyn(mb, true, mb.returnLabel("brk")), setA(mb, 3), mb.returnLabel("brk")))),
                log(mb, "after")));
    }

    @Test
    public void test01810LoopBodyEndsBreakScopeNotBodyEndScope() {
        for (var breaks : TList.of(true, false)) {
            var mb = new TestMb();
            var messages = run(
                    mb,
                    mb.bind("a", canary(mb, 2)),
                    mb.labeled(
                            "out",
                            mb.seqOf(
                                    mb.labeled(
                                            "brk",
                                            mb.loop(mb.seqOf(
                                                    setA(mb, 3),
                                                    ifDyn(mb, breaks, mb.returnLabel("brk")),
                                                    setA(mb, 2),
                                                    mb.returnLabel("out")))),
                                    observeA(mb),
                                    log(mb, "broke"),
                                    setA(mb, 2),
                                    mb.tupleOf())),
                    log(mb, "after"));
            var expected =
                    breaks ? TList.of("drop_odd", "broke", "after", "drop_even") : TList.of("after", "drop_even");
            assertIterableEquals(expected, messages);
        }
    }

    @Test
    public void test01820LoopWithoutBreakMakesFollowingCodeUnreachable() {
        var mb = new TestMb();
        assertRefused(program(
                mb,
                mb.labeled("out", mb.seqOf(mb.loop(mb.returnLabel("out")), log(mb, "dead"), mb.tupleOf())),
                log(mb, "after")));
    }

    private static void assertRefused(TMap<String, SourceModule> modules) {
        var res = Helpers.compile(Helpers.newGx(modules), new SourceSpecAbsolute.Virtual("main"));
        assertTrue(
                switch (res) {
                    case Result.Err<?, ?> ignored -> true;
                    case Result.Ok<?, ?> ignored -> false;
                });
    }
}
