package compilerxyz.main.tests;

import static compilerxyz.main.tests.T0130DropThrowTest.compileOk;
import static compilerxyz.main.tests.T0130DropThrowTest.messages;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import org.junit.jupiter.api.Test;

public final class T0266ConstMatchTest {
    private static SourceModule lib(TestMbShorthand e) {
        var arg = e.v("arg");
        var boomBody = e.mb.labeled(
                "m",
                e.seq(
                        e.ifOnly(e.mb.operatorEq(e.dstr("a"), e.dstr("a")), e.mb.panic(e.s("untaken arm evaluated"))),
                        e.mb.return_(
                                "m",
                                e.call(
                                        e.mb.evalConstEval(),
                                        e.rec(
                                                e.p("xx", e.fld(arg, "xx")),
                                                e.p("loc", e.fld(arg, "loc")),
                                                e.p("staged", e.stage(e.s("never"))))))));
        return new SourceModule.V1(TList.of(e.ret(e.lower(e.seq(
                e.let("d", e.define()),
                e.let("boom", e.callM(e.v("d"), "const_func", e.s("boom"))),
                e.callM(
                        e.v("boom"),
                        "impl",
                        e.rec(
                                e.p("impl_body", e.stage(boomBody)),
                                e.p("exception_type", e.mb.optNoneType()),
                                e.p("description", e.optNone(e.mb.typesString())))),
                e.let("builder", e.callM0(e.v("d"), "union")),
                e.let("str", variant(e, "strtag", e.mb.typesString())),
                e.let("num", variant(e, "numtag", e.mb.typesInt())),
                e.let("word", variant(e, "wordtag", e.mb.typesString())),
                e.finish(e.v("d")),
                e.ret(e.rec(
                        e.p("type", e.fld(e.v("builder"), "type")),
                        e.p("str", e.v("str")),
                        e.p("num", e.v("num")),
                        e.p("word", e.v("word")),
                        e.p("boom", e.fld(e.v("boom"), "func")))))))));
    }

    private static SourceExpr variant(TestMbShorthand e, String tag, SourceExpr type) {
        return e.callM(e.v("builder"), "variant", e.rec(e.p("tag", e.s(tag)), e.p("type_ref", type)));
    }

    private static SourceExpr strnum(TestMbShorthand e) {
        var type = e.fld(e.v("lib"), "type");
        return e.let(
                "strnum",
                e.lower(e.seq(
                        e.let("lib", e.mb.importExpr(e.s("lib"))),
                        e.ret(e.rec(
                                e.p("num7", e.mb.as(e.callM(e.v("lib"), "num", e.n(7)), type)),
                                e.p("strx", e.mb.as(e.callM(e.v("lib"), "str", e.dstr("x")), type)),
                                e.p("word", e.mb.as(e.callM(e.v("lib"), "word", e.dstr("w")), type)))))));
    }

    private static SourceExpr logged(TestMbShorthand e, SourceExpr value) {
        return e.call(e.mb.log(), value);
    }

    private static SourceExpr untaken(TestMbShorthand e) {
        return e.seq(logged(e, e.v("unbound_name")), logged(e, e.callM(e.v("lib"), "boom", e.tup())));
    }

    private static TList<String> run(TestMbShorthand e, TList<SourceExpr> body) {
        var modules = new TMap<String, SourceModule>();
        modules.put("lib", lib(e));
        var main = new TList<SourceExpr>();
        main.add(e.let("lib", e.mb.importExpr(e.s("lib"))));
        main.addAll(body);
        modules.put("main", new SourceModule.V1(main));
        return messages(compileOk(modules));
    }

    private static boolean fails(TestMbShorthand e, TList<SourceExpr> body) {
        var modules = new TMap<String, SourceModule>();
        modules.put("lib", lib(e));
        var main = new TList<SourceExpr>();
        main.add(e.let("lib", e.mb.importExpr(e.s("lib"))));
        main.addAll(body);
        modules.put("main", new SourceModule.V1(main));
        return Helpers.compile(Helpers.newGx(modules), new SourceSpecAbsolute.Virtual("main"))
                .resultIsErr();
    }

    private static SourceExpr match(
            TestMbShorthand e, SourceExpr base, TList<TestMb.Branch> cases, Opt<SourceExpr> fallback) {
        return e.mb.matchOf(base, e.s("y"), cases, fallback);
    }

    private static TestMb.Branch arm(TestMbShorthand e, String tag, SourceExpr body) {
        return new TestMb.Branch(e.s(tag), body);
    }

    @Test
    public void test00000OnlyTheTakenCaseIsEvaluated() {
        var e = new TestMbShorthand();
        var messages = run(
                e,
                TList.of(
                        strnum(e),
                        match(
                                e,
                                e.fld(e.v("strnum"), "num7"),
                                TList.of(
                                        arm(e, "strtag", untaken(e)),
                                        arm(e, "numtag", logged(e, e.toStr(e.v("y")))),
                                        arm(e, "wordtag", untaken(e))),
                                Opt.none()),
                        match(
                                e,
                                e.fld(e.v("strnum"), "strx"),
                                TList.of(
                                        arm(e, "strtag", logged(e, e.v("y"))),
                                        arm(e, "numtag", untaken(e)),
                                        arm(e, "wordtag", untaken(e))),
                                Opt.none())));
        assertIterableEquals(TList.of("7", "x"), messages, () -> "got logs=" + messages);
    }

    @Test
    public void test00010TheCaseValueIsTheMatchValue() {
        var e = new TestMbShorthand();
        var messages = run(
                e,
                TList.of(
                        strnum(e),
                        e.let(
                                "r",
                                match(
                                        e,
                                        e.fld(e.v("strnum"), "num7"),
                                        TList.of(
                                                arm(e, "strtag", e.n(1)),
                                                arm(e, "numtag", e.cat(e.s("num "), e.toStr(e.v("y")))),
                                                arm(e, "wordtag", e.b(true))),
                                        Opt.none())),
                        logged(e, e.v("r"))));
        assertIterableEquals(TList.of("num 7"), messages, () -> "got logs=" + messages);
    }

    @Test
    public void test00020FallbackTakesTheUncoveredVariants() {
        var e = new TestMbShorthand();
        var messages = run(
                e,
                TList.of(
                        strnum(e),
                        match(
                                e,
                                e.fld(e.v("strnum"), "word"),
                                TList.of(arm(e, "strtag", untaken(e)), arm(e, "numtag", untaken(e))),
                                Opt.some(logged(e, e.s("fallback")))),
                        match(
                                e,
                                e.fld(e.v("strnum"), "num7"),
                                TList.of(arm(e, "numtag", logged(e, e.toStr(e.v("y"))))),
                                Opt.some(untaken(e)))));
        assertIterableEquals(TList.of("fallback", "7"), messages, () -> "got logs=" + messages);
    }

    @Test
    public void test00030PayloadIsConstant() {
        var e = new TestMbShorthand();
        var inner = e.mb.call(e.mb.typesOption(), e.mb.typesString());
        var outer = e.lower(e.optSome(inner, e.optNone(e.mb.typesString())));
        var messages = run(
                e,
                TList.of(match(
                        e,
                        outer,
                        TList.of(
                                arm(
                                        e,
                                        "some",
                                        e.mb.matchOf(
                                                e.v("y"),
                                                e.s("z"),
                                                TList.of(
                                                        arm(e, "some", untaken(e)),
                                                        arm(e, "none", logged(e, e.s("none")))),
                                                Opt.none())),
                                arm(e, "none", untaken(e))),
                        Opt.none())));
        assertIterableEquals(TList.of("none"), messages, () -> "got logs=" + messages);
    }

    @Test
    public void test00035TakenCaseSetsOuterBindings() {
        var e = new TestMbShorthand();
        var messages = run(
                e,
                TList.of(
                        strnum(e),
                        e.let("seen", e.dstr("before")),
                        e.let("count", e.intOf(1)),
                        match(
                                e,
                                e.fld(e.v("strnum"), "strx"),
                                TList.of(
                                        arm(e, "strtag", e.mb.set(e.v("seen"), e.v("y"))),
                                        arm(e, "numtag", untaken(e)),
                                        arm(e, "wordtag", untaken(e))),
                                Opt.none()),
                        match(
                                e,
                                e.fld(e.v("strnum"), "num7"),
                                TList.of(arm(
                                        e, "numtag", e.mb.set(e.v("count"), e.mb.operatorAdd(e.v("count"), e.v("y"))))),
                                Opt.some(untaken(e))),
                        logged(e, e.v("seen")),
                        logged(e, e.toStr(e.v("count")))));
        assertIterableEquals(TList.of("x", "8"), messages, () -> "got logs=" + messages);
    }

    @Test
    public void test00040TakenCaseErrorsStillFire() {
        var e = new TestMbShorthand();
        assertTrue(fails(
                e,
                TList.of(
                        strnum(e),
                        match(
                                e,
                                e.fld(e.v("strnum"), "num7"),
                                TList.of(
                                        arm(e, "strtag", logged(e, e.v("y"))),
                                        arm(e, "numtag", untaken(e)),
                                        arm(e, "wordtag", logged(e, e.v("y")))),
                                Opt.none()))));
    }

    @Test
    public void test00100NonExhaustiveFails() {
        var e = new TestMbShorthand();
        assertTrue(fails(
                e,
                TList.of(
                        strnum(e),
                        match(
                                e,
                                e.fld(e.v("strnum"), "num7"),
                                TList.of(arm(e, "numtag", logged(e, e.toStr(e.v("y"))))),
                                Opt.none()))));
    }

    @Test
    public void test00110ExhaustiveWithFallbackFails() {
        var e = new TestMbShorthand();
        assertTrue(fails(
                e,
                TList.of(
                        strnum(e),
                        match(
                                e,
                                e.fld(e.v("strnum"), "num7"),
                                TList.of(
                                        arm(e, "strtag", logged(e, e.v("y"))),
                                        arm(e, "numtag", logged(e, e.toStr(e.v("y")))),
                                        arm(e, "wordtag", logged(e, e.v("y")))),
                                Opt.some(logged(e, e.s("fallback")))))));
    }

    @Test
    public void test00120UnknownTagFails() {
        var e = new TestMbShorthand();
        assertTrue(fails(
                e,
                TList.of(
                        strnum(e),
                        match(
                                e,
                                e.fld(e.v("strnum"), "num7"),
                                TList.of(
                                        arm(e, "numtag", logged(e, e.toStr(e.v("y")))), arm(e, "othertag", untaken(e))),
                                Opt.some(logged(e, e.s("fallback")))))));
    }
}
