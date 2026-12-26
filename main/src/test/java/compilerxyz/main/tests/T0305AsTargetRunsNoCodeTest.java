package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertTrue;

import compilerxyz.main.syntax.SourceModule;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import org.junit.jupiter.api.Test;

public final class T0305AsTargetRunsNoCodeTest {
    @Test
    public void test00000TargetWithRuntimeCodeRefused() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var modules = new TMap<String, SourceModule>();
        modules.put(
                "main",
                new SourceModule.V1(TList.of(
                        e.let(
                                "x",
                                mb.as(e.dstr("value"), e.seq(e.call(mb.log(), e.s("boom")), e.ret(mb.typesString())))),
                        e.call(mb.log(), e.s("after")))));
        var res = Helpers.compile(Helpers.newGx(modules), new SourceSpecAbsolute.Virtual("main"));
        assertTrue(res.resultIsErr(), () -> "expected a compile error, got: " + res);
        assertTrue(
                res.toString().contains("As: the target type is a constant; it runs no code"),
                () -> "expected the as-target error, got: " + res);
    }
}
