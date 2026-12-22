package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertIterableEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import compilerxyz.main.langhelp.Compile;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import org.junit.jupiter.api.Test;

public final class T0256MethodThrowTest {
    private static SourceExpr checkBody(TestMbShorthand e) {
        return e.ifElse(
                e.mb.operatorGt(e.v("inner"), e.fld(e.v("arg"), "limit")),
                e.mb.throw_(e.cat(e.s("over "), e.toStr(e.v("inner")))),
                e.cat(e.s("ok "), e.toStr(e.v("inner"))));
    }

    private static SourceExpr ifaceLib(TestMbShorthand e, SourceExpr exceptionType) {
        return e.lower(e.seq(
                e.let("d", e.define()),
                e.let("iface", e.callM0(e.v("d"), "interface")),
                e.interfaceImpl(e.v("iface")),
                e.callM(
                        e.v("iface"),
                        "func",
                        e.rec(
                                e.p("name", e.s("check")),
                                e.p("arg", e.rec(e.p("limit", e.mb.typesInt()))),
                                e.p("ret", e.retSome(e.mb.typesString())),
                                e.p("exception_type", exceptionType))),
                e.let("counter", e.defObject(e.v("d"), "counter")),
                e.objectImpl(e.v("counter"), e.mb.typesInt()),
                e.implInterface(e.v("counter"), e.fld(e.v("iface"), "type"), e.p("check", checkBody(e))),
                e.finish(e.v("d")),
                e.ret(e.rec(e.p("make", e.fld(e.v("counter"), "new")), e.p("iface_t", e.fld(e.v("iface"), "type"))))));
    }

    private static SourceExpr logCaught(TestMbShorthand e, SourceExpr call) {
        return e.mb.tryCatchFinally(
                e.call(e.mb.log(), call),
                Opt.some(
                        new TestMb.Catch("p", e.mb.typesString(), e.call(e.mb.log(), e.cat(e.s("caught "), e.v("p"))))),
                Opt.none());
    }

    private static TList<SourceExpr> useIface(TestMbShorthand e, SourceExpr lib) {
        return TList.of(
                e.let("lib", lib),
                e.let("c", e.call(e.fld(e.v("lib"), "make"), e.intOf(7))),
                logCaught(
                        e,
                        e.call(
                                e.fld(e.v("lib"), "iface_t", "check"),
                                e.rec(e.p("self", e.v("c")), e.p("limit", e.intOf(10))))),
                logCaught(e, e.pipe(e.v("c"), e.fld(e.v("lib"), "iface_t", "check"), e.rec(e.p("limit", e.intOf(3))))));
    }

    private static TList<String> compileLogs(TMap<String, SourceModule> modules) {
        var res = Helpers.compile(Helpers.newGx(modules), new SourceSpecAbsolute.Virtual("main"));
        Compile.CompileResult ok;
        switch (res) {
            case Result.Ok<Compile.CompileResult, ?> result -> ok = result.value();
            case Result.Err<Compile.CompileResult, ?> result -> throw new AssertionError("compile failed: " + res);
        }
        var out = new TList<String>();
        for (var l : ok.logs()) out.add(l.message());
        return out;
    }

    @Test
    public void test00000InterfaceMethodThrows() {
        var e = new TestMbShorthand();
        var modules = new TMap<String, SourceModule>();
        modules.put("main", new SourceModule.V1(useIface(e, ifaceLib(e, e.mb.optSomeType(e.mb.typesString())))));
        assertIterableEquals(TList.of("ok 7", "caught over 7"), compileLogs(modules));
    }

    @Test
    public void test00100InterfaceMethodThrowsAcrossModules() {
        var e = new TestMbShorthand();
        var modules = new TMap<String, SourceModule>();
        modules.put("lib", new SourceModule.V1(TList.of(e.ret(ifaceLib(e, e.mb.optSomeType(e.mb.typesString()))))));
        modules.put("main", new SourceModule.V1(useIface(e, e.mb.importExpr(e.s("lib")))));
        assertIterableEquals(TList.of("ok 7", "caught over 7"), compileLogs(modules));
    }

    @Test
    public void test00200ObjectMethodThrows() {
        var e = new TestMbShorthand();
        var modules = new TMap<String, SourceModule>();
        modules.put(
                "main",
                new SourceModule.V1(TList.of(
                        e.let(
                                "lib",
                                e.lower(e.seq(
                                        e.let("d", e.define()),
                                        e.let("counter", e.defObject(e.v("d"), "counter")),
                                        e.objectImpl(e.v("counter"), e.mb.typesInt()),
                                        e.methodImpl(
                                                e.v("counter"),
                                                "check",
                                                e.rec(e.p("limit", e.mb.typesInt())),
                                                e.retSome(e.mb.typesString()),
                                                e.mb.optSomeType(e.mb.typesString()),
                                                e.stage(checkBody(e))),
                                        e.finish(e.v("d")),
                                        e.ret(e.rec(e.p("make", e.fld(e.v("counter"), "new"))))))),
                        e.let("c", e.call(e.fld(e.v("lib"), "make"), e.intOf(7))),
                        logCaught(e, e.call(e.fld(e.v("c"), "check"), e.rec(e.p("limit", e.intOf(10))))),
                        logCaught(e, e.call(e.fld(e.v("c"), "check"), e.rec(e.p("limit", e.intOf(3))))))));
        assertIterableEquals(TList.of("ok 7", "caught over 7"), compileLogs(modules));
    }

    @Test
    public void test00300InterfaceMethodWithoutExceptionTypeCannotThrow() {
        var e = new TestMbShorthand();
        var modules = new TMap<String, SourceModule>();
        modules.put("main", new SourceModule.V1(useIface(e, ifaceLib(e, e.mb.optNoneType()))));
        var res = Helpers.compile(Helpers.newGx(modules), new SourceSpecAbsolute.Virtual("main"));
        switch (res) {
            case Result.Ok<Compile.CompileResult, ?> result -> throw new AssertionError("expected a compile error");
            case Result.Err<Compile.CompileResult, ?> result -> {
                var text = result.error().toString();
                assertTrue(text.contains("exception type"), text);
            }
        }
    }
}
