package compilerxyz.main.tests;

import static compilerxyz.main.tests.T0130DropThrowTest.compileOk;
import static compilerxyz.main.tests.T0130DropThrowTest.messages;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;

import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import org.junit.jupiter.api.Test;

public final class T0267ContainerArrayElementTest {
    private static SourceExpr bytesType(TestMbShorthand e) {
        return e.mb.call(e.mb.typesArray(), e.mb.typesByte());
    }

    private static SourceExpr optionType(TestMbShorthand e, SourceExpr element) {
        return e.mb.call(e.mb.typesOption(), element);
    }

    private static SourceExpr bytes(TestMbShorthand e, String text) {
        return e.mb.call(e.mb.evalStrUtf8(), e.s(text));
    }

    private static SourceExpr len(TestMbShorthand e, SourceExpr value) {
        return e.fld(value, "len");
    }

    private static SourceExpr zero(TestMbShorthand e) {
        return e.mb.as(e.n(0), e.mb.typesInt());
    }

    private static TList<String> run(TestMbShorthand e, SourceExpr argType, SourceExpr body, SourceExpr... args) {
        var main = new TList<SourceExpr>();
        main.add(e.let(
                "f",
                e.lower(e.seq(
                        e.let("d", e.define()),
                        e.let("fb", e.defFunc(e.v("d"), "f")),
                        e.funcImpl(e.v("fb"), argType, e.retSome(e.mb.typesInt()), e.mb.optNoneType(), e.stage(body)),
                        e.finish(e.v("d")),
                        e.ret(e.fld(e.v("fb"), "func"))))));
        for (var arg : args) main.add(e.call(e.mb.log(), e.toStr(e.call(e.v("f"), arg))));
        var modules = new TMap<String, SourceModule>();
        modules.put("main", new SourceModule.V1(main));
        return messages(compileOk(modules));
    }

    @Test
    public void test00000OptionOfArrayMatched() {
        var e = new TestMbShorthand();
        var optT = optionType(e, bytesType(e));
        var logs = run(
                e,
                optT,
                e.matchOf(e.v("arg"), "y", e.p("some", len(e, e.v("y"))), e.p("none", zero(e))),
                e.optSome(bytesType(e), bytes(e, "hello")),
                e.optNone(bytesType(e)));
        assertIterableEquals(TList.of("5", "0"), logs, () -> "got logs=" + logs);
    }

    @Test
    public void test00100OptionOfArrayValueField() {
        var e = new TestMbShorthand();
        var logs = run(
                e,
                optionType(e, bytesType(e)),
                len(e, e.fld(e.v("arg"), "value")),
                e.optSome(bytesType(e), bytes(e, "abc")));
        assertIterableEquals(TList.of("3"), logs, () -> "got logs=" + logs);
    }

    @Test
    public void test00200NestedOptionOfArrayMatched() {
        var e = new TestMbShorthand();
        var innerT = optionType(e, bytesType(e));
        var logs = run(
                e,
                optionType(e, innerT),
                e.matchOf(
                        e.v("arg"),
                        "y",
                        e.p("some", e.matchOf(e.v("y"), "z", e.p("some", len(e, e.v("z"))), e.p("none", zero(e)))),
                        e.p("none", zero(e))),
                e.optSome(innerT, e.optSome(bytesType(e), bytes(e, "four"))),
                e.optSome(innerT, e.optNone(bytesType(e))),
                e.optNone(innerT));
        assertIterableEquals(TList.of("4", "0", "0"), logs, () -> "got logs=" + logs);
    }

    @Test
    public void test00300OptionOfByteListMatched() {
        var e = new TestMbShorthand();
        var listT = e.listType(e.mb.typesByte());
        var logs = run(
                e,
                optionType(e, listT),
                e.matchOf(e.v("arg"), "y", e.p("some", len(e, e.v("y"))), e.p("none", zero(e))),
                e.optSome(listT, e.mb.as(bytes(e, "sixsix"), listT)));
        assertIterableEquals(TList.of("6"), logs, () -> "got logs=" + logs);
    }

    @Test
    public void test00400EresultOfArrayMatched() {
        var e = new TestMbShorthand();
        var logs = run(
                e,
                e.mb.call(e.mb.typesEresult(), bytesType(e)),
                e.mb.matchEr(e.v("arg"), "y", len(e, e.v("y")), errs -> zero(e)),
                e.eresultOk(bytesType(e), bytes(e, "seven77")));
        assertIterableEquals(TList.of("7"), logs, () -> "got logs=" + logs);
    }

    @Test
    public void test00500MapOfArrayGet() {
        var e = new TestMbShorthand();
        var mapT = e.mapType(e.mb.typesString(), bytesType(e));
        var logs = run(
                e,
                mapT,
                len(e, e.callM(e.v("arg"), "get", e.dstr("k"))),
                e.mapNew(e.mb.typesString(), bytesType(e), e.p("k", bytes(e, "eight888"))));
        assertIterableEquals(TList.of("8"), logs, () -> "got logs=" + logs);
    }
}
