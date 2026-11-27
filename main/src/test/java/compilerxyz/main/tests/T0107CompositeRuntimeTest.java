package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;

import compilerxyz.main.eval.ExprErr;
import compilerxyz.main.langhelp.Compile;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import org.junit.jupiter.api.Test;

public final class T0107CompositeRuntimeTest {
    private static TList<String> compileLogs(SourceExpr main) {
        var modules = new TMap<String, SourceModule>();
        modules.put("main", new SourceModule.V1(TList.of(main)));
        var res = Helpers.compile(Helpers.newGx(modules), new SourceSpecAbsolute.Virtual("main"));
        Result.Ok<Compile.CompileResult, ?> ok;
        switch (res) {
            case Result.Ok<Compile.CompileResult, ?> result -> ok = result;
            case Result.Err<Compile.CompileResult, ?> result -> throw new AssertionError("compile failed: " + res);
        }
        var out = new TList<String>();
        for (var log : ok.value().logs()) out.add(log.message());
        return out;
    }

    private static SourceExpr elem(TestMbShorthand e, SourceExpr tuple, double index) {
        return e.mb.field(tuple, e.mb.num(index));
    }

    private static SourceExpr concatFn(TestMbShorthand e, SourceExpr argType, SourceExpr first, SourceExpr second) {
        return e.let(
                "g",
                e.lower(e.seq(
                        e.let("d", e.define()),
                        e.let("fb", e.defFunc(e.v("d"), "g")),
                        e.funcImpl(
                                e.v("fb"),
                                argType,
                                e.retSome(e.mb.typesString()),
                                e.mb.optNoneType(),
                                e.stage(e.cat(first, second))),
                        e.finish(e.v("d")),
                        e.ret(e.fld(e.v("fb"), "func")))));
    }

    @Test
    public void test00000TupleElementOfBoundTuple() {
        var e = new TestMbShorthand();
        var main = e.seq(e.let("t", e.tup(e.dstr("t0"), e.dstr("t1"))), e.call(e.mb.log(), elem(e, e.v("t"), 1)));
        assertIterableEquals(TList.of("t1"), compileLogs(main));
    }

    @Test
    public void test00100BoundTuplePassedToFunction() {
        var e = new TestMbShorthand();
        var main = e.seq(
                concatFn(
                        e,
                        e.tup(e.mb.typesString(), e.mb.typesString()),
                        elem(e, e.v("arg"), 0),
                        elem(e, e.v("arg"), 1)),
                e.let("t", e.tup(e.dstr("tu"), e.dstr("ple"))),
                e.call(e.mb.log(), e.call(e.v("g"), e.v("t"))));
        assertIterableEquals(TList.of("tuple"), compileLogs(main));
    }

    @Test
    public void test00200BoundRecordPassedToFunction() {
        var e = new TestMbShorthand();
        var main = e.seq(
                concatFn(
                        e,
                        e.rec(e.p("a", e.mb.typesString()), e.p("b", e.mb.typesString())),
                        e.fld(e.v("arg"), "a"),
                        e.fld(e.v("arg"), "b")),
                e.let("r", e.rec(e.p("a", e.dstr("re")), e.p("b", e.dstr("cord")))),
                e.call(e.mb.log(), e.call(e.v("g"), e.v("r"))));
        assertIterableEquals(TList.of("record"), compileLogs(main));
    }

    @Test
    public void test00300OptionOfRecordValueField() {
        var e = new TestMbShorthand();
        var recT = e.rec(e.p("a", e.mb.typesString()));
        var main = e.seq(
                e.let("o", e.optSome(recT, e.rec(e.p("a", e.dstr("via-value"))))),
                e.ifOnly(e.fld(e.v("o"), "is_some"), e.call(e.mb.log(), e.fld(e.v("o"), "value", "a"))));
        assertIterableEquals(TList.of("via-value"), compileLogs(main));
    }

    @Test
    public void test00400ForeachListOfRecords() {
        var e = new TestMbShorthand();
        var recT = e.rec(e.p("a", e.mb.typesString()));
        var main = e.seq(
                e.let("l", e.listNew(recT, e.rec(e.p("a", e.dstr("x"))), e.rec(e.p("a", e.dstr("y"))))),
                e.foreach(e.v("l"), "it", e.call(e.mb.log(), e.fld(e.v("it"), "a"))));
        assertIterableEquals(TList.of("x", "y"), compileLogs(main));
    }

    @Test
    public void test00500MatchOptionOfString() {
        var e = new TestMbShorthand();
        var main = e.seq(
                e.let("o", e.optSome(e.mb.typesString(), e.dstr("some-s"))),
                e.matchOf(
                        e.v("o"),
                        "x",
                        e.p("some", e.call(e.mb.log(), e.v("x"))),
                        e.p("none", e.call(e.mb.log(), e.s("none")))));
        assertIterableEquals(TList.of("some-s"), compileLogs(main));
    }

    @Test
    public void test00600MatchOptionOfRecord() {
        var e = new TestMbShorthand();
        var recT = e.rec(e.p("a", e.mb.typesString()));
        var main = e.seq(
                e.let("o", e.optNone(recT)),
                e.matchOf(
                        e.v("o"),
                        "x",
                        e.p("some", e.call(e.mb.log(), e.fld(e.v("x"), "a"))),
                        e.p("none", e.call(e.mb.log(), e.s("none")))));
        assertIterableEquals(TList.of("none"), compileLogs(main));
    }

    @Test
    public void test00700MatchSpecializedOptionOfInt() {
        var e = new TestMbShorthand();
        var intT = e.mb.typesInt();
        var arms = new TestMbShorthand.P[] {
            e.p("some", e.call(e.mb.log(), e.toStr(e.v("x")))), e.p("none", e.call(e.mb.log(), e.s("none")))
        };
        var main = e.seq(e.matchOf(e.optSome(intT, e.intOf(7)), "x", arms), e.matchOf(e.optNone(intT), "x", arms));
        assertIterableEquals(TList.of("7", "none"), compileLogs(main));
    }

    private static TList<ExprErr> compileErrors(SourceExpr main) {
        var modules = new TMap<String, SourceModule>();
        modules.put("main", new SourceModule.V1(TList.of(main)));
        var res = Helpers.compile(Helpers.newGx(modules), new SourceSpecAbsolute.Virtual("main"));
        return switch (res) {
            case Result.Ok<Compile.CompileResult, TList<ExprErr>> result ->
                throw new AssertionError("expected a compile error; got: " + res);
            case Result.Err<Compile.CompileResult, TList<ExprErr>> result -> result.error();
        };
    }

    @Test
    public void test00800SetRecordFieldOfBoundRecord() {
        var e = new TestMbShorthand();
        var main = e.seq(
                e.let("c", e.rec(e.p("value", e.rec(e.p("n", e.dstr("a")))))),
                e.mb.set(e.fld(e.v("c"), "value"), e.rec(e.p("n", e.dstr("b")))),
                e.call(e.mb.log(), e.fld(e.v("c"), "value", "n")));
        assertIterableEquals(TList.of("b"), compileLogs(main));
    }

    @Test
    public void test00900SetWholeBoundRecord() {
        var e = new TestMbShorthand();
        var main = e.seq(
                e.let("r", e.rec(e.p("n", e.dstr("a")), e.p("m", e.dstr("x")))),
                e.mb.set(e.v("r"), e.rec(e.p("n", e.dstr("b")), e.p("m", e.dstr("y")))),
                e.call(e.mb.log(), e.cat(e.fld(e.v("r"), "n"), e.fld(e.v("r"), "m"))));
        assertIterableEquals(TList.of("by"), compileLogs(main));
    }

    @Test
    public void test01000SetRecordParameterInSlot() {
        var e = new TestMbShorthand();
        var main = e.seq(
                e.let(
                        "g",
                        e.lower(e.seq(
                                e.let("d", e.define()),
                                e.let("fb", e.defFunc(e.v("d"), "g")),
                                e.funcImpl(
                                        e.v("fb"),
                                        e.rec(e.p("n", e.mb.typesString())),
                                        e.retSome(e.mb.typesString()),
                                        e.mb.optNoneType(),
                                        e.stage(e.seq(
                                                e.mb.set(e.v("arg"), e.rec(e.p("n", e.dstr("b")))),
                                                e.ret(e.fld(e.v("arg"), "n"))))),
                                e.finish(e.v("d")),
                                e.ret(e.fld(e.v("fb"), "func"))))),
                e.call(e.mb.log(), e.call(e.v("g"), e.rec(e.p("n", e.dstr("a"))))));
        assertIterableEquals(TList.of("b"), compileLogs(main));
    }

    @Test
    public void test01100SetRecordWithConstantFieldIsRefused() {
        var e = new TestMbShorthand();
        var main = e.seq(
                e.let("r", e.rec(e.p("k", e.s("c")), e.p("n", e.dstr("a")))),
                e.mb.set(e.v("r"), e.rec(e.p("k", e.s("c")), e.p("n", e.dstr("b")))));
        var errors = compileErrors(main);
        assertEquals(1, errors.size(), () -> "expected one error; got: " + errors);
    }

    @Test
    public void test01200SetRecordWithOtherFieldsIsRefused() {
        var e = new TestMbShorthand();
        var main = e.seq(
                e.let("r", e.rec(e.p("n", e.dstr("a")))),
                e.mb.set(e.v("r"), e.rec(e.p("n", e.dstr("b")), e.p("m", e.dstr("c")))));
        var errors = compileErrors(main);
        assertEquals(1, errors.size(), () -> "expected one error; got: " + errors);
    }
}
