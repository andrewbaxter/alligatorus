package compilerxyz.main.tests;

import static compilerxyz.main.tests.T0130DropThrowTest.compileOk;
import static compilerxyz.main.tests.T0130DropThrowTest.messages;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;

import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import org.junit.jupiter.api.Test;

public final class T0303SetBasePendingTest {
    private static final TList<String> FORWARDED = TList.of(
            "initial_bind",
            "cast_exception",
            "exc_cleanup",
            "guarded",
            "try_catch_finally",
            "seq",
            "jump",
            "land",
            "source_value",
            "exit_value",
            "record",
            "exit",
            "exit_trampoline",
            "drop",
            "return_function",
            "stage",
            "condition",
            "if",
            "loop",
            "match",
            "lower");

    private static TList<String> setProgram(boolean doThrow) {
        var mb = new TestMb();
        return T0165MutableDropForkTest.compileAndRun(T0165MutableDropForkTest.moduleSeq(
                T0165MutableDropForkTest.bindEvenOddType(mb, "MutCanary"),
                mb.tryCatchFinally(
                        mb.seqOf(
                                mb.bind("a", mb.as(mb.num(2.0), mb.scopeUse("even_type"))),
                                mb.set(
                                        mb.scopeUse("a"),
                                        mb.seqOf(
                                                T0165MutableDropForkTest.maybeThrow(mb, doThrow, "boom"),
                                                mb.return_(mb.num(3.0)))),
                                mb.call(mb.log(), mb.str("set done"))),
                        Opt.some(new TestMb.Catch(
                                "e", mb.builtin("types", "string"), mb.seqOf(mb.call(mb.log(), mb.scopeUse("e"))))),
                        Opt.none()),
                mb.call(mb.log(), mb.str("after"))));
    }

    private static TList<String> placeProgram(boolean doThrow) {
        var mb = new TestMb();
        return T0165MutableDropForkTest.compileAndRun(T0165MutableDropForkTest.moduleSeq(
                T0165MutableDropForkTest.bindEvenOddType(mb, "MutCanary", true),
                mb.tryCatchFinally(
                        mb.seqOf(
                                mb.bind("x", mb.as(mb.num(2.0), mb.scopeUse("even_type"))),
                                mb.set(
                                        mb.scopeUse("x"),
                                        mb.seqOf(
                                                T0165MutableDropForkTest.maybeThrow(mb, doThrow, "boom"),
                                                mb.return_(mb.num(3.0)))),
                                mb.call(mb.log(), mb.str("set done"))),
                        Opt.some(new TestMb.Catch(
                                "e", mb.builtin("types", "string"), mb.seqOf(mb.call(mb.log(), mb.scopeUse("e"))))),
                        Opt.none()),
                mb.call(mb.log(), mb.str("after"))));
    }

    private static TList<String> addProgram(boolean doThrow) {
        var mb = new TestMb();
        return T0165MutableDropForkTest.compileAndRun(T0165MutableDropForkTest.moduleSeq(
                T0165MutableDropForkTest.bindEvenOddType(mb, "MutCanary"),
                mb.tryCatchFinally(
                        mb.seqOf(
                                mb.bind("a", mb.as(mb.num(2.0), mb.scopeUse("even_type"))),
                                mb.bind(
                                        "b",
                                        mb.operatorAdd(
                                                mb.scopeUse("a"),
                                                mb.seqOf(
                                                        T0165MutableDropForkTest.maybeThrow(mb, doThrow, "boom"),
                                                        mb.return_(mb.num(1.0))))),
                                mb.call(mb.log(), mb.str("add done"))),
                        Opt.some(new TestMb.Catch(
                                "e", mb.builtin("types", "string"), mb.seqOf(mb.call(mb.log(), mb.scopeUse("e"))))),
                        Opt.none()),
                mb.call(mb.log(), mb.str("after"))));
    }

    @Test
    public void test00000SetBaseThrowDropsTheBindingOnce() {
        var messages = setProgram(true);
        assertIterableEquals(TList.of("drop_even", "boom", "after"), messages, () -> "got logs=" + messages);
    }

    @Test
    public void test00020BinaryBaseThrowDropsTheOperandCopyAndTheBinding() {
        var messages = addProgram(true);
        assertIterableEquals(
                TList.of("drop_even", "drop_even", "boom", "after"), messages, () -> "got logs=" + messages);
    }

    @Test
    public void test00030BinaryNormalPathDropsEachOwnerOnce() {
        var messages = addProgram(false);
        assertIterableEquals(
                TList.of("add done", "drop_odd", "drop_even", "after"), messages, () -> "got logs=" + messages);
    }

    @Test
    public void test00010SetConsumesTheBaseOnTheNormalPath() {
        var messages = setProgram(false);
        assertIterableEquals(TList.of("set done", "drop_odd", "after"), messages, () -> "got logs=" + messages);
    }

    @Test
    public void test00040PlaceBaseThrowReleasesThenDropsTheOwnerOnce() {
        var messages = placeProgram(true);
        assertIterableEquals(TList.of("release", "drop_even", "boom", "after"), messages, () -> "got logs=" + messages);
    }

    @Test
    public void test00050PlaceBaseNormalPathReleasesNothing() {
        var messages = placeProgram(false);
        assertIterableEquals(TList.of("set done", "drop_odd", "after"), messages, () -> "got logs=" + messages);
    }

    static SourceExpr unwindLib(TestMbShorthand e, SourceExpr body) {
        return unwindLib(e, TList.of(), TList.of(), body);
    }

    static SourceExpr unwindLib(TestMbShorthand e, TList<SourceExpr> defs, TList<SourceExpr> runLets, SourceExpr body) {
        var arg = e.v("arg");
        var loc = e.fld(arg, "loc");
        var hooks = new TList<TestMbShorthand.P>();
        for (var name : FORWARDED) {
            var forward = e.pipe(e.fld(e.v("inner"), "base"), e.fld(e.mb.evalTarget(), name), arg);
            if (name.equals("guarded") || name.equals("exc_cleanup")) {
                forward = e.seq(e.call(e.mb.log(), e.s("hook " + name)), e.ret(forward));
            }
            hooks.add(e.p(name, forward));
        }
        hooks.add(e.p("calls_unwind", e.b(true)));
        var xx = e.fld(arg, "xx");
        var implSeq = new TList<SourceExpr>();
        implSeq.addAll(runLets);
        implSeq.addAll(TList.of(
                e.let("throwing", e.lower(e.fld(e.v("g"), "func"))),
                e.let("target", e.call(e.lower(e.fld(e.v("wrap"), "new")), e.rec(e.p("base", e.fld(xx, "target"))))),
                e.let(
                        "context",
                        e.call(
                                e.evalBuiltin("expr_context"),
                                e.rec(
                                        e.p("scope", e.fld(xx, "scope")),
                                        e.p("target", e.v("target")),
                                        e.p("vx", e.fld(xx, "vx")),
                                        e.p("exception_type", e.fld(xx, "current_exception_type"))))),
                e.mb.return_(
                        "m",
                        e.call(
                                e.mb.evalConstEval(),
                                e.rec(e.p("xx", e.v("context")), e.p("loc", loc), e.p("staged", e.stage(body)))))));
        var implBody = e.mb.labeled("m", e.mb.seq(implSeq));
        var libSeq = new TList<SourceExpr>();
        libSeq.addAll(TList.of(
                e.let("d", e.define()),
                e.let("g", e.defFunc(e.v("d"), "g")),
                e.funcImpl(
                        e.v("g"),
                        e.mb.typesString(),
                        e.mb.optNoneType(),
                        e.retSome(e.mb.typesString()),
                        e.stage(e.mb.throw_(arg))),
                e.let("wrap", e.defObject(e.v("d"), "wrap target")),
                e.objectImpl(e.v("wrap"), e.rec(e.p("base", e.mb.evalTarget()))),
                e.implInterface(e.v("wrap"), e.mb.evalTarget(), hooks.toArray(TestMbShorthand.P[]::new))));
        libSeq.addAll(defs);
        libSeq.addAll(TList.of(
                e.let("run", e.callM(e.v("d"), "const_func", e.s("run"))),
                e.callM(
                        e.v("run"),
                        "impl",
                        e.rec(
                                e.p("impl_body", e.stage(implBody)),
                                e.p("exception_type", e.mb.optNoneType()),
                                e.p("description", e.optNone(e.mb.typesString())))),
                e.finish(e.v("d")),
                e.ret(e.rec(e.p("run", e.fld(e.v("run"), "func"))))));
        return e.lower(e.mb.seq(libSeq));
    }

    @Test
    public void test00100UnwindGuardKeepsTheDeclaredPaths() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var body = mb.tryCatchFinally(
                mb.tryCatchFinally(
                        e.seq(e.call(e.lowerV("throwing"), e.dstr("boom")), e.ret(e.dstr("not reached"))),
                        Opt.some(new TestMb.Catch("x", mb.typesString(), e.v("x"))),
                        Opt.none()),
                Opt.none(),
                Opt.some(e.tup()));
        var modules = new TMap<String, SourceModule>();
        modules.put("lib", new SourceModule.V1(TList.of(e.ret(unwindLib(e, body)))));
        modules.put(
                "main",
                new SourceModule.V1(TList.of(
                        e.let("lib", e.mb.importExpr(e.s("lib"))),
                        e.call(e.mb.log(), e.callM(e.v("lib"), "run", e.tup())),
                        e.call(e.mb.log(), e.s("after")))));
        var messages = messages(compileOk(modules));
        assertIterableEquals(
                TList.of("hook guarded", "hook guarded", "hook exc_cleanup", "boom", "after"),
                messages,
                () -> "got logs=" + messages);
    }

    @Test
    public void test00200ConstCallBuildsNoUnwindLanding() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var body = e.seq(e.call(mb.typesOption(), mb.typesString()), e.ret(e.s("done")));
        var modules = new TMap<String, SourceModule>();
        modules.put("lib", new SourceModule.V1(TList.of(e.ret(unwindLib(e, body)))));
        modules.put(
                "main",
                new SourceModule.V1(T0165MutableDropForkTest.moduleSeq(
                        T0165MutableDropForkTest.bindEvenOddType(mb, "MutCanary"),
                        mb.bind("a", mb.as(mb.num(2.0), mb.scopeUse("even_type"))),
                        e.let("lib", mb.importExpr(e.s("lib"))),
                        e.call(mb.log(), e.callM(e.v("lib"), "run", e.tup())),
                        e.call(mb.log(), e.s("after")))));
        var messages = messages(compileOk(modules));
        assertIterableEquals(TList.of("done", "after", "drop_even"), messages, () -> "got logs=" + messages);
    }
}
