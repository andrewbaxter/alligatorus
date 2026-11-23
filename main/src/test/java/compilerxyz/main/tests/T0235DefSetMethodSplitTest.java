package compilerxyz.main.tests;

import static compilerxyz.main.tests.T0130DropThrowTest.compileOk;
import static compilerxyz.main.tests.T0130DropThrowTest.messages;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;

import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import org.junit.jupiter.api.Test;

public final class T0235DefSetMethodSplitTest {
    private static final int MANY = 2500;

    private static TList<String> run(TList<SourceExpr> body) {
        var modules = new TMap<String, SourceModule>();
        modules.put("main", new SourceModule.V1(body));
        return messages(compileOk(modules));
    }

    private static SourceExpr log(TestMbShorthand e, SourceExpr text) {
        return e.mb.call(e.mb.log(), text);
    }

    private static SourceExpr dynLong(TestMbShorthand e, int value) {
        return e.mb.as(e.mb.num(value), e.mb.typesLong());
    }

    private static TList<SourceExpr> manyLogs(TestMbShorthand e, String prefix) {
        var out = new TList<SourceExpr>();
        for (int i = 0; i < MANY; i++) {
            out.add(log(e, e.cat(e.dstr(prefix), e.toStr(dynLong(e, i)))));
        }
        return out;
    }

    private static TList<String> expectedLogs(String prefix) {
        var out = new TList<String>();
        for (int i = 0; i < MANY; i++) out.add(prefix + i);
        return out;
    }

    private static SourceExpr func(TestMbShorthand e, SourceExpr arg, SourceExpr ret, SourceExpr stagedBody) {
        return e.lower(e.seq(
                e.let("d", e.define()),
                e.let("f", e.defFunc(e.v("d"), "f")),
                e.funcImpl(e.v("f"), arg, e.retSome(ret), e.mb.optNoneType(), stagedBody),
                e.finish(e.v("d")),
                e.ret(e.fld(e.v("f"), "func"))));
    }

    private static SourceExpr seqOf(
            TestMbShorthand e, TList<SourceExpr> head, TList<SourceExpr> middle, SourceExpr... tail) {
        var out = new TList<SourceExpr>();
        out.addAll(head);
        out.addAll(middle);
        out.addAll(TList.of(tail));
        return e.mb.seq(out);
    }

    @Test
    public void test00000FunctionArgAndLocalsLiveAcrossChunks() {
        var e = new TestMbShorthand();
        var body = new TList<SourceExpr>();
        body.add(e.let("a", e.cat(e.dstr("a-"), e.v("arg"))));
        body.add(e.let("d", e.mb.as(e.mb.num(1.5), e.typesDouble())));
        body.add(e.let("n", dynLong(e, 41)));
        body.addAll(manyLogs(e, "x"));
        body.add(log(e, e.v("a")));
        body.add(e.let("b", e.cat(e.v("a"), e.dstr("-b"))));
        body.addAll(manyLogs(e, "y"));
        body.add(e.ret(e.cat(
                e.v("b"),
                e.dstr("/"),
                e.v("arg"),
                e.dstr("/"),
                e.toStr(e.v("d")),
                e.dstr("/"),
                e.toStr(e.mb.operatorAdd(e.v("n"), dynLong(e, 1))))));
        var program = TList.of(
                e.let("f", func(e, e.mb.typesString(), e.mb.typesString(), e.stage(e.mb.seq(body)))),
                log(e, e.call(e.v("f"), e.dstr("one"))),
                log(e, e.call(e.v("f"), e.dstr("two"))));
        var expected = new TList<String>();
        for (var arg : TList.of("one", "two")) {
            expected.addAll(expectedLogs("x"));
            expected.add("a-" + arg);
            expected.addAll(expectedLogs("y"));
            expected.add("a-" + arg + "-b/" + arg + "/1.5/42");
        }
        assertIterableEquals(expected, run(program));
    }

    @Test
    public void test00100RecursionKeepsEachInvocationsState() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var body = seqOf(
                e,
                TList.of(e.let("x", e.cat(e.dstr("x"), e.toStr(e.v("arg"))))),
                manyLogs(e, "p"),
                e.let(
                        "inner",
                        e.ifElse(
                                mb.operatorGt(e.v("arg"), dynLong(e, 0)),
                                e.call(e.lower(e.fld(e.v("f"), "func")), mb.operatorSub(e.v("arg"), dynLong(e, 1))),
                                e.dstr("base"))),
                log(e, e.v("x")),
                e.ret(e.cat(e.v("x"), e.dstr("/"), e.v("inner"))));
        var program = TList.of(
                e.let("f", func(e, mb.typesLong(), mb.typesString(), e.stage(body))),
                log(e, e.call(e.v("f"), dynLong(e, 2))));
        var expected = new TList<String>();
        for (int i = 0; i < 3; i++) expected.addAll(expectedLogs("p"));
        expected.addAll(TList.of("x0", "x1", "x2", "x2/x1/x0/base"));
        assertIterableEquals(expected, run(program));
    }

    @Test
    public void test00200ThrowAcrossChunksCaughtInFunction() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var tried = new TList<SourceExpr>();
        tried.addAll(manyLogs(e, "t"));
        tried.add(mb.throw_(e.cat(e.dstr("boom-"), e.v("arg"))));
        var handler = new TList<SourceExpr>();
        handler.add(log(e, mb.scopeUse("err")));
        handler.addAll(manyLogs(e, "h"));
        var body = mb.seqOf(
                e.let("kept", e.cat(e.dstr("kept-"), e.v("arg"))),
                mb.tryCatchFinally(
                        mb.seq(tried),
                        Opt.some(new TestMb.Catch("err", mb.typesString(), mb.seq(handler))),
                        Opt.none()),
                e.ret(e.cat(e.dstr("after/"), e.v("kept"))));
        var program = TList.of(
                e.let("f", func(e, mb.typesString(), mb.typesString(), e.stage(body))),
                log(e, e.call(e.v("f"), e.dstr("q"))));
        var expected = expectedLogs("t");
        expected.add("boom-q");
        expected.addAll(expectedLogs("h"));
        expected.add("after/kept-q");
        assertIterableEquals(expected, run(program));
    }

    @Test
    public void test00300EarlyReturnBeforeLargeTail() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var body = seqOf(
                e,
                TList.of(
                        e.let("tag", e.cat(e.dstr("tag-"), e.v("arg"))),
                        e.ifOnly(
                                mb.operatorEq(e.v("arg"), e.dstr("early")),
                                e.ret(e.cat(e.dstr("returned-early/"), e.v("tag"))))),
                manyLogs(e, "a"),
                e.ret(e.cat(e.dstr("late/"), e.v("tag"))));
        var program = TList.of(
                e.let("f", func(e, mb.typesString(), mb.typesString(), e.stage(body))),
                log(e, e.call(e.v("f"), e.dstr("early"))),
                log(e, e.call(e.v("f"), e.dstr("z"))));
        var expected = new TList<String>();
        expected.add("returned-early/tag-early");
        expected.addAll(expectedLogs("a"));
        expected.add("late/tag-z");
        assertIterableEquals(expected, run(program));
    }

    @Test
    public void test00400ObjectMethodBodyAcrossChunks() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var methodBody = seqOf(
                e,
                TList.of(e.let("a", e.cat(e.v("arg"), e.dstr("!")))),
                manyLogs(e, "m"),
                e.push(e.fld(e.v("inner"), "out"), e.v("a")),
                e.ret(e.join(e.fld(e.v("inner"), "out"), ",")));
        var lib = e.lower(e.seq(
                e.let("d", e.define()),
                e.let("obj", e.defObject(e.v("d"), "holder")),
                e.objectImpl(e.v("obj"), e.rec(e.p("out", e.strListType()))),
                e.methodImpl(
                        e.v("obj"),
                        "big",
                        mb.typesString(),
                        e.retSome(mb.typesString()),
                        e.mb.optNoneType(),
                        e.stage(methodBody)),
                e.let("mk", e.defFunc(e.v("d"), "mk")),
                e.funcImpl(
                        e.v("mk"),
                        mb.tupleOf(),
                        e.retSome(e.fld(e.v("obj"), "type")),
                        mb.optNoneType(),
                        e.stage(e.call(
                                e.lower(e.fld(e.v("obj"), "new")),
                                e.rec(e.p("out", e.listNew(mb.typesString(), e.s("start"))))))),
                e.finish(e.v("d")),
                e.ret(e.fld(e.v("mk"), "func"))));
        var program = TList.of(
                e.let("mk", lib),
                e.let("o", e.call(e.v("mk"), e.tup())),
                log(e, e.callM(e.v("o"), "big", e.dstr("p"))),
                log(e, e.callM(e.v("o"), "big", e.dstr("q"))));
        var expected = new TList<String>();
        expected.addAll(expectedLogs("m"));
        expected.add("start,p!");
        expected.addAll(expectedLogs("m"));
        expected.add("start,p!,q!");
        assertIterableEquals(expected, run(program));
    }

    @Test
    public void test00500InterfaceImplBodyWithPrimitiveArgsAcrossChunks() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var implBody = seqOf(
                e,
                TList.of(e.let("scaled", mb.operatorMul(e.v("inner"), e.fld(e.v("arg"), "by")))),
                manyLogs(e, "i"),
                e.ret(e.cat(e.fld(e.v("arg"), "label"), e.s("="), e.toStr(e.v("scaled")))));
        var lib = e.lower(e.seq(
                e.let("d", e.define()),
                e.let("iface", e.callM0(e.v("d"), "interface")),
                e.interfaceImpl(e.v("iface")),
                e.callM(
                        e.v("iface"),
                        "func",
                        e.rec(
                                e.p("name", e.s("scale")),
                                e.p("arg", e.rec(e.p("by", mb.typesInt()), e.p("label", mb.typesString()))),
                                e.p("ret", e.retSome(mb.typesString())),
                                e.p("exception_type", e.mb.optNoneType()))),
                e.let("counter", e.defObject(e.v("d"), "counter")),
                e.objectImpl(e.v("counter"), mb.typesInt()),
                e.implInterface(e.v("counter"), e.fld(e.v("iface"), "type"), e.p("scale", implBody)),
                e.finish(e.v("d")),
                e.ret(e.rec(e.p("make", e.fld(e.v("counter"), "new")), e.p("iface_t", e.fld(e.v("iface"), "type"))))));
        var program = TList.of(
                e.let("lib", lib),
                e.let("c", e.call(e.fld(e.v("lib"), "make"), e.intOf(7))),
                log(
                        e,
                        e.call(
                                e.fld(e.v("lib"), "iface_t", "scale"),
                                e.rec(e.p("self", e.v("c")), e.p("by", e.intOf(3)), e.p("label", e.s("x"))))));
        var expected = expectedLogs("i");
        expected.add("x=21");
        assertIterableEquals(expected, run(program));
    }
}
