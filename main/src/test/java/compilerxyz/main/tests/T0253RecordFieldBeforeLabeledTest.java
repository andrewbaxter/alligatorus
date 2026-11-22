package compilerxyz.main.tests;

import static compilerxyz.main.tests.T0130DropThrowTest.compileOk;
import static compilerxyz.main.tests.T0130DropThrowTest.dynTrue;
import static compilerxyz.main.tests.T0130DropThrowTest.messages;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;

import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import org.junit.jupiter.api.Test;

public final class T0253RecordFieldBeforeLabeledTest {
    private static TList<String> run(SourceExpr... main) {
        var modules = new TMap<String, SourceModule>();
        modules.put("main", new SourceModule.V1(TList.of(main)));
        return messages(compileOk(modules));
    }

    private static SourceExpr lng(TestMb mb, double value) {
        return mb.as(mb.num(value), mb.typesLong());
    }

    private static SourceExpr logStr(TestMbShorthand e, SourceExpr value) {
        return e.mb.call(e.mb.log(), e.toStr(value));
    }

    private static SourceExpr earlyReturn(TestMbShorthand e) {
        var mb = e.mb;
        return mb.labeled("out", e.ifElse(dynTrue(mb), mb.return_("out", lng(mb, 1)), lng(mb, 2)));
    }

    @Test
    public void test00000TupleFieldBeforeLabeledField() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var messages = run(
                e.let("r", e.rec(e.p("st", e.tup(lng(mb, 5), lng(mb, 6))), e.p("lvl", earlyReturn(e)))),
                logStr(e, mb.field(e.fld(e.v("r"), "st"), mb.num(0))),
                logStr(e, e.fld(e.v("r"), "lvl")));
        assertIterableEquals(TList.of("5", "1"), messages);
    }

    @Test
    public void test00010RecordFieldBeforeLabeledField() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var messages = run(
                e.let(
                        "r",
                        e.rec(
                                e.p("st", e.rec(e.p("a", lng(mb, 5)), e.p("b", lng(mb, 6)))),
                                e.p("lvl", earlyReturn(e)))),
                logStr(e, e.fld(e.v("r"), "st", "b")),
                logStr(e, e.fld(e.v("r"), "lvl")));
        assertIterableEquals(TList.of("6", "1"), messages);
    }

    @Test
    public void test00020LongFieldBeforeLabeledField() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var messages = run(
                e.let("r", e.rec(e.p("st", lng(mb, 5)), e.p("lvl", earlyReturn(e)))),
                logStr(e, e.fld(e.v("r"), "st")),
                logStr(e, e.fld(e.v("r"), "lvl")));
        assertIterableEquals(TList.of("5", "1"), messages);
    }

    private static TList<String> runDeclared(TestMbShorthand e, boolean lvlFirst) {
        var mb = e.mb;
        var lvl = e.p("lvl", mb.typesLong());
        var st = e.p(
                "st",
                e.call(
                        mb.builtin("types", "record"),
                        e.mapNew(
                                mb.typesConstkey(),
                                mb.evalType(),
                                e.p("a", mb.typesLong()),
                                e.p("b", mb.typesLong()))));
        var declared = e.lower(e.call(
                mb.builtin("types", "record"),
                lvlFirst
                        ? e.mapNew(mb.typesConstkey(), mb.evalType(), lvl, st)
                        : e.mapNew(mb.typesConstkey(), mb.evalType(), st, lvl)));
        return run(
                e.let("t", declared),
                e.let(
                        "r",
                        mb.as(
                                e.rec(
                                        e.p("st", e.rec(e.p("a", lng(mb, 5)), e.p("b", lng(mb, 6)))),
                                        e.p("lvl", earlyReturn(e))),
                                e.v("t"))),
                logStr(e, e.fld(e.v("r"), "st", "b")),
                logStr(e, e.fld(e.v("r"), "lvl")));
    }

    @Test
    public void test00100DeclaredTypeSameOrder() {
        assertIterableEquals(TList.of("6", "1"), runDeclared(new TestMbShorthand(), false));
    }

    @Test
    public void test00110DeclaredTypeLabeledFieldFirst() {
        assertIterableEquals(TList.of("6", "1"), runDeclared(new TestMbShorthand(), true));
    }

    private static SourceExpr stWithList(TestMbShorthand e, boolean dynamicElements) {
        var mb = e.mb;
        return e.rec(e.p(
                "xs",
                dynamicElements
                        ? e.listNew(mb.typesLong(), lng(mb, 5), lng(mb, 6))
                        : e.listNew(mb.typesLong(), mb.num(5), mb.num(6))));
    }

    private static SourceExpr lvlExiting(TestMbShorthand e, boolean exits) {
        var mb = e.mb;
        var condition = exits ? dynTrue(mb) : mb.operatorEq(lng(mb, 1), lng(mb, 2));
        return mb.labeled("out", e.ifElse(condition, mb.return_("m", lng(mb, 9)), lng(mb, 1)));
    }

    private static SourceExpr exitAcrossRecord(TestMbShorthand e, boolean dynamicElements, boolean exits) {
        var mb = e.mb;
        return mb.labeled(
                "m",
                e.seq(
                        e.let(
                                "inner",
                                e.rec(e.p("st", stWithList(e, dynamicElements)), e.p("lvl", lvlExiting(e, exits)))),
                        mb.return_("m", e.fld(e.v("inner"), "lvl"))));
    }

    private static SourceExpr exitAcrossTuple(TestMbShorthand e, boolean exits) {
        var mb = e.mb;
        return mb.labeled(
                "m",
                e.seq(
                        e.let("inner", e.tup(stWithList(e, true), lvlExiting(e, exits))),
                        mb.return_("m", mb.field(e.v("inner"), mb.num(1)))));
    }

    @Test
    public void test00200DroppableFieldBeforeExitAcrossRecord() {
        var e = new TestMbShorthand();
        var messages = run(e.let("r", exitAcrossRecord(e, true, false)), logStr(e, e.v("r")));
        assertIterableEquals(TList.of("1"), messages);
    }

    @Test
    public void test00201DroppableFieldDroppedByExitAcrossRecord() {
        var e = new TestMbShorthand();
        var messages = run(e.let("r", exitAcrossRecord(e, true, true)), logStr(e, e.v("r")));
        assertIterableEquals(TList.of("9"), messages);
    }

    @Test
    public void test00205ConstDroppableFieldBeforeExitAcrossRecord() {
        var e = new TestMbShorthand();
        var messages = run(e.let("r", exitAcrossRecord(e, false, false)), logStr(e, e.v("r")));
        assertIterableEquals(TList.of("1"), messages);
    }

    @Test
    public void test00206ConstDroppableFieldDroppedByExitAcrossRecord() {
        var e = new TestMbShorthand();
        var messages = run(e.let("r", exitAcrossRecord(e, false, true)), logStr(e, e.v("r")));
        assertIterableEquals(TList.of("9"), messages);
    }

    @Test
    public void test00210DroppableElementBeforeExitAcrossTuple() {
        var e = new TestMbShorthand();
        var messages = run(e.let("r", exitAcrossTuple(e, false)), logStr(e, e.v("r")));
        assertIterableEquals(TList.of("1"), messages);
    }

    @Test
    public void test00211DroppableElementDroppedByExitAcrossTuple() {
        var e = new TestMbShorthand();
        var messages = run(e.let("r", exitAcrossTuple(e, true)), logStr(e, e.v("r")));
        assertIterableEquals(TList.of("9"), messages);
    }
}
