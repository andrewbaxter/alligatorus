package compilerxyz.main.tests;

import static compilerxyz.main.tests.T0130DropThrowTest.compileOk;
import static compilerxyz.main.tests.T0130DropThrowTest.dynTrue;
import static compilerxyz.main.tests.T0130DropThrowTest.messages;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;

import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import org.junit.jupiter.api.Test;

public final class T0234RootMethodSplitTest {
    private static final int MANY = 2500;

    private static TList<String> run(TList<SourceExpr> body) {
        var modules = new TMap<String, SourceModule>();
        modules.put("main", new SourceModule.V1(body));
        return messages(compileOk(modules));
    }

    private static SourceExpr log(TestMb mb, SourceExpr text) {
        return mb.call(mb.log(), text);
    }

    private static SourceExpr dynLong(TestMb mb, int value) {
        return mb.as(mb.num(value), mb.typesLong());
    }

    private static TList<SourceExpr> manyLogs(TestMbShorthand e, String prefix) {
        var out = new TList<SourceExpr>();
        for (int i = 0; i < MANY; i++) {
            out.add(log(e.mb, e.cat(e.dstr(prefix), e.toStr(dynLong(e.mb, i)))));
        }
        return out;
    }

    private static TList<String> expectedLogs(String prefix) {
        var out = new TList<String>();
        for (int i = 0; i < MANY; i++) out.add(prefix + i);
        return out;
    }

    @Test
    public void test00000StraightLineBodyAcrossChunks() {
        var e = new TestMbShorthand();
        var body = new TList<SourceExpr>();
        body.add(e.mb.bind("x", dynLong(e.mb, 7)));
        body.addAll(manyLogs(e, "l"));
        body.add(log(e.mb, e.toStr(e.v("x"))));
        var expected = expectedLogs("l");
        expected.add("7");
        assertIterableEquals(expected, run(body));
    }

    @Test
    public void test00100LoopBodyLargerThanAChunk() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var inner = new TList<SourceExpr>();
        inner.add(log(mb, e.cat(e.dstr("it"), e.toStr(e.v("i")))));
        inner.addAll(manyLogs(e, "b"));
        var body = TList.of(
                e.foreach(e.listNew(mb.typesLong(), dynLong(mb, 1), dynLong(mb, 2)), "i", mb.seq(inner)),
                log(mb, e.dstr("done")));
        var expected = new TList<String>();
        for (var i : TList.of("1", "2")) {
            expected.add("it" + i);
            expected.addAll(expectedLogs("b"));
        }
        expected.add("done");
        assertIterableEquals(expected, run(body));
    }

    @Test
    public void test00200ThrowAcrossChunksCaughtInAnother() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var tried = new TList<SourceExpr>();
        tried.addAll(manyLogs(e, "t"));
        tried.add(mb.throw_(e.cat(e.dstr("boom"), e.toStr(dynLong(mb, 1)))));
        var handler = new TList<SourceExpr>();
        handler.add(log(mb, mb.scopeUse("err")));
        handler.addAll(manyLogs(e, "h"));
        var body = TList.of(
                mb.tryCatchFinally(
                        mb.seq(tried),
                        Opt.some(new TestMb.Catch("err", mb.typesString(), mb.seq(handler))),
                        Opt.none()),
                log(mb, e.dstr("after")));
        var expected = expectedLogs("t");
        expected.add("boom1");
        expected.addAll(expectedLogs("h"));
        expected.add("after");
        assertIterableEquals(expected, run(body));
    }

    @Test
    public void test00300EarlyReturnThenLargeTail() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var body = new TList<SourceExpr>();
        body.add(mb.labeled(
                "m", mb.seqOf(e.ifOnly(dynTrue(mb), mb.seqOf(log(mb, e.dstr("early")), mb.returnLabel("m"))))));
        body.add(e.ifElse(dynTrue(mb), mb.seq(manyLogs(e, "a")), log(mb, e.dstr("never"))));
        body.addAll(manyLogs(e, "z"));
        var expected = new TList<String>();
        expected.add("early");
        expected.addAll(expectedLogs("a"));
        expected.addAll(expectedLogs("z"));
        assertIterableEquals(expected, run(body));
    }

    @Test
    public void test00400WideTupleLiteral() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var elements = new TList<SourceExpr>();
        for (int i = 0; i < 12000; i++) elements.add(dynLong(mb, i));
        var body = TList.of(
                mb.bind("t", mb.tuple(elements)),
                log(mb, e.toStr(mb.field(e.v("t"), mb.num(0)))),
                log(mb, e.toStr(mb.field(e.v("t"), mb.num(11999)))));
        var logs = run(body);
        assertEquals(TList.of("0", "11999").toString(), logs.toString());
    }
}
