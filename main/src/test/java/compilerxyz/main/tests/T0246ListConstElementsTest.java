package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import compilerxyz.main.langhelp.Compile;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import org.junit.jupiter.api.Test;

public final class T0246ListConstElementsTest {
    private static final String ROOT = "compilerxyz.main.eval.gen.EvalRoot$0";
    private static final String CONST_ARRAY = "LDC constArray";
    private static final String ADD = "ListStoreInt.add";
    private static final int COUNT = 300;

    private static Compile.CompileResult compile(TestMbShorthand e, TList<SourceExpr> body) {
        var modules = new TMap<String, SourceModule>();
        modules.put("main", new SourceModule.V1(body));
        return Helpers.compileCaptured(modules);
    }

    @Test
    public void test00000ManyConstantElementsEncodeAsAConstantArray() {
        var e = new TestMbShorthand();
        var elements = new TList<SourceExpr>(COUNT);
        for (int i = 0; i < COUNT; i++) elements.add(e.intOf(i * 3));
        var ok = compile(
                e,
                TList.of(
                        e.let("l", e.listNew(e.mb.typesInt(), elements.toArray(SourceExpr[]::new))),
                        e.call(e.mb.log(), e.toStr(e.fld(e.v("l"), "len"))),
                        e.call(e.mb.log(), e.toStr(e.callM(e.v("l"), "get", e.intOf(COUNT - 1))))));
        assertIterableEquals(TList.of(Integer.toString(COUNT), Integer.toString((COUNT - 1) * 3)), messages(ok));
        var listing = Helpers.disassembled(ok, ROOT);
        assertTrue(listing.contains(CONST_ARRAY), listing);
        assertFalse(listing.contains(ADD), listing);
    }

    @Test
    public void test00010MixedConstantAndRuntimeElementsAddOneByOne() {
        var e = new TestMbShorthand();
        var ok = compile(
                e,
                TList.of(
                        e.let("x", e.mb.as(e.n(5), e.mb.typesInt())),
                        e.let("l", e.listNew(e.mb.typesInt(), e.intOf(1), e.v("x"), e.intOf(2))),
                        e.call(e.mb.log(), e.toStr(e.callM(e.v("l"), "get", e.intOf(1))))));
        assertIterableEquals(TList.of("5"), messages(ok));
        var listing = Helpers.disassembled(ok, ROOT);
        assertFalse(listing.contains(CONST_ARRAY), listing);
        assertTrue(listing.contains(ADD), listing);
    }

    private static TList<String> messages(Compile.CompileResult res) {
        var out = new TList<String>(res.logs().size());
        for (var l : res.logs()) out.add(l.message());
        return out;
    }
}
