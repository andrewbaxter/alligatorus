package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertTrue;

import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import org.junit.jupiter.api.Test;

public final class T0226DeclaredExceptionTest {

    private static TList<SourceExpr> constFuncModule(TestMbShorthand e, SourceExpr body, SourceExpr exceptionType) {
        return TList.of(
                e.let(
                        "f",
                        e.lower(e.seq(
                                e.let("d", e.define()),
                                e.let("f", e.callM(e.v("d"), "const_func", e.s("f"))),
                                e.callM(
                                        e.v("f"),
                                        "impl",
                                        e.rec(
                                                e.p("impl_body", e.stage(body)),
                                                e.p("exception_type", exceptionType),
                                                e.p("description", e.optNone(e.mb.typesString())))),
                                e.finish(e.v("d")),
                                e.ret(e.fld(e.v("f"), "func"))))),
                e.call(e.mb.log(), e.call(e.v("f"), e.s("x"))));
    }

    private static String failure(TList<SourceExpr> exprs) {
        var modules = new TMap<String, SourceModule>();
        modules.put("main", new SourceModule.V1(exprs));
        var res = Helpers.compile(Helpers.newGx(modules), new SourceSpecAbsolute.Virtual("main"));
        assertTrue(
                switch (res) {
                    case Result.Err<?, ?> ignored -> true;
                    case Result.Ok<?, ?> ignored -> false;
                },
                () -> "compile must fail: " + res);
        return res.toString();
    }

    private static SourceExpr throwingBody(TestMbShorthand e) {
        return e.ifElse(
                e.fld(e.call(e.fld(e.v("arg"), "argument", "value"), e.tup()), "is_some"),
                e.mb.throw_(e.s("boom")),
                e.eresultOk(e.mb.typesCve(), e.fld(e.v("arg"), "argument")));
    }

    @Test
    public void test00000ConstFuncThrowsItsDeclaredType() {
        var e = new TestMbShorthand();
        var res = failure(constFuncModule(e, throwingBody(e), e.mb.optSomeType(e.mb.typesString())));
        assertTrue(res.contains("uncaught throw: boom"), () -> "the const function's throw escapes its call: " + res);
    }

    @Test
    public void test00010ConstFuncWithoutExceptionTypeCannotThrow() {
        var e = new TestMbShorthand();
        var res = failure(constFuncModule(e, throwingBody(e), e.mb.optNoneType()));
        assertTrue(res.contains("throw not allowed"), () -> "an undeclared throw in a const function body: " + res);
    }

    @Test
    public void test00020ModuleThrowsOnlyCompileErrors() {
        var e = new TestMbShorthand();
        failure(TList.of(e.mb.throw_(e.s("boom"))));
    }

    @Test
    public void test00030ModuleThrowIsItsCompileErrors() {
        var e = new TestMbShorthand();
        var failed = e.eresultErr(
                e.mb.typesIntBox(),
                e.call(e.mb.builtin("eval", "expr_loc"), e.stage(e.mb.num(0))),
                e.s("module-thrown"));
        var res = failure(TList.of(e.mb.matchOf(
                failed,
                e.s("__x"),
                TList.of(
                        new TestMb.Branch(e.s("ok"), e.seq()), new TestMb.Branch(e.s("errs"), e.mb.throw_(e.v("__x")))),
                Opt.none())));
        assertTrue(res.contains("module-thrown"), () -> "the module's thrown errors are its compile errors: " + res);
    }
}
