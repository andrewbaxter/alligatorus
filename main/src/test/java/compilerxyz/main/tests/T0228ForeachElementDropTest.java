package compilerxyz.main.tests;

import static compilerxyz.main.tests.T0130DropThrowTest.makeCanaryInstance;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;

import compilerxyz.main.syntax.SourceModule;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import org.junit.jupiter.api.Test;

public final class T0228ForeachElementDropTest {
    @Test
    public void test00000ForeachElementDropsAtIterationEnd() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var modules = new TMap<String, SourceModule>();
        modules.put(
                "main",
                new SourceModule.V1(TList.of(
                        e.let("canary", e.lower(makeCanaryInstance(mb, "Canary", "dropped"))),
                        e.let(
                                "xs",
                                e.listNew(
                                        e.v("canary"),
                                        mb.as(mb.as(e.s("a"), mb.typesString()), e.v("canary")),
                                        mb.as(mb.as(e.s("b"), mb.typesString()), e.v("canary")))),
                        e.foreach(e.v("xs"), "x", e.call(mb.log(), e.s("in"))),
                        e.call(mb.log(), e.s("after")))));
        var res = T0130DropThrowTest.compileOk(modules);
        var messages = new TList<String>();
        for (var l : res.logs()) messages.add(l.message());
        assertIterableEquals(TList.of("in", "in", "after", "dropped", "dropped"), messages);
    }
}
