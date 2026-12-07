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

public final class T0248JoinTest {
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

    private static SourceExpr argField(TestMbShorthand e, String... keys) {
        return e.fld(e.v("arg"), keys);
    }

    private static SourceExpr reinterpretAs(TestMbShorthand e, SourceExpr type) {
        return e.eresultOk(e.mb.typesCodeValue(), e.mb.evalRetag(argField(e, "loc"), argField(e, "cv"), type));
    }

    private static SourceExpr mark(TestMbShorthand e, String suffix) {
        return e.push(e.fld(e.v("inner"), "trace"), e.cat(e.fld(e.v("inner"), "name"), e.s(suffix)));
    }

    private static SourceExpr hasStringAspect(TestMbShorthand e, SourceExpr subject) {
        var mb = e.mb;
        return e.fld(
                e.pipe(
                        subject,
                        e.fld(mb.evalType(), "aspect"),
                        e.rec(e.p("xx", argField(e, "xx")), e.p("key", mb.evalAspectStringDynamic()))),
                "is_some");
    }

    private static TList<SourceExpr> arrivalType(TestMbShorthand e, String name, SourceExpr mergeBody) {
        var mb = e.mb;
        var o = "o_" + name;
        return TList.of(
                e.let(o, e.defObject(e.v("d"), name)),
                e.objectImpl(
                        e.v(o),
                        e.rec(
                                e.p("name", mb.typesString()),
                                e.p("trace", e.strListType()),
                                e.p("merge_to", mb.evalType()))),
                e.implInterface(
                        e.v(o),
                        mb.evalType(),
                        e.p("artifact_exporter", mb.artifactExporterImpl(o)),
                        e.p("desc", e.s(name)),
                        e.p("aspect", mb.aspectDelegateDynamic(mb.typesString())),
                        e.p("can_cast_from", hasStringAspect(e, argField(e, "source_type"))),
                        e.p("cast_from", e.seq(mark(e, " entered"), e.ret(reinterpretAs(e, e.v("outer"))))),
                        e.p("can_cast_to", hasStringAspect(e, argField(e, "dest_type"))),
                        e.p("cast_to", e.seq(mark(e, " cast"), e.ret(reinterpretAs(e, argField(e, "dest_type"))))),
                        e.p("merge", mergeBody),
                        e.p("underlying", e.v("outer")),
                        e.p("value_of_underlying", argField(e, "underlying")),
                        e.p("is_equal", e.b(false))));
    }

    private static SourceExpr arrivalInstance(TestMbShorthand e, String constructor, String name) {
        return e.call(
                e.fld(e.v("ns"), constructor),
                e.rec(e.p("name", e.s(name)), e.p("trace", e.v("trace")), e.p("merge_to", e.mb.typesString())));
    }

    private static SourceExpr typed(TestMbShorthand e, String value, String typeKey) {
        return e.mb.as(e.mb.as(e.s(value), e.mb.typesString()), e.fld(e.v("ts"), typeKey));
    }

    private static SourceExpr arrivalTypes(TestMbShorthand e, SourceExpr mergeBody) {
        var parts = new TList<SourceExpr>();
        parts.add(e.let("d", e.define()));
        parts.addAll(arrivalType(e, "Left", mergeBody));
        parts.addAll(arrivalType(e, "Right", mergeBody));
        parts.add(e.finish(e.v("d")));
        parts.add(e.ret(e.rec(e.p("left", e.fld(e.v("o_Left"), "new")), e.p("right", e.fld(e.v("o_Right"), "new")))));
        return e.lower(e.seq(
                e.let("trace", e.strList()),
                e.let("ns", e.lower(e.seq(parts.toArray(SourceExpr[]::new)))),
                e.ret(e.rec(
                        e.p("a", arrivalInstance(e, "left", "a")),
                        e.p("b", arrivalInstance(e, "right", "b")),
                        e.p("trace", e.v("trace"))))));
    }

    @Test
    public void test00600InLanguageMergeDrivesTheLanding() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var messages = run(
                e.let(
                        "ts",
                        arrivalTypes(
                                e,
                                e.seq(
                                        mark(e, " merged"),
                                        e.ret(e.eresultOk(mb.evalType(), e.fld(e.v("inner"), "merge_to")))))),
                e.let("r", e.ifElse(dynTrue(mb), typed(e, "x", "a"), typed(e, "y", "b"))),
                e.call(mb.log(), e.v("r")),
                e.call(mb.log(), e.join(e.fld(e.v("ts"), "trace"), ",")));
        assertIterableEquals(TList.of("x", "a entered,b entered,a merged,a cast,b cast"), messages);
    }

    @Test
    public void test00610InLanguageMergeDefaultWithNoOtherTypesRefused() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var mergeDefaultWithNoOthers = e.ret(e.call(
                mb.builtin("eval", "type_merge_default"),
                e.rec(
                        e.p("xx", argField(e, "xx")),
                        e.p("loc", argField(e, "loc")),
                        e.p("self", e.v("outer")),
                        e.p("others", e.listNew(mb.evalType())))));
        assertRefused(
                e.let("ts", arrivalTypes(e, mergeDefaultWithNoOthers)),
                e.let("r", e.ifElse(dynTrue(mb), typed(e, "x", "a"), typed(e, "y", "b"))),
                e.call(mb.log(), e.v("r")));
    }
}
