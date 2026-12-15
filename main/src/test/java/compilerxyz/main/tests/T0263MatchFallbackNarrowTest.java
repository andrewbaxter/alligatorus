package compilerxyz.main.tests;

import static compilerxyz.main.tests.T0262MatchFallbackUnnarrowedTest.argField;
import static compilerxyz.main.tests.T0262MatchFallbackUnnarrowedTest.matchSome;
import static compilerxyz.main.tests.T0262MatchFallbackUnnarrowedTest.optionType;
import static compilerxyz.main.tests.T0262MatchFallbackUnnarrowedTest.optionView;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import org.junit.jupiter.api.Test;

public final class T0263MatchFallbackNarrowTest {
    private static SourceExpr bindRefused(TestMbShorthand e) {
        return e.eresultErr(e.mb.typesBindResult(), argField(e, "loc"), e.s("OptionView is not bound"));
    }

    private static SourceExpr bindOption(TestMbShorthand e) {
        return e.mb.delegateAspect(optionType(e), e.mb.evalAspectBind(), "bind", "xx", "loc", "cv");
    }

    private static SourceExpr narrowUnchanged(TestMbShorthand e) {
        return e.eresultOk(e.mb.typesCodeValue(), argField(e, "base"));
    }

    private static SourceExpr someActive(TestMbShorthand e) {
        return e.mb.operatorEq(e.v("arg"), e.intOf(0));
    }

    private static TMap<String, SourceModule> modules(TestMbShorthand e, SourceExpr view, TList<SourceExpr> matches) {
        var body = new TList<SourceExpr>();
        body.add(e.let("view", view));
        body.addAll(matches);
        var modules = new TMap<String, SourceModule>();
        modules.put("main", new SourceModule.V1(body));
        return modules;
    }

    private static SourceExpr matchOnly(TestMbShorthand e, String key) {
        return e.mb.matchOf(
                e.mb.as(e.optSome(e.mb.typesString(), e.dstr("x")), e.v("view")),
                e.s("_"),
                TList.of(new TestMb.Branch(e.s(key), e.call(e.mb.log(), e.dstr(key)))),
                Opt.none());
    }

    private static boolean compileFails(TMap<String, SourceModule> modules) {
        return Helpers.compile(Helpers.newGx(modules), new SourceSpecAbsolute.Virtual("main"))
                .resultIsErr();
    }

    @Test
    public void test00000FallbackBindsTheNarrowedValue() {
        var e = new TestMbShorthand();
        var narrowToOption = e.eresultOk(
                e.mb.typesCodeValue(), e.mb.evalRetag(argField(e, "loc"), argField(e, "base"), optionType(e)));
        var view = optionView(e, e.b(true), narrowToOption, bindRefused(e));
        var messages = T0130DropThrowTest.messages(T0130DropThrowTest.compileOk(modules(
                e,
                view,
                TList.of(
                        matchSome(e, e.optSome(e.mb.typesString(), e.dstr("x"))),
                        matchSome(e, e.optNone(e.mb.typesString()))))));
        assertIterableEquals(TList.of("some", "fallback"), messages, () -> "got logs=" + messages);
    }

    @Test
    public void test00100FallbackBindsWhatNarrowYields() {
        var e = new TestMbShorthand();
        var view = optionView(e, e.b(true), narrowUnchanged(e), bindRefused(e));
        assertTrue(compileFails(modules(e, view, TList.of(matchSome(e, e.optNone(e.mb.typesString()))))));
    }

    @Test
    public void test00200ActiveVariantsComeFromTheAspect() {
        var e = new TestMbShorthand();
        var view = optionView(e, someActive(e), narrowUnchanged(e), bindOption(e));
        var messages = T0130DropThrowTest.messages(
                T0130DropThrowTest.compileOk(modules(e, view, TList.of(matchOnly(e, "some")))));
        assertIterableEquals(TList.of("some"), messages, () -> "got logs=" + messages);
    }

    @Test
    public void test00300CaseOfAnInactiveVariantFails() {
        var e = new TestMbShorthand();
        var view = optionView(e, someActive(e), narrowUnchanged(e), bindOption(e));
        assertTrue(compileFails(modules(e, view, TList.of(matchOnly(e, "none")))));
    }
}
