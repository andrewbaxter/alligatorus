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

    private static SourceExpr logging(TestMbShorthand e, String tag, double value) {
        var mb = e.mb;
        return mb.labeled("eff", e.seq(e.call(mb.log(), e.s(tag)), mb.return_("eff", lng(mb, value))));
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

    @Test
    public void test00030LoggingFieldBeforeLabeledField() {
        var e = new TestMbShorthand();
        var messages = run(
                e.let("r", e.rec(e.p("st", logging(e, "st", 5)), e.p("lvl", earlyReturn(e)))),
                logStr(e, e.fld(e.v("r"), "st")),
                logStr(e, e.fld(e.v("r"), "lvl")));
        assertIterableEquals(TList.of("st", "5", "1"), messages);
    }

    @Test
    public void test00031LoggingElementBeforeLabeledElement() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var messages = run(
                e.let("r", e.tup(logging(e, "st", 5), earlyReturn(e))),
                logStr(e, mb.field(e.v("r"), mb.num(0))),
                logStr(e, mb.field(e.v("r"), mb.num(1))));
        assertIterableEquals(TList.of("st", "5", "1"), messages);
    }

    @Test
    public void test00032ConstantFieldsAroundLoggingFieldBeforeLabeledField() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var messages = run(
                e.let(
                        "r",
                        e.rec(
                                e.p("c", e.dstr("c")),
                                e.p("st", logging(e, "st", 6)),
                                e.p("n", lng(mb, 7)),
                                e.p("lvl", earlyReturn(e)))),
                e.call(mb.log(), e.fld(e.v("r"), "c")),
                logStr(e, e.fld(e.v("r"), "st")),
                logStr(e, e.fld(e.v("r"), "n")),
                logStr(e, e.fld(e.v("r"), "lvl")));
        assertIterableEquals(TList.of("st", "c", "6", "7", "1"), messages);
    }

    @Test
    public void test00033LoggingFieldsBeforeLabeledFieldRunInSourceOrder() {
        var e = new TestMbShorthand();
        var messages = run(
                e.let(
                        "r",
                        e.rec(
                                e.p("a", logging(e, "a", 1)),
                                e.p("b", logging(e, "b", 2)),
                                e.p("lvl", earlyReturn(e)),
                                e.p("c", logging(e, "c", 3)))),
                logStr(e, e.fld(e.v("r"), "c")));
        assertIterableEquals(TList.of("a", "b", "c", "3"), messages);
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

    private static SourceExpr exitAcrossRecordLogging(TestMbShorthand e, boolean exits) {
        var mb = e.mb;
        return mb.labeled(
                "m",
                e.seq(
                        e.let(
                                "inner",
                                e.rec(
                                        e.p("st", stWithList(e, false)),
                                        e.p("note", logging(e, "note", 5)),
                                        e.p("lvl", lvlExiting(e, exits)))),
                        mb.return_("m", e.fld(e.v("inner"), "lvl"))));
    }

    @Test
    public void test00207LoggingFieldBeforeExitAcrossRecord() {
        var e = new TestMbShorthand();
        var messages = run(e.let("r", exitAcrossRecordLogging(e, false)), logStr(e, e.v("r")));
        assertIterableEquals(TList.of("note", "1"), messages);
    }

    @Test
    public void test00208LoggingFieldDroppedByExitAcrossRecord() {
        var e = new TestMbShorthand();
        var messages = run(e.let("r", exitAcrossRecordLogging(e, true)), logStr(e, e.v("r")));
        assertIterableEquals(TList.of("note", "9"), messages);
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

    private static SourceExpr unionType(TestMbShorthand e) {
        return e.fld(e.v("u"), "type");
    }

    private static SourceExpr mapTypeOf(TestMbShorthand e, SourceExpr valueType) {
        return e.mapType(e.mb.typesString(), valueType);
    }

    private static TList<String> runUnionMapType(TestMbShorthand e, SourceExpr literal, SourceExpr ref) {
        return runUnionMapType(e, TList.of(), literal, ref);
    }

    private static TList<String> runUnionMapType(
            TestMbShorthand e, TList<SourceExpr> defs, SourceExpr literal, SourceExpr ref) {
        var mb = e.mb;
        var body = new TList<SourceExpr>();
        body.add(e.let("d", e.define()));
        body.add(e.let("u", e.callM0(e.v("d"), "union")));
        body.addAll(defs);
        body.add(e.let(
                "v_str",
                e.callM(e.v("u"), "variant", e.rec(e.p("tag", e.s("str")), e.p("type_ref", mb.typesString())))));
        body.add(e.let(
                "v_map",
                e.callM(
                        e.v("u"),
                        "variant",
                        e.rec(e.p("tag", e.s("map")), e.p("type_ref", mapTypeOf(e, unionType(e)))))));
        body.add(e.let("r", literal));
        body.add(e.finish(e.v("d")));
        body.add(e.ret(
                e.rec(e.p("type", unionType(e)), e.p("str", e.v("v_str")), e.p("map", e.v("v_map")), e.p("ref", ref))));
        var lowered = e.lower(e.seq(body.toArray(SourceExpr[]::new)));
        return run(
                e.let("vt", lowered),
                e.let(
                        "m",
                        e.mapNew(
                                mb.typesString(),
                                e.fld(e.v("vt"), "type"),
                                e.p("k", e.call(e.fld(e.v("vt"), "str"), e.dstr("hi"))))),
                e.let("_", e.call(e.fld(e.v("vt"), "map"), e.v("m"))),
                e.let("m2", mb.as(e.v("m"), e.fld(e.v("vt"), "ref"))),
                e.let("got", e.callM(e.v("m2"), "get", e.dstr("k"))),
                e.matchOf(
                        e.v("got"),
                        "y",
                        e.p("str", e.call(mb.log(), e.v("y"))),
                        e.p("map", e.call(mb.log(), e.dstr("map")))));
    }

    @Test
    public void test00300MapTypeOfFieldReadInRecordField() {
        var e = new TestMbShorthand();
        var literal = e.rec(e.p("tag", e.s("map")), e.p("type_ref", mapTypeOf(e, unionType(e))));
        assertIterableEquals(TList.of("hi"), runUnionMapType(e, literal, e.fld(e.v("r"), "type_ref")));
    }

    @Test
    public void test00301MapTypeOfMethodResultInRecordField() {
        var e = new TestMbShorthand();
        var literal =
                e.rec(e.p("tag", e.s("map")), e.p("type_ref", mapTypeOf(e, e.callM(e.v("tm"), "get", e.dstr("t")))));
        var defs = TList.<SourceExpr>of(
                e.let("tm", e.mapNew(e.mb.typesString(), e.mb.evalType(), e.p("t", unionType(e)))));
        assertIterableEquals(TList.of("hi"), runUnionMapType(e, defs, literal, e.fld(e.v("r"), "type_ref")));
    }

    @Test
    public void test00302MapTypeOfFieldReadNestedTwoDeep() {
        var e = new TestMbShorthand();
        var literal = e.rec(e.p("outer", e.rec(e.p("tag", e.s("map")), e.p("type_ref", mapTypeOf(e, unionType(e))))));
        assertIterableEquals(TList.of("hi"), runUnionMapType(e, literal, e.fld(e.v("r"), "outer", "type_ref")));
    }

    @Test
    public void test00303MapTypeOfFieldReadAfterDroppableField() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var literal =
                e.rec(e.p("xs", e.listNew(mb.typesLong(), lng(mb, 5))), e.p("type_ref", mapTypeOf(e, unionType(e))));
        assertIterableEquals(TList.of("hi"), runUnionMapType(e, literal, e.fld(e.v("r"), "type_ref")));
    }

    @Test
    public void test00304MapTypeOfFieldReadBeforeLabeledExit() {
        var e = new TestMbShorthand();
        var literal = e.rec(e.p("type_ref", mapTypeOf(e, unionType(e))), e.p("lvl", earlyReturn(e)));
        assertIterableEquals(TList.of("hi"), runUnionMapType(e, literal, e.fld(e.v("r"), "type_ref")));
    }

    @Test
    public void test00305MapTypeOfFieldReadBetweenDroppableAndLabeledExit() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var literal = e.rec(
                e.p("xs", e.listNew(mb.typesLong(), lng(mb, 5))),
                e.p("type_ref", mapTypeOf(e, unionType(e))),
                e.p("lvl", earlyReturn(e)));
        assertIterableEquals(TList.of("hi"), runUnionMapType(e, literal, e.fld(e.v("r"), "type_ref")));
    }

    @Test
    public void test00310MapTypeOfFieldReadInTupleElement() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var literal = e.tup(e.s("map"), mapTypeOf(e, unionType(e)));
        assertIterableEquals(TList.of("hi"), runUnionMapType(e, literal, mb.field(e.v("r"), mb.num(1))));
    }
}
