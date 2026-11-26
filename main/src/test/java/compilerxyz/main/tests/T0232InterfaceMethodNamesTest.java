package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertIterableEquals;

import compilerxyz.main.langhelp.Compile;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import org.junit.jupiter.api.Test;

public final class T0232InterfaceMethodNamesTest {
    @Test
    public void test00100ImportedObjectImplementsTwoInterfacesOfOneShape() {
        var e = new TestMbShorthand();
        var stmts = new TList<SourceExpr>();
        stmts.add(e.let("d", e.define()));
        for (var n : new String[] {"ia", "ib"}) {
            stmts.add(e.let(n, e.callM0(e.v("d"), "interface")));
            stmts.add(e.interfaceImpl(e.v(n)));
            for (var m : new String[] {"x", "y"}) {
                stmts.add(e.callM(
                        e.v(n),
                        "func",
                        e.rec(
                                e.p("name", e.s(n + m)),
                                e.p("arg", e.tup()),
                                e.p("ret", e.retSome(e.mb.typesInt())),
                                e.p("exception_type", e.mb.optNoneType()))));
            }
        }
        stmts.add(e.let("o", e.defObject(e.v("d"), "o")));
        stmts.add(e.objectImpl(e.v("o"), e.mb.typesInt()));
        stmts.add(e.implInterface(e.v("o"), e.fld(e.v("ia"), "type"), e.p("iax", e.intOf(1)), e.p("iay", e.intOf(2))));
        stmts.add(e.implInterface(e.v("o"), e.fld(e.v("ib"), "type"), e.p("ibx", e.intOf(3)), e.p("iby", e.intOf(4))));
        stmts.add(e.finish(e.v("d")));
        stmts.add(e.ret(e.rec(
                e.p("make", e.fld(e.v("o"), "new")),
                e.p("ia", e.fld(e.v("ia"), "type")),
                e.p("ib", e.fld(e.v("ib"), "type")))));
        var lib = e.lower(e.mb.seq(stmts));
        var main = e.seq(
                e.let("lib", e.mb.importExpr(e.s("lib"))),
                e.let("c", e.call(e.fld(e.v("lib"), "make"), e.intOf(7))),
                e.call(e.mb.log(), e.toStr(e.call(e.fld(e.v("lib"), "ia", "iax"), e.tup(e.v("c"))))),
                e.call(e.mb.log(), e.toStr(e.call(e.fld(e.v("lib"), "ia", "iay"), e.tup(e.v("c"))))),
                e.call(e.mb.log(), e.toStr(e.call(e.fld(e.v("lib"), "ib", "ibx"), e.tup(e.v("c"))))),
                e.call(e.mb.log(), e.toStr(e.call(e.fld(e.v("lib"), "ib", "iby"), e.tup(e.v("c"))))));
        var modules = new TMap<String, SourceModule>();
        modules.put("main", new SourceModule.V1(TList.of(main)));
        modules.put("lib", new SourceModule.V1(TList.of(e.ret(lib))));
        var res = Helpers.compile(Helpers.newGx(modules), new SourceSpecAbsolute.Virtual("main"));
        Result.Ok<Compile.CompileResult, ?> ok;
        switch (res) {
            case Result.Ok<Compile.CompileResult, ?> result -> ok = result;
            case Result.Err<Compile.CompileResult, ?> result -> throw new AssertionError("compile failed: " + res);
        }
        var out = new TList<String>();
        for (var log : ok.value().logs()) out.add(log.message());
        assertIterableEquals(TList.of("1", "2", "3", "4"), out);
    }
}
