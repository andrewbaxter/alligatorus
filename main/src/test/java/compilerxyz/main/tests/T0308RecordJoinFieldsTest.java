package compilerxyz.main.tests;

import static compilerxyz.main.tests.T0130DropThrowTest.compileOk;
import static compilerxyz.main.tests.T0130DropThrowTest.messages;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;

import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import org.junit.jupiter.api.Test;

public final class T0308RecordJoinFieldsTest {
    private static TList<String> run(TestMbShorthand e, SourceExpr body) {
        var lib = e.lower(e.seq(
                e.let("le", e.call(e.evalBuiltin("lower_empty"), e.mb.typesString())),
                e.let("d", e.define()),
                e.let("fb", e.defFunc(e.v("d"), "f")),
                e.funcImpl(
                        e.v("fb"), e.mb.typesInt(), e.retSome(e.mb.typesString()), e.mb.optNoneType(), e.stage(body)),
                e.finish(e.v("d")),
                e.ret(e.fld(e.v("fb"), "func"))));
        var modules = new TMap<String, SourceModule>();
        modules.put("lib", new SourceModule.V1(TList.of(e.ret(lib))));
        modules.put(
                "main",
                new SourceModule.V1(TList.of(
                        e.let("f", e.mb.importExpr(e.s("lib"))),
                        e.call(e.mb.log(), e.call(e.v("f"), e.mb.as(e.n(3.), e.mb.typesInt()))))));
        return messages(compileOk(modules));
    }

    private static SourceExpr lt5(TestMbShorthand e) {
        return e.mb.operatorLt(e.v("arg"), e.mb.as(e.n(5.), e.mb.typesInt()));
    }

    @Test
    public void test00000LowerEmptyFieldsJoin() {
        var e = new TestMbShorthand();
        var body = e.seq(
                e.let("r", e.ifElse(lt5(e), e.rec(e.p("x", e.lowerV("le"))), e.rec(e.p("x", e.lowerV("le"))))),
                e.ret(e.dstr("joined")));
        assertIterableEquals(TList.of("joined"), run(e, body));
    }

    @Test
    public void test00100MixedFieldKindsJoinFieldWise() {
        var e = new TestMbShorthand();
        var body = e.seq(
                e.let(
                        "r",
                        e.ifElse(
                                lt5(e),
                                e.rec(
                                        e.p("x", e.lowerV("le")),
                                        e.p("n", e.n(1.)),
                                        e.p("s", e.dstr("lo")),
                                        e.p("a", e.v("arg")),
                                        e.p("in", e.rec(e.p("k", e.n(4.))))),
                                e.rec(
                                        e.p("x", e.lowerV("le")),
                                        e.p("n", e.n(2.)),
                                        e.p("s", e.dstr("hi")),
                                        e.p("a", e.mb.as(e.n(9.), e.mb.typesInt())),
                                        e.p("in", e.rec(e.p("k", e.n(5.))))))),
                e.ret(e.cat(
                        e.fld(e.v("r"), "s"),
                        e.toStr(e.fld(e.v("r"), "n")),
                        e.toStr(e.fld(e.v("r"), "a")),
                        e.toStr(e.fld(e.v("r"), "in", "k")))));
        assertIterableEquals(TList.of("lo1.034.0"), run(e, body));
    }
}
