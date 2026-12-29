package compilerxyz.main.tests;

import static compilerxyz.main.tests.T0130DropThrowTest.compileOk;
import static compilerxyz.main.tests.T0130DropThrowTest.messages;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;

import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import org.junit.jupiter.api.Test;

public final class T0311ListConstAspectTest {
    private static SourceExpr arg(TestMbShorthand e, String key) {
        return e.fld(e.v("arg"), key);
    }

    private static SourceExpr argumentValue(TestMbShorthand e) {
        return e.fld(e.call(e.fld(arg(e, "argument"), "value"), e.tup()), "value");
    }

    private static SourceExpr listAspect(TestMbShorthand e) {
        var mb = e.mb;
        var type = e.pipe(argumentValue(e), e.fld(mb.evalValue(), "type"), e.tup());
        return e.fld(
                e.call(mb.evalAspectLookup(), e.tup(type, mb.builtin("eval", "aspect_list_const"), arg(e, "xx"))),
                "value");
    }

    private static SourceExpr elements(TestMbShorthand e) {
        return e.mb.erValue(e.pipe(
                listAspect(e),
                e.fld(e.mb.builtin("eval", "aspect_list_const"), "elements"),
                e.rec(e.p("xx", arg(e, "xx")), e.p("loc", arg(e, "loc")), e.p("value", argumentValue(e)))));
    }

    private static SourceExpr elementCodeValue(TestMbShorthand e, int index) {
        return e.call(
                e.mb.builtin("eval", "code_value"),
                e.rec(
                        e.p("code", e.call(e.mb.builtin("eval", "code_none"), arg(e, "loc"))),
                        e.p("value", e.callM(e.v("es"), "get", e.mb.as(e.n(index), e.mb.typesInt())))));
    }

    private static TList<String> run(TestMbShorthand e, SourceExpr body, SourceExpr element, SourceExpr... values) {
        var le = new TestMbShorthand();
        var lib = new SourceModule.V1(TList.of(le.ret(le.lower(le.seq(
                le.let("d", le.define()),
                le.let("f", le.callM(le.v("d"), "const_func", le.s("f"))),
                le.callM(
                        le.v("f"),
                        "impl",
                        le.rec(
                                le.p("impl_body", le.stage(body)),
                                le.p("exception_type", le.mb.optNoneType()),
                                le.p("description", le.optNone(le.mb.typesString())))),
                le.finish(le.v("d")),
                le.ret(le.fld(le.v("f"), "func")))))));
        var build = new TList<SourceExpr>();
        build.add(e.let("x", e.listNew(element)));
        for (var value : values) build.add(e.push(e.v("x"), value));
        build.add(e.ret(e.v("x")));
        var modules = new TMap<String, SourceModule>();
        modules.put("lib", lib);
        modules.put(
                "main",
                new SourceModule.V1(TList.of(
                        e.let("f", e.mb.importExpr(e.s("lib"))),
                        e.let("l", e.lower(e.mb.seq(build))),
                        e.call(e.mb.log(), e.toStr(e.call(e.v("f"), e.v("l")))))));
        return messages(compileOk(modules));
    }

    @Test
    public void test00000ElementsAreTheListValues() {
        var le = new TestMbShorthand();
        var body = le.seq(le.let("es", elements(le)), le.ret(le.mb.eresultCveOk(elementCodeValue(le, 1))));
        var e = new TestMbShorthand();
        var messages =
                run(e, body, e.mb.typesInt(), e.mb.as(e.n(7.), e.mb.typesInt()), e.mb.as(e.n(8.), e.mb.typesInt()));
        assertIterableEquals(TList.of("8"), messages);
    }

    @Test
    public void test00100ElementTypeIsTheElementsConstForm() {
        var le = new TestMbShorthand();
        var mb = le.mb;
        var elementType =
                le.pipe(listAspect(le), le.fld(mb.builtin("eval", "aspect_list_const"), "element_type"), arg(le, "xx"));
        var firstType = le.pipe(
                le.callM(le.v("es"), "get", mb.as(le.n(0.), mb.typesInt())), le.fld(mb.evalValue(), "type"), le.tup());
        var same = le.pipe(
                elementType,
                le.fld(mb.builtin("eval", "type"), "is_equal"),
                le.rec(le.p("xx", arg(le, "xx")), le.p("other", firstType)));
        var body = le.seq(
                le.let("es", elements(le)),
                le.ret(le.ifElse(
                        same, le.mb.eresultCveOk(elementCodeValue(le, 0)), mb.panic(le.s("element type differs")))));
        var e = new TestMbShorthand();
        var messages =
                run(e, body, e.mb.typesLong(), e.mb.as(e.n(5.), e.mb.typesLong()), e.mb.as(e.n(6.), e.mb.typesLong()));
        assertIterableEquals(TList.of("5"), messages);
    }
}
