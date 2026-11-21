package compilerxyz.main.tests;

import static compilerxyz.main.tests.T0130DropThrowTest.compileOk;
import static compilerxyz.main.tests.T0130DropThrowTest.dynTrue;
import static compilerxyz.main.tests.T0130DropThrowTest.messages;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import compilerxyz.main.eval.ExprErr;
import compilerxyz.main.langhelp.Compile;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import org.junit.jupiter.api.Test;

public final class T0246JoinTest {
    private static TMap<String, SourceModule> program(SourceExpr... main) {
        var modules = new TMap<String, SourceModule>();
        modules.put("main", new SourceModule.V1(TList.of(main)));
        return modules;
    }

    private static TList<String> run(SourceExpr... main) {
        return messages(compileOk(program(main)));
    }

    private static void assertRefused(SourceExpr... main) {
        var res = Helpers.compile(Helpers.newGx(program(main)), new SourceSpecAbsolute.Virtual("main"));
        assertTrue(
                switch (res) {
                    case Result.Err<Compile.CompileResult, TList<ExprErr>> ignored -> true;
                    case Result.Ok<Compile.CompileResult, TList<ExprErr>> ignored -> false;
                },
                () -> "expected a captured compile error, got " + res);
    }

    private static SourceExpr dynFalse(TestMb mb) {
        return mb.operatorEq(mb.as(mb.num(1.0), mb.typesLong()), mb.as(mb.num(2.0), mb.typesLong()));
    }

    private static SourceExpr lng(TestMb mb, double value) {
        return mb.as(mb.num(value), mb.typesLong());
    }

    private static SourceExpr logStr(TestMbShorthand e, SourceExpr value) {
        return e.mb.call(e.mb.log(), e.toStr(value));
    }

    @Test
    public void test00000IfConstThenDynJoinsToDyn() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var messages = run(e.let("r", e.ifElse(dynTrue(mb), mb.num(1), lng(mb, 7))), logStr(e, e.v("r")));
        assertIterableEquals(TList.of("1"), messages);
    }

    @Test
    public void test00010IfDynThenConstJoinsToDyn() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var messages = run(e.let("r", e.ifElse(dynTrue(mb), lng(mb, 7), mb.num(1))), logStr(e, e.v("r")));
        assertIterableEquals(TList.of("7"), messages);
    }

    @Test
    public void test00100ThreeArmsOnlyDynAcceptsAll() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var messages = run(
                e.let(
                        "r",
                        mb.ifOf(
                                TList.of(
                                        new TestMb.Branch(dynFalse(mb), mb.num(1)),
                                        new TestMb.Branch(dynTrue(mb), mb.num(2))),
                                Opt.some(lng(mb, 3)))),
                logStr(e, e.v("r")));
        assertIterableEquals(TList.of("2"), messages);
    }

    @Test
    public void test00110ThreeArmsDynFirstAcceptsAll() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var messages = run(
                e.let(
                        "r",
                        mb.ifOf(
                                TList.of(
                                        new TestMb.Branch(dynFalse(mb), lng(mb, 3)),
                                        new TestMb.Branch(dynFalse(mb), mb.num(1))),
                                Opt.some(mb.num(2)))),
                logStr(e, e.v("r")));
        assertIterableEquals(TList.of("2"), messages);
    }

    @Test
    public void test00200UnconvertibleArmsRefused() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        assertRefused(e.let("r", e.ifElse(dynTrue(mb), mb.num(1), mb.str("x"))), logStr(e, e.v("r")));
    }

    @Test
    public void test00300LabeledTupleReturnThenListFallThroughJoinsToList() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var messages = run(
                e.let(
                        "r",
                        mb.labeled(
                                "out",
                                e.ifElse(
                                        dynTrue(mb),
                                        mb.return_("out", e.tup(lng(mb, 1), lng(mb, 2))),
                                        e.listNew(mb.typesLong(), lng(mb, 3), lng(mb, 4), lng(mb, 5))))),
                logStr(e, e.fld(e.v("r"), "len")));
        assertIterableEquals(TList.of("2"), messages);
    }

    @Test
    public void test00310LabeledListReturnThenTupleFallThroughJoinsToList() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var messages = run(
                e.let(
                        "r",
                        mb.labeled(
                                "out",
                                e.ifElse(
                                        dynFalse(mb),
                                        mb.return_(
                                                "out", e.listNew(mb.typesLong(), lng(mb, 3), lng(mb, 4), lng(mb, 5))),
                                        e.tup(lng(mb, 1), lng(mb, 2))))),
                logStr(e, e.fld(e.v("r"), "len")));
        assertIterableEquals(TList.of("2"), messages);
    }

    @Test
    public void test00320LabeledConstReturnAndDynReturnJoinToDyn() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var messages = run(
                e.let(
                        "r",
                        mb.labeled(
                                "out",
                                e.seq(
                                        e.ifOnly(dynFalse(mb), mb.return_("out", mb.num(1))),
                                        e.ifOnly(dynTrue(mb), mb.return_("out", lng(mb, 2))),
                                        mb.return_("out", mb.num(3))))),
                logStr(e, e.v("r")));
        assertIterableEquals(TList.of("2"), messages);
    }

    @Test
    public void test00400TryBodyConstCatchDynJoinsToDyn() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var messages = run(
                e.let(
                        "r",
                        mb.tryCatchFinally(
                                e.ifElse(dynFalse(mb), mb.throw_(mb.str("x")), mb.num(1)),
                                Opt.some(new TestMb.Catch("ex", mb.typesString(), lng(mb, 7))),
                                Opt.none())),
                logStr(e, e.v("r")));
        assertIterableEquals(TList.of("1"), messages);
    }

    @Test
    public void test00410TryBodyDynCatchConstJoinsToDyn() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var messages = run(
                e.let(
                        "r",
                        mb.tryCatchFinally(
                                e.ifElse(dynTrue(mb), mb.throw_(mb.str("x")), lng(mb, 1)),
                                Opt.some(new TestMb.Catch("ex", mb.typesString(), mb.num(7))),
                                Opt.none())),
                logStr(e, e.v("r")));
        assertIterableEquals(TList.of("7"), messages);
    }

    @Test
    public void test00500SeveralConstValuesAtRuntimeIfRefused() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        assertRefused(e.let("r", e.ifElse(dynTrue(mb), mb.num(1), mb.num(2))), logStr(e, e.v("r")));
    }

    @Test
    public void test00510SeveralConstReturnsAtRuntimeLandingRefused() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        assertRefused(
                e.let(
                        "r",
                        mb.labeled(
                                "out",
                                e.seq(
                                        e.ifOnly(dynTrue(mb), mb.return_("out", mb.num(1))),
                                        mb.return_("out", mb.num(2))))),
                logStr(e, e.v("r")));
    }

    @Test
    public void test00520SingleConstReturnStaysCompileTime() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var messages = run(
                e.let("r", mb.labeled("out", mb.return_("out", mb.num(4)))),
                e.mb.call(e.mb.log(), e.toStr(mb.as(e.v("r"), mb.typesLong()))));
        assertIterableEquals(TList.of("4"), messages);
    }
}
