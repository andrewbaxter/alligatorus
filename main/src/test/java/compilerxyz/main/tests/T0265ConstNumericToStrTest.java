package compilerxyz.main.tests;

import static compilerxyz.main.tests.T0130DropThrowTest.compileOk;
import static compilerxyz.main.tests.T0130DropThrowTest.messages;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;

import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import org.junit.jupiter.api.Test;

public final class T0265ConstNumericToStrTest {
    private static SourceExpr arg(TestMbShorthand e, String key) {
        return e.fld(e.v("arg"), key);
    }

    private static TList<String> run(TestMbShorthand e, SourceExpr... values) {
        var le = new TestMbShorthand();
        var argumentValue = le.fld(le.call(le.fld(arg(le, "argument"), "value"), le.tup()), "value");
        var text = le.call(
                le.mb.builtin("eval", "const_numeric_to_str"),
                le.rec(le.p("xx", arg(le, "xx")), le.p("value", argumentValue)));
        var body = le.mb.labeled(
                "m",
                le.seq(
                        le.let("text", text),
                        le.mb.return_(
                                "m",
                                le.call(
                                        le.mb.evalConstEval(),
                                        le.rec(
                                                le.p("xx", arg(le, "xx")),
                                                le.p("loc", arg(le, "loc")),
                                                le.p("staged", le.stage(le.lower(le.v("text")))))))));
        var lib = new SourceModule.V1(TList.of(le.ret(le.lower(le.seq(
                le.let("d", le.define()),
                le.let("show", le.callM(le.v("d"), "const_func", le.s("show"))),
                le.callM(
                        le.v("show"),
                        "impl",
                        le.rec(
                                le.p("impl_body", le.stage(body)),
                                le.p("exception_type", le.mb.optNoneType()),
                                le.p("description", le.optNone(le.mb.typesString())))),
                le.finish(le.v("d")),
                le.ret(le.rec(le.p("show", le.fld(le.v("show"), "func")))))))));
        var modules = new TMap<String, SourceModule>();
        modules.put("lib", lib);
        var main = new TList<SourceExpr>();
        main.add(e.let("lib", e.mb.importExpr(e.s("lib"))));
        for (var value : values) main.add(e.call(e.mb.log(), e.call(e.fld(e.v("lib"), "show"), e.lower(value))));
        modules.put("main", new SourceModule.V1(main));
        return messages(compileOk(modules));
    }

    private static SourceExpr of(TestMb mb, double value, SourceExpr type) {
        return mb.as(mb.num(value), type);
    }

    @Test
    public void test00000SignedBounds() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var longMin = of(mb, -9223372036854775808.0, mb.typesLong());
        assertIterableEquals(
                TList.of(
                        "-9223372036854775808",
                        "9223372036854775807",
                        "-9223372036854775807",
                        "-2147483648",
                        "2147483647",
                        "-128"),
                run(
                        e,
                        longMin,
                        mb.operatorBitNot(longMin),
                        mb.operatorAdd(longMin, of(mb, 1, mb.typesLong())),
                        of(mb, -2147483648.0, mb.typesInt()),
                        of(mb, 2147483647.0, mb.typesInt()),
                        of(mb, -128, mb.typesByte())));
    }

    @Test
    public void test00010UnsignedAtAndAboveHalfRange() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        assertIterableEquals(
                TList.of(
                        "200",
                        "255",
                        "40000",
                        "65535",
                        "4000000000",
                        "4294967295",
                        "9223372036854775808",
                        "18446744073709551615"),
                run(
                        e,
                        of(mb, 200, mb.typesUbyte()),
                        of(mb, 255, mb.typesUbyte()),
                        of(mb, 40000, mb.builtin("types", "ushort")),
                        of(mb, 65535, mb.builtin("types", "ushort")),
                        of(mb, 4000000000.0, mb.typesUint()),
                        mb.operatorBitNot(of(mb, 0, mb.typesUint())),
                        of(mb, 9223372036854775808.0, mb.typesUlong()),
                        mb.operatorBitNot(of(mb, 0, mb.typesUlong()))));
    }
}
