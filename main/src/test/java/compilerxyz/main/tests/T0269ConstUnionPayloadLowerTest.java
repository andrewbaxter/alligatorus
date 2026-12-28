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

public final class T0269ConstUnionPayloadLowerTest {
    private static final TList<String> FORWARDED = TList.of(
            "initial_bind",
            "cast_exception",
            "exc_cleanup",
            "guarded",
            "calls_unwind",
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
            "match");

    private static TList<String> run(TestMbShorthand e, SourceExpr body) {
        var arg = e.v("arg");
        var loc = e.fld(arg, "loc");
        var reinterpret = e.mb.reinterpret();
        var emptied = e.mb.matchOf(
                e.call(reinterpret, e.tup(loc, e.fld(e.v("constant"), "data"), e.mb.builtin("types", "lower_empty"))),
                e.s("marker"),
                TList.of(
                        new TestMb.Branch(
                                e.s("ok"), e.call(e.evalBuiltin("value_empty"), e.fld(e.v("marker"), "type"))),
                        new TestMb.Branch(e.s("errs"), e.fld(arg, "value")),
                        new TestMb.Branch(e.s("mixed"), e.fld(arg, "value"))),
                Opt.none());
        var lowered = e.mb.matchOf(
                e.call(reinterpret, e.tup(loc, e.fld(arg, "value"), e.mb.builtin("types", "value_object_const"))),
                e.s("constant"),
                TList.of(
                        new TestMb.Branch(e.s("ok"), emptied),
                        new TestMb.Branch(e.s("errs"), e.fld(arg, "value")),
                        new TestMb.Branch(e.s("mixed"), e.fld(arg, "value"))),
                Opt.none());
        var hooks = new TList<TestMbShorthand.P>();
        for (var name : FORWARDED) {
            hooks.add(e.p(name, e.pipe(e.fld(e.v("inner"), "base"), e.fld(e.mb.evalTarget(), name), arg)));
        }
        hooks.add(e.p(
                "lower",
                e.eresultOk(
                        e.mb.typesCodeValue(),
                        e.call(
                                e.mb.evalCodeValue(),
                                e.rec(e.p("code", e.call(e.evalBuiltin("code_none"), loc)), e.p("value", lowered))))));
        var xx = e.fld(arg, "xx");
        var implBody = e.mb.labeled(
                "m",
                e.seq(
                        e.let(
                                "opt",
                                e.callM(
                                        e.lowerV("fns"),
                                        "some",
                                        e.rec(e.p("f", e.call(e.evalBuiltin("lower_empty"), e.lowerV("g_type")))))),
                        e.let(
                                "target",
                                e.call(e.lower(e.fld(e.v("wrap"), "new")), e.rec(e.p("base", e.fld(xx, "target"))))),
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
                                        e.rec(
                                                e.p("xx", e.v("context")),
                                                e.p("loc", loc),
                                                e.p("staged", e.stage(body)))))));
        var lib = e.lower(e.seq(
                e.let("d", e.define()),
                e.let("g", e.defFunc(e.v("d"), "g")),
                e.funcImpl(
                        e.v("g"),
                        e.mb.typesString(),
                        e.retSome(e.mb.typesString()),
                        e.mb.optNoneType(),
                        e.stage(e.cat(arg, e.dstr("!")))),
                e.let("g_type", e.callM0(e.v("g"), "func_type")),
                e.let("fns", e.call(e.mb.typesOption(), e.rec(e.p("f", e.mb.evalValue())))),
                e.let("wrap", e.defObject(e.v("d"), "wrap target")),
                e.objectImpl(e.v("wrap"), e.rec(e.p("base", e.mb.evalTarget()))),
                e.implInterface(e.v("wrap"), e.mb.evalTarget(), hooks.toArray(TestMbShorthand.P[]::new)),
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
        var modules = new TMap<String, SourceModule>();
        modules.put("lib", new SourceModule.V1(TList.of(e.ret(lib))));
        modules.put(
                "main",
                new SourceModule.V1(TList.of(
                        e.let("lib", e.mb.importExpr(e.s("lib"))),
                        e.call(e.mb.log(), e.callM(e.v("lib"), "run", e.tup())))));
        return messages(compileOk(modules));
    }

    @Test
    public void test00000MatchElementIsLoweredByTheStageTarget() {
        var e = new TestMbShorthand();
        var body = e.matchOf(
                e.lowerV("opt"),
                "fns",
                e.p("some", e.call(e.fld(e.v("fns"), "f"), e.dstr("match"))),
                e.p("none", e.dstr("none")));
        var messages = run(e, body);
        assertIterableEquals(TList.of("match!"), messages, () -> "got logs=" + messages);
    }

    @Test
    public void test00100ValueOfConstantSomeIsLoweredByTheStageTarget() {
        var e = new TestMbShorthand();
        var body = e.call(e.fld(e.lowerV("opt"), "value", "f"), e.dstr("value"));
        var messages = run(e, body);
        assertIterableEquals(TList.of("value!"), messages, () -> "got logs=" + messages);
    }
}
