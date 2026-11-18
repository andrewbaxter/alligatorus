package compilerxyz.main.tests;

import static compilerxyz.main.tests.T0130DropThrowTest.makeCanaryInstance;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;

import compilerxyz.main.syntax.SourceModule;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import org.junit.jupiter.api.Test;

public final class T0229CatchPayloadDropTest {
    @Test
    public void test00000CatchPayloadDropsAtCatchEnd() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var modules = new TMap<String, SourceModule>();
        modules.put(
                "main",
                new SourceModule.V1(TList.of(
                        e.let("canary", e.lower(makeCanaryInstance(mb, "Canary", "dropped"))),
                        mb.tryCatchFinally(
                                mb.throw_(mb.as(mb.as(e.s("x"), mb.typesString()), e.v("canary"))),
                                Opt.some(new TestMb.Catch("p", e.v("canary"), e.call(mb.log(), e.s("caught")))),
                                Opt.none()),
                        e.call(mb.log(), e.s("after")))));
        var res = T0130DropThrowTest.compileOk(modules);
        var messages = new TList<String>();
        for (var l : res.logs()) messages.add(l.message());
        assertIterableEquals(TList.of("caught", "dropped", "after"), messages);
    }

    @Test
    public void test00010CatchPayloadOfSourceBinding() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var modules = new TMap<String, SourceModule>();
        modules.put(
                "main",
                new SourceModule.V1(TList.of(
                        e.let("canary", e.lower(makeCanaryInstance(mb, "Canary", "dropped", e.v("outer")))),
                        mb.tryCatchFinally(
                                mb.throw_(mb.as(mb.as(e.s("x"), mb.typesString()), e.v("canary"))),
                                Opt.some(new TestMb.Catch("p", e.v("canary"), e.call(mb.log(), e.s("caught")))),
                                Opt.none()),
                        e.call(mb.log(), e.s("after")))));
        var res = T0130DropThrowTest.compileOk(modules);
        var messages = new TList<String>();
        for (var l : res.logs()) messages.add(l.message());
        assertIterableEquals(TList.of("caught", "dropped", "after"), messages);
    }
}
