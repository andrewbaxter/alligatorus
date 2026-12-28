package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import compilerxyz.main.eval.ExprErr;
import compilerxyz.main.langhelp.Compile;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.main.tests.T0165MutableDropForkTest.DropMode;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import org.junit.jupiter.api.Test;

public final class T0307DropPanicTest {
    private record Failed(String errors, TList<String> logs, String bytecode) {}

    private static Failed compileFails(TMap<String, SourceModule> modules) {
        var gx = Helpers.newGx(modules);
        gx.captureBytecode = true;
        var res = Helpers.compile(gx, new SourceSpecAbsolute.Virtual("main"));
        var errors = switch (res) {
            case Result.Ok<Compile.CompileResult, TList<ExprErr>> result ->
                throw new AssertionError("compile succeeded; logs=" + T0130DropThrowTest.messages(result.value()));
            case Result.Err<Compile.CompileResult, TList<ExprErr>> result ->
                result.error().toString();
        };
        var logs = MustCast.mustCast(Helpers.TestCompiles.class, gx.compiles).compilesLogMessagesMerged();
        var bytecode = new StringBuilder();
        for (var entry : gx.capturedBytecode.entrySet()) {
            bytecode.append(Helpers.disassembledBytes(entry.getValue()));
        }
        return new Failed(errors, logs, bytecode.toString());
    }

    private static TMap<String, SourceModule> mainOnly(TList<SourceExpr> body) {
        var modules = new TMap<String, SourceModule>();
        modules.put("main", new SourceModule.V1(body));
        return modules;
    }

    private static SourceExpr bindParity(TestMb mb, String name, double value) {
        return mb.bind(name, mb.as(mb.num(value), mb.scopeUse("even_type")));
    }

    private static TMap<String, SourceModule> unwindModules(
            TestMbShorthand e, SourceExpr body, DropMode evenDrop, double... parities) {
        var mb = e.mb;
        var modules = new TMap<String, SourceModule>();
        modules.put("lib", new SourceModule.V1(TList.of(e.ret(T0303SetBasePendingTest.unwindLib(e, body)))));
        var main = new TList<SourceExpr>();
        main.addAll(T0165MutableDropForkTest.bindEvenOddType(mb, "PanicCanary", false, evenDrop, DropMode.PANIC));
        for (int i = 0; i < parities.length; i++) main.add(bindParity(mb, "v" + i, parities[i]));
        main.add(e.let("lib", mb.importExpr(e.s("lib"))));
        main.add(e.callM(e.v("lib"), "run", e.tup()));
        modules.put("main", new SourceModule.V1(main));
        return modules;
    }

    private static TList<SourceExpr> dynamicTypes(TestMb mb) {
        return T0165MutableDropForkTest.bindEvenOddType(mb, "PanicCanary", false, DropMode.LOG, DropMode.PANIC);
    }

    @Test
    public void test00000PanickingDropEndsTheEnclosingBlock() {
        var mb = new TestMb();
        var failed = compileFails(mainOnly(T0165MutableDropForkTest.moduleSeq(
                dynamicTypes(mb),
                bindParity(mb, "a", 2.0),
                mb.seqOf(bindParity(mb, "b", 3.0), mb.call(mb.log(), mb.str("block"))))));
        assertTrue(failed.errors().contains("drop_odd panic"), () -> "errors=" + failed.errors());
        assertIterableEquals(TList.of("block"), failed.logs(), () -> "got logs=" + failed.logs());
        assertTrue(failed.bytecode().contains("DynPanic"), () -> "no panic emitted: " + failed.bytecode());
        assertFalse(
                failed.bytecode().contains("drop_even"),
                () -> "code emitted after the always-panicking drop: " + failed.bytecode());
    }

    @Test
    public void test00100DiscardWithPanickingDropEndsControl() {
        var mb = new TestMb();
        var res = Helpers.compile(
                Helpers.newGx(mainOnly(T0165MutableDropForkTest.moduleSeq(
                        dynamicTypes(mb),
                        mb.as(mb.num(3.0), mb.scopeUse("even_type")),
                        mb.call(mb.log(), mb.str("after"))))),
                new SourceSpecAbsolute.Virtual("main"));
        var text = res.toString();
        assertTrue(text.contains("Unreachable"), () -> "expected an unreachable error; got " + text);
    }

    @Test
    public void test00200DynamicTargetPanicDoesNotUnwind() {
        var mb = new TestMb();
        var failed = compileFails(mainOnly(T0165MutableDropForkTest.moduleSeq(
                dynamicTypes(mb),
                bindParity(mb, "a", 2.0),
                bindParity(mb, "b", 3.0),
                mb.call(mb.log(), mb.str("body")))));
        assertTrue(failed.errors().contains("drop_odd panic"), () -> "errors=" + failed.errors());
        assertIterableEquals(TList.of("body"), failed.logs(), () -> "got logs=" + failed.logs());
    }

    @Test
    public void test00300UnwindTargetPanicStillDropsTheRemainingValues() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var body = e.seq(mb.bind("x", e.v("v0")), mb.bind("y", e.v("v1")), e.ret(e.dstr("done")));
        var failed = compileFails(unwindModules(e, body, DropMode.PANIC, 2.0, 3.0));
        assertTrue(
                failed.errors().contains("drop_even panic") && !failed.errors().contains("drop_odd panic"),
                () -> "x's drop must run after y's drop panicked (its panic replaces y's); errors=" + failed.errors());
    }

    @Test
    public void test00400UnwindTargetRemainingDropRunsLast() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var body = e.seq(mb.bind("x", e.v("v0")), mb.bind("y", e.v("v1")), e.ret(e.dstr("done")));
        var failed = compileFails(unwindModules(e, body, DropMode.PANIC, 3.0, 2.0));
        assertTrue(
                failed.errors().contains("drop_odd panic") && !failed.errors().contains("drop_even panic"),
                () -> "x's drop must run last; errors=" + failed.errors());
    }

    @Test
    public void test00500UnwindTargetDiscardWithPanickingDropEndsControl() {
        var e = new TestMbShorthand();
        var res = Helpers.compile(
                Helpers.newGx(unwindModules(e, e.seq(e.v("v0"), e.ret(e.dstr("done"))), DropMode.PANIC, 3.0)),
                new SourceSpecAbsolute.Virtual("main"));
        var text = res.toString();
        assertTrue(text.contains("Unreachable"), () -> "expected an unreachable error; got " + text);
    }

    private static int unwindLandings(int values) {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var parts = new TList<SourceExpr>();
        var parities = new double[values];
        for (int i = 0; i < values; i++) {
            parts.add(mb.bind("x" + i, e.v("v" + i)));
            parities[i] = 2.0;
        }
        parts.add(e.ret(e.dstr("done")));
        var failed = compileFails(unwindModules(e, e.seq(parts.toArray(SourceExpr[]::new)), DropMode.PANIC, parities));
        int landings = 0;
        for (var log : failed.logs()) {
            if (log.equals("hook exc_cleanup")) landings++;
        }
        return landings;
    }

    @Test
    public void test00600UnwindLandingsGrowLinearly() {
        var two = unwindLandings(2);
        var three = unwindLandings(3);
        var four = unwindLandings(4);
        var five = unwindLandings(5);
        assertTrue(
                three - two == four - three && five - four == four - three,
                () -> "landing blocks per value count: " + two + ", " + three + ", " + four + ", " + five);
    }
}
