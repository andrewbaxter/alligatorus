package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertTrue;

import compilerxyz.main.langhelp.Compile;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import org.junit.jupiter.api.Test;

public final class T0284InterfaceRefCastTest {
    @Test
    public void test00000ConstNonInterfaceTypeIsACompileError() {
        var e = new TestMbShorthand();
        var methods = e.call(
                e.fld(e.call(e.mb.typesMap(), e.mb.tupleOf(e.mb.typesConstkey(), e.mb.typesExpr())), "new"), e.rec());
        var main = TList.of(
                e.let("d", e.define()),
                e.let("obj", e.defObject(e.v("d"), "holder")),
                e.objectImpl(e.v("obj"), e.mb.typesInt()),
                e.callM(e.v("obj"), "impl_interface", e.rec(e.p("iface_ref", e.mb.typesInt()), e.p("record", methods))),
                e.finish(e.v("d")),
                e.call(e.mb.log(), e.s("done")));
        var modules = new TMap<String, SourceModule>();
        modules.put("main", new SourceModule.V1(main));
        var gx = Helpers.newGx(modules);
        var res = Helpers.compile(gx, new SourceSpecAbsolute.Virtual("main"));
        switch (res) {
            case Result.Ok<Compile.CompileResult, ?> result -> throw new AssertionError("compiled: " + res);
            case Result.Err<Compile.CompileResult, ?> result ->
                assertTrue(
                        !result.error().toString().contains("uncaught"),
                        result.error().toString());
        }
    }
}
