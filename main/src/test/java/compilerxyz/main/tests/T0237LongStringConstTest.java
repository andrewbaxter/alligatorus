package compilerxyz.main.tests;

import static compilerxyz.main.tests.T0130DropThrowTest.compileOk;
import static compilerxyz.main.tests.T0130DropThrowTest.messages;
import static org.junit.jupiter.api.Assertions.assertEquals;

import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import org.junit.jupiter.api.Test;

public final class T0237LongStringConstTest {
    private static final int UTF8_LIMIT = 65535;

    private static TList<String> runMain(TList<SourceExpr> body) {
        var modules = new TMap<String, SourceModule>();
        modules.put("main", new SourceModule.V1(body));
        return messages(compileOk(modules));
    }

    private static void assertLogged(String expected, TList<String> logs) {
        assertEquals(1, logs.size());
        assertEquals(expected.length(), logs.get(0).length());
        assertEquals(expected, logs.get(0));
    }

    private static void assertDynamicLog(String text) {
        var e = new TestMbShorthand();
        assertLogged(text, runMain(TList.of(e.mb.call(e.mb.log(), e.dstr(text)))));
    }

    @Test
    public void test00100AsciiOverLimit() {
        var text = new StringBuilder();
        for (int i = 0; text.length() < 70000; i++) text.append(i % 10);
        assertDynamicLog(text.toString());
    }

    @Test
    public void test00110AsciiExactlyAtLimit() {
        assertDynamicLog("q".repeat(UTF8_LIMIT));
    }

    @Test
    public void test00120AsciiOneOverLimit() {
        assertDynamicLog("q".repeat(UTF8_LIMIT + 1));
    }

    @Test
    public void test00130SeveralChunks() {
        assertDynamicLog("abcdefghij".repeat(3 * UTF8_LIMIT / 10 + 7));
    }

    @Test
    public void test00200TwoByteCharStraddlesChunkBoundary() {
        assertDynamicLog("a".repeat(UTF8_LIMIT - 1) + "é" + "b".repeat(10));
    }

    @Test
    public void test00210ThreeByteCharStraddlesChunkBoundary() {
        assertDynamicLog("a".repeat(UTF8_LIMIT - 2) + "€" + "b".repeat(10));
    }

    @Test
    public void test00220NulCharStraddlesChunkBoundary() {
        assertDynamicLog("a".repeat(UTF8_LIMIT - 1) + "\u0000" + "b".repeat(10));
    }

    @Test
    public void test00230ThreeByteCharsOnly() {
        assertDynamicLog("中文".repeat(40000));
    }

    @Test
    public void test00300SupplementaryPairStraddlesChunkBoundary() {
        assertDynamicLog("a".repeat(UTF8_LIMIT - 3) + "😀" + "b".repeat(10));
    }

    @Test
    public void test00310SupplementaryCharsOnly() {
        assertDynamicLog("😀".repeat(30000));
    }

    @Test
    public void test00400ConstKeepsValueWhenLogged() {
        var e = new TestMbShorthand();
        var text = "k".repeat(70000);
        assertLogged(text, runMain(TList.of(e.mb.call(e.mb.log(), e.s(text)))));
    }

    @Test
    public void test00500LiftedFromDynamicStage() {
        var e = new TestMbShorthand();
        var text = "x".repeat(40000) + "€" + "y".repeat(40000);
        var body = TList.of(
                e.mb.bind("lifted", e.lower(e.dstr(text))),
                e.mb.call(e.mb.log(), e.v("lifted")),
                e.mb.call(e.mb.log(), e.mb.as(e.v("lifted"), e.mb.typesString())));
        var logs = runMain(body);
        assertEquals(2, logs.size());
        assertEquals(text, logs.get(0));
        assertEquals(text, logs.get(1));
    }

    @Test
    public void test00600ExportedAndImported() {
        var e = new TestMbShorthand();
        var text = "é".repeat(20000) + "😀".repeat(20000) + "z".repeat(30000);
        var modules = new TMap<String, SourceModule>();
        modules.put("other", new SourceModule.V1(TList.of(e.mb.return_(e.lower(e.dstr(text))))));
        modules.put(
                "main",
                new SourceModule.V1(TList.of(
                        e.mb.bind("imported", e.mb.importExpr(e.s("other"))),
                        e.mb.call(e.mb.log(), e.v("imported")),
                        e.mb.call(e.mb.log(), e.mb.as(e.v("imported"), e.mb.typesString())))));
        var logs = messages(compileOk(modules));
        assertEquals(2, logs.size());
        assertEquals(text, logs.get(0));
        assertEquals(text, logs.get(1));
    }
}
