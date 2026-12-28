package compilerxyz.main.tests;

import static compilerxyz.main.tests.T0130DropThrowTest.compileOk;
import static compilerxyz.main.tests.T0130DropThrowTest.messages;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;

import compilerxyz.main.syntax.SourceModule;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import org.junit.jupiter.api.Test;

public final class T0304ConstObjectCodeCastTest {
    @Test
    public void test00000ConstTypeWithCodeCastsToTheTypeInterface() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var modules = new TMap<String, SourceModule>();
        modules.put(
                "main",
                new SourceModule.V1(TList.of(
                        e.let("t", mb.as(e.seq(e.call(mb.log(), e.s("side")), e.ret(mb.typesString())), mb.evalType())),
                        e.call(mb.log(), e.s("after")))));
        var messages = messages(compileOk(modules));
        assertIterableEquals(TList.of("side", "after"), messages, () -> "got logs=" + messages);
    }
}
