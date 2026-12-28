package compilerxyz.main.tests;

import static compilerxyz.main.tests.T0130DropThrowTest.canaryBindOk;
import static compilerxyz.main.tests.T0130DropThrowTest.canaryBindingDynamic;
import static compilerxyz.main.tests.T0130DropThrowTest.compileOk;
import static compilerxyz.main.tests.T0130DropThrowTest.makeCanaryConstructor;
import static compilerxyz.main.tests.T0130DropThrowTest.makeCanaryInstance;
import static compilerxyz.main.tests.T0130DropThrowTest.messages;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import compilerxyz.main.eval.BindUse;
import compilerxyz.main.eval.ExprErr;
import compilerxyz.main.langhelp.Compile;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import org.junit.jupiter.api.Test;

public final class T0270UnusedValueBindingTest {
    private static TMap<String, SourceModule> modules(SourceExpr... main) {
        var modules = new TMap<String, SourceModule>();
        modules.put("main", new SourceModule.V1(TList.of(main)));
        return modules;
    }

    private static void assertErrorContains(TMap<String, SourceModule> modules, String fragment) {
        var res = Helpers.compile(Helpers.newGx(modules), new SourceSpecAbsolute.Virtual("main"));
        var text = switch (res) {
            case Result.Ok<Compile.CompileResult, TList<ExprErr>> result ->
                throw new AssertionError("compile succeeded, expected an error");
            case Result.Err<Compile.CompileResult, TList<ExprErr>> result -> {
                var sb = new StringBuilder();
                for (var e : result.error()) sb.append(e.message()).append('\n');
                yield sb.toString();
            }
        };
        assertTrue(text.contains(fragment), () -> "expected error containing [" + fragment + "], got:\n" + text);
    }

    private static TList<String> errorMessages(TMap<String, SourceModule> modules) {
        var res = Helpers.compile(Helpers.newGx(modules), new SourceSpecAbsolute.Virtual("main"));
        return switch (res) {
            case Result.Ok<Compile.CompileResult, TList<ExprErr>> result ->
                throw new AssertionError("compile succeeded, expected an error");
            case Result.Err<Compile.CompileResult, TList<ExprErr>> result -> {
                var out = new TList<String>(result.error().size());
                for (var e : result.error()) {
                    for (var sub : e.errors()) out.add(sub.exprSubErrMessage());
                }
                yield out;
            }
        };
    }

    private static SourceExpr erroringCanary(TestMb mb, String dropMessage) {
        return mb.lower(mb.call(
                mb.lower(makeCanaryConstructor(
                        mb,
                        "Loud",
                        dropMessage,
                        canaryBindOk(mb, canaryBindingDynamic(mb)),
                        TList.of(),
                        Opt.none(),
                        mb.tupleOf(),
                        Opt.some(mb.call(
                                mb.field(mb.call(mb.typesEresult(), mb.typesCodeValue()), mb.str("err")),
                                mb.tupleOf(mb.field(mb.scopeUse("arg"), mb.str("loc")), mb.str(dropMessage)))),
                        Opt.none())),
                mb.tupleOf()));
    }

    @Test
    public void test00000IntLiteralStatementIsFine() {
        var mb = new TestMb();
        var messages = messages(compileOk(modules(mb.num(1), mb.call(mb.log(), mb.str("after")))));
        assertIterableEquals(TList.of("after"), messages);
    }

    @Test
    public void test00100ConstExprStatementIsAnError() {
        var mb = new TestMb();
        assertErrorContains(modules(mb.stage(mb.str("a")), mb.call(mb.log(), mb.str("after"))), "An expr is discarded");
    }

    @Test
    public void test00150RunTimeStageStatementIsAnError() {
        var e = new TestMbShorthand();
        assertErrorContains(
                T0257StageLowerExprTest.modules(e, TList.of(e.stage(e.lower(e.v("x")))), e.v("x")),
                "An expr is discarded");
    }

    @Test
    public void test00160RunTimeExprLoweredAsAStatementIsAnError() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        assertErrorContains(
                T0257StageLowerExprTest.modules(
                        e,
                        TList.of(e.let(
                                "z",
                                mb.as(
                                        e.stage(mb.seq(TList.of(e.lower(e.v("x")), e.call(mb.log(), e.dstr("after"))))),
                                        mb.typesExpr()))),
                        e.v("z")),
                "An expr is discarded");
    }

    @Test
    public void test00200EmptyTupleStatementIsFine() {
        var mb = new TestMb();
        var messages = messages(compileOk(modules(mb.tupleOf(), mb.call(mb.log(), mb.str("after")))));
        assertIterableEquals(TList.of("after"), messages);
    }

    @Test
    public void test00300EresultStatementKeepsItsDiscardMessage() {
        var mb = new TestMb();
        assertErrorContains(
                modules(
                        mb.call(mb.field(mb.call(mb.typesEresult(), mb.typesString()), mb.str("ok")), mb.str("x")),
                        mb.call(mb.log(), mb.str("after"))),
                "An eresult is discarded");
    }

    private static BindUse bindUse(TMap<String, SourceModule> modules, SourceExpr bind) {
        var gx = Helpers.newGx(modules);
        switch (Helpers.compile(gx, new SourceSpecAbsolute.Virtual("main"))) {
            case Result.Ok<Compile.CompileResult, TList<ExprErr>> result -> {}
            case Result.Err<Compile.CompileResult, TList<ExprErr>> result ->
                throw new AssertionError("compile failed: " + result.error());
        }
        var compiles = MustCast.mustCast(Helpers.TestCompiles.class, gx.compiles);
        for (var entry : compiles.compilesBindsMerged().entrySet()) {
            if (entry.getKey().expr() == bind.id().value()) return entry.getValue();
        }
        return BindUse.NONE;
    }

    private static SourceExpr silentCanary(TestMb mb) {
        return mb.lower(mb.call(
                mb.lower(makeCanaryConstructor(
                        mb,
                        "Silent",
                        "never",
                        canaryBindOk(mb, canaryBindingDynamic(mb)),
                        TList.of(),
                        Opt.none(),
                        mb.tupleOf(),
                        Opt.some(mb.call(
                                mb.field(mb.call(mb.typesEresult(), mb.typesCodeValue()), mb.str("ok")),
                                mb.call(
                                        mb.builtin("eval", "code_value_no_value"),
                                        mb.call(
                                                mb.builtin("eval", "code_none"),
                                                mb.field(mb.scopeUse("arg"), mb.str("loc")))))),
                        Opt.none())),
                mb.tupleOf()));
    }

    @Test
    public void test01000UnreadLetIsEvaluatedAndUnread() {
        var mb = new TestMb();
        var x = mb.bind("x", mb.num(1));
        assertEquals(new BindUse(true, false, false), bindUse(modules(x, mb.call(mb.log(), mb.str("after"))), x));
    }

    @Test
    public void test01100UnderscoreIsAnOrdinaryName() {
        var mb = new TestMb();
        var x = mb.bind("_", mb.num(1));
        assertEquals(new BindUse(true, false, false), bindUse(modules(x, mb.call(mb.log(), mb.str("after"))), x));
    }

    @Test
    public void test01200BindingReadOnlyByALowerInsideAStageIsRead() {
        var mb = new TestMb();
        var x = mb.bind("x", mb.str("v"));
        assertEquals(
                new BindUse(true, true, false),
                bindUse(
                        modules(
                                x,
                                mb.bind("y", mb.stage(mb.lower(mb.scopeUse("x")))),
                                mb.call(mb.log(), mb.str("after"))),
                        x));
    }

    @Test
    public void test01300BindingWhoseDropEmitsCodeIsDropped() {
        var mb = new TestMb();
        var instance = mb.bind("instance", mb.as(mb.as(mb.str("X"), mb.typesString()), mb.scopeUse("canary")));
        assertEquals(
                new BindUse(true, false, true),
                bindUse(
                        modules(
                                mb.bind("canary", mb.lower(makeCanaryInstance(mb, "Canary", "dropped"))),
                                instance,
                                mb.call(mb.log(), mb.str("after"))),
                        instance));
    }

    @Test
    public void test01350BindingWhoseDropEmitsNoCodeIsDropped() {
        var mb = new TestMb();
        var instance = mb.bind("instance", mb.as(mb.as(mb.str("Y"), mb.typesString()), mb.scopeUse("silent")));
        assertEquals(
                new BindUse(true, false, true),
                bindUse(
                        modules(mb.bind("silent", silentCanary(mb)), instance, mb.call(mb.log(), mb.str("after"))),
                        instance));
    }

    @Test
    public void test01400UnreadLetBeforeAReturnIsUnread() {
        var mb = new TestMb();
        var x = mb.bind("x", mb.num(1));
        assertEquals(new BindUse(true, false, false), bindUse(modules(mb.seqOf(x, mb.return_(mb.str("r")))), x));
    }

    @Test
    public void test01500ValueStatementWhoseDropEmitsCodeIsFine() {
        var mb = new TestMb();
        var messages = messages(compileOk(modules(
                mb.bind("canary", mb.lower(makeCanaryInstance(mb, "Canary", "dropped"))),
                mb.as(mb.as(mb.str("Y"), mb.typesString()), mb.scopeUse("canary")),
                mb.call(mb.log(), mb.str("after")))));
        assertIterableEquals(TList.of("dropped", "after"), messages);
    }

    @Test
    public void test01550ValueStatementWhoseDropEmitsNoCodeIsFine() {
        var mb = new TestMb();
        var messages = messages(compileOk(modules(
                mb.bind("silent", silentCanary(mb)),
                mb.as(mb.as(mb.str("Y"), mb.typesString()), mb.scopeUse("silent")),
                mb.call(mb.log(), mb.str("after")))));
        assertIterableEquals(TList.of("after"), messages);
    }

    @Test
    public void test01600BindingReadOnlyByADoubleLowerInsideNestedStagesIsRead() {
        var mb = new TestMb();
        var x = mb.bind("x", mb.str("v"));
        assertEquals(
                new BindUse(true, true, false),
                bindUse(
                        modules(
                                x,
                                mb.bind("y", mb.stage(mb.stage(mb.lower(mb.lower(mb.scopeUse("x")))))),
                                mb.call(mb.log(), mb.str("after"))),
                        x));
    }

    @Test
    public void test01700RootBindingIsNotVisibleInsideARootLowerBody() {
        var mb = new TestMb();
        assertErrorContains(
                modules(
                        mb.bind("x", mb.str("v")),
                        mb.bind("_", mb.lower(mb.seqOf(mb.scopeUse("x")))),
                        mb.call(mb.log(), mb.str("after"))),
                "No bound value with id");
    }

    @Test
    public void test01850UnusedStatementKeepsTheBlockDrops() {
        var mb = new TestMb();
        var errors = errorMessages(modules(
                mb.bind("loud", erroringCanary(mb, "loud dropped")),
                mb.seqOf(
                        mb.bind("_", mb.as(mb.as(mb.str("X"), mb.typesString()), mb.scopeUse("loud"))),
                        mb.call(mb.field(mb.call(mb.typesEresult(), mb.typesString()), mb.str("ok")), mb.str("x")),
                        mb.call(mb.log(), mb.str("inner"))),
                mb.call(mb.log(), mb.str("after"))));
        assertIterableEquals(TList.of("An eresult is discarded: match it (ok, errs, mixed)", "loud dropped"), errors);
    }

    @Test
    public void test01870FailedBindKeepsTheBlockDrops() {
        var mb = new TestMb();
        var errors = errorMessages(modules(
                mb.bind("loud", erroringCanary(mb, "loud dropped")),
                mb.seqOf(
                        mb.bind("_", mb.as(mb.as(mb.str("X"), mb.typesString()), mb.scopeUse("loud"))),
                        mb.bind("y", mb.scopeUse("nope")),
                        mb.call(mb.log(), mb.scopeUse("y"))),
                mb.call(mb.log(), mb.str("after"))));
        assertIterableEquals(TList.of("No bound value with id [Str[value=nope]]", "loud dropped"), errors);
    }

    @Test
    public void test01800RootBindingShadowedInsideARootLowerBodyIsUnread() {
        var mb = new TestMb();
        var outer = mb.bind("x", mb.str("v"));
        var inner = mb.bind("x", mb.str("w"));
        var modules = modules(
                outer,
                mb.bind("c", mb.lower(mb.seqOf(inner, mb.return_(mb.scopeUse("x"))))),
                mb.call(mb.log(), mb.scopeUse("c")));
        assertEquals(new BindUse(true, false, false), bindUse(modules, outer));
        assertEquals(new BindUse(true, true, false), bindUse(modules, inner));
    }
}
