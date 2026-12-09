package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;

import compilerxyz.main.eval.ExprErr;
import compilerxyz.main.langhelp.Compile;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

public final class T0244AspectReferenceTest {
    private static final String REF = "reference_kind_ref";
    private static final String MUT = "reference_kind_mut";

    private static SourceExpr aspectRef(TestMbShorthand e) {
        return e.mb.builtin("eval", "aspect_reference");
    }

    private static SourceExpr xx(TestMbShorthand e) {
        return e.fld(e.v("arg"), "xx");
    }

    private static SourceExpr loc(TestMbShorthand e) {
        return e.fld(e.v("arg"), "loc");
    }

    private static SourceExpr kind(TestMbShorthand e, String kind) {
        return e.call(e.mb.builtin("eval", kind), e.tup());
    }

    private static SourceExpr cveValue(TestMbShorthand e, SourceExpr cve) {
        return e.fld(e.call(e.fld(cve, "value"), e.tup()), "value");
    }

    private static SourceExpr aspectCall(TestMbShorthand e, String method, TestMbShorthand.P... args) {
        var fields = new TList<TestMbShorthand.P>();
        fields.add(e.p("xx", xx(e)));
        fields.add(e.p("loc", loc(e)));
        for (var a : args) fields.add(a);
        return e.pipe(e.v("asp"), e.fld(aspectRef(e), method), e.rec(fields.toArray(TestMbShorthand.P[]::new)));
    }

    private static SourceExpr bindEr(
            TestMbShorthand e, String key, SourceExpr base, Function<SourceExpr, SourceExpr> k) {
        return e.mb.matchEr(base, key, k.apply(e.v(key)), errs -> e.eresultErrs(e.mb.typesCodeValue(), errs));
    }

    private static SourceExpr constInt(TestMbShorthand e, double value) {
        return e.call(
                e.mb.builtin("eval", "const_eval"),
                e.rec(
                        e.p("xx", xx(e)),
                        e.p("loc", loc(e)),
                        e.p("staged", e.stage(e.mb.as(e.n(value), e.mb.typesInt())))));
    }

    private static SourceExpr codeThenPlace(TestMbShorthand e, SourceExpr code, SourceExpr ref) {
        return bindEr(
                e,
                "after",
                aspectCall(e, "read", e.p("cv", ref)),
                after -> e.eresultOk(
                        e.mb.typesCodeValue(),
                        e.call(e.mb.evalCodeValue(), e.rec(e.p("code", code), e.p("value", cveValue(e, after))))));
    }

    private static void constFunc(TList<SourceExpr> out, TestMbShorthand e, String name, SourceExpr body) {
        var type = e.pipe(cveValue(e, e.fld(e.v("arg"), "argument")), e.fld(e.mb.evalValue(), "type"), e.tup());
        var asp = e.fld(e.call(e.mb.evalAspectLookup(), e.tup(type, aspectRef(e), xx(e))), "value");
        out.add(e.let(name, e.callM(e.v("d"), "const_func", e.s(name))));
        out.add(e.callM(
                e.v(name),
                "impl",
                e.rec(
                        e.p("impl_body", e.stage(e.seq(e.let("asp", asp), e.ret(body)))),
                        e.p("exception_type", e.mb.optNoneType()),
                        e.p("description", e.optNone(e.mb.typesString())))));
    }

    private static SourceExpr readKept(TestMbShorthand e, String kind) {
        return bindEr(
                e,
                "r",
                aspectCall(e, "make", e.p("cv", e.fld(e.v("arg"), "argument")), e.p("kind", kind(e, kind))),
                r -> bindEr(
                        e,
                        "m",
                        aspectCall(e, "materialize", e.p("cv", r), e.p("kind", kind(e, kind))),
                        m -> aspectCall(e, "read", e.p("cv", m))));
    }

    private static SourceExpr writeKept(TestMbShorthand e, String kind, SourceExpr value) {
        return bindEr(
                e,
                "r",
                aspectCall(e, "make", e.p("cv", e.fld(e.v("arg"), "argument")), e.p("kind", kind(e, kind))),
                r -> bindEr(
                        e,
                        "m",
                        aspectCall(e, "materialize", e.p("cv", r), e.p("kind", kind(e, kind))),
                        m -> bindEr(
                                e,
                                "v",
                                value,
                                v -> bindEr(
                                        e,
                                        "code",
                                        aspectCall(e, "write", e.p("cv", m), e.p("value", v)),
                                        code -> codeThenPlace(e, code, m)))));
    }

    private static final TList<String> FUNCS =
            TList.of("shared_read", "keep_mut", "assign_through", "write_kept_shared", "write_kept_mut", "is_place");

    private static TMap<String, SourceModule> modules(Function<TestMbShorthand, TList<SourceExpr>> main) {
        var e = new TestMbShorthand();
        var body = new TList<SourceExpr>();
        body.add(e.let("lib", e.mb.importExpr(e.s("lib"))));
        body.addAll(main.apply(e));
        var le = new TestMbShorthand();
        var exported = new TList<TestMbShorthand.P>();
        for (var f : FUNCS) exported.add(le.p(f, le.fld(le.v(f), "func")));
        var lbody = new TList<SourceExpr>();
        lbody.add(le.let("d", le.define()));
        constFunc(lbody, le, "shared_read", readKept(le, REF));
        constFunc(lbody, le, "keep_mut", readKept(le, MUT));
        constFunc(
                lbody,
                le,
                "assign_through",
                bindEr(
                        le,
                        "r",
                        aspectCall(
                                le, "make", le.p("cv", le.fld(le.v("arg"), "argument")), le.p("kind", kind(le, MUT))),
                        r -> bindEr(
                                le,
                                "v",
                                constInt(le, 7),
                                v -> bindEr(
                                        le,
                                        "code",
                                        aspectCall(le, "write", le.p("cv", r), le.p("value", v)),
                                        code -> codeThenPlace(le, code, r)))));
        constFunc(lbody, le, "write_kept_shared", writeKept(le, REF, constInt(le, 7)));
        constFunc(
                lbody,
                le,
                "write_kept_mut",
                writeKept(
                        le,
                        MUT,
                        le.eresultOk(
                                le.mb.typesCodeValue(),
                                le.call(
                                        le.mb.evalCodeValue(),
                                        le.rec(
                                                le.p("code", le.call(le.mb.builtin("eval", "code_none"), loc(le))),
                                                le.p("value", cveValue(le, le.fld(le.v("arg"), "argument"))))))));
        var isPlaceArgument = le.fld(le.v("arg"), "argument");
        var isPlaceType = le.pipe(cveValue(le, isPlaceArgument), le.fld(le.mb.evalValue(), "type"), le.tup());
        var isPlaceLookup = le.call(le.mb.evalAspectLookup(), le.tup(isPlaceType, aspectRef(le), xx(le)));
        var isPlace = le.pipe(
                le.v("asp"),
                le.fld(aspectRef(le), "is_place"),
                le.rec(le.p("xx", xx(le)), le.p("cv", isPlaceArgument)));
        var isPlaceBody = le.mb.matchOf(
                isPlaceLookup,
                le.mb.str("asp"),
                TList.of(
                        new TestMb.Branch(le.mb.str("some"), le.ifElse(isPlace, constInt(le, 1), constInt(le, 0))),
                        new TestMb.Branch(le.mb.str("none"), constInt(le, 0))),
                Opt.none());
        lbody.add(le.let("is_place", le.callM(le.v("d"), "const_func", le.s("is_place"))));
        lbody.add(le.callM(
                le.v("is_place"),
                "impl",
                le.rec(
                        le.p("impl_body", le.stage(isPlaceBody)),
                        le.p("exception_type", le.mb.optNoneType()),
                        le.p("description", le.optNone(le.mb.typesString())))));
        lbody.add(le.finish(le.v("d")));
        lbody.add(le.ret(le.rec(exported.toArray(TestMbShorthand.P[]::new))));
        var modules = new TMap<String, SourceModule>();
        modules.put("lib", new SourceModule.V1(TList.of(le.ret(le.lower(le.seq(lbody.toArray(SourceExpr[]::new)))))));
        modules.put("main", new SourceModule.V1(body));
        return modules;
    }

    private static TMap<String, SourceModule> mainOnly(Function<TestMbShorthand, TList<SourceExpr>> main) {
        var modules = new TMap<String, SourceModule>();
        modules.put("main", new SourceModule.V1(main.apply(new TestMbShorthand())));
        return modules;
    }

    private static SourceExpr libCall(TestMbShorthand e, String func, SourceExpr arg) {
        return e.call(e.fld(e.v("lib"), func), arg);
    }

    private static SourceExpr dynInt(TestMbShorthand e, double value) {
        return e.mb.as(e.n(value), e.mb.typesInt());
    }

    private static SourceExpr logStr(TestMbShorthand e, SourceExpr value) {
        return e.call(e.mb.log(), e.toStr(value));
    }

    private static void assertCompileFails(TMap<String, SourceModule> modules) {
        var res = Helpers.compile(Helpers.newGx(modules), new SourceSpecAbsolute.Virtual("main"));
        switch (res) {
            case Result.Ok<Compile.CompileResult, TList<ExprErr>> result ->
                throw new AssertionError("expected a compile error");
            case Result.Err<Compile.CompileResult, TList<ExprErr>> result ->
                assertFalse(result.error().isEmpty());
        }
    }

    @Test
    public void test00000SharedReadOfSlotAndObjectValues() {
        var res = T0130DropThrowTest.compileOk(modules(e -> TList.of(
                e.let("x", dynInt(e, 5)),
                logStr(e, libCall(e, "shared_read", e.v("x"))),
                e.let("xl", e.mb.as(e.n(6), e.mb.typesLong())),
                logStr(e, libCall(e, "shared_read", e.v("xl"))),
                e.let("xd", e.mb.as(e.n(1.5), e.typesDouble())),
                logStr(e, libCall(e, "shared_read", e.v("xd"))),
                e.let("xb", T0130DropThrowTest.dynTrue(e.mb)),
                e.let("_", libCall(e, "shared_read", e.v("xb"))),
                e.let("xs", e.dstr("s")),
                e.call(e.mb.log(), libCall(e, "shared_read", e.v("xs"))),
                e.let("xo", e.optSome(e.mb.typesInt(), dynInt(e, 8))),
                e.let("_", libCall(e, "shared_read", e.v("xo"))),
                e.let("xe", e.eresultOk(e.mb.typesString(), e.dstr("x"))),
                e.let("_", libCall(e, "shared_read", e.v("xe"))),
                e.let("xr", e.rec(e.p("a", dynInt(e, 3)))),
                logStr(e, e.fld(libCall(e, "shared_read", e.v("xr")), "a")),
                e.let("xli", e.listNew(e.mb.typesInt(), dynInt(e, 1), dynInt(e, 2))),
                logStr(e, e.fld(libCall(e, "shared_read", e.v("xli")), "len")),
                e.let("xm", e.mapNew(e.mb.typesString(), e.mb.typesString(), e.p("k", e.dstr("v")))),
                e.let("_", libCall(e, "shared_read", e.v("xm"))),
                logStr(e, libCall(e, "shared_read", e.fld(e.v("xr"), "a"))))));
        assertIterableEquals(TList.of("5", "6", "1.5", "s", "3", "2", "3"), T0130DropThrowTest.messages(res));
    }

    @Test
    public void test00010MutOfObjectMaterializesAndFieldWriteReachesIt() {
        var res = T0130DropThrowTest.compileOk(modules(e -> TList.of(
                e.let("r", e.rec(e.p("a", dynInt(e, 5)))),
                e.let("m", libCall(e, "keep_mut", e.v("r"))),
                e.mb.set(e.fld(e.v("m"), "a"), dynInt(e, 9)),
                logStr(e, e.fld(e.v("r"), "a")),
                e.let("l", e.listNew(e.mb.typesInt(), dynInt(e, 1))),
                e.let("ml", libCall(e, "keep_mut", e.v("l"))),
                e.push(e.v("ml"), dynInt(e, 2)),
                logStr(e, e.fld(e.v("l"), "len")))));
        assertIterableEquals(TList.of("9", "2"), T0130DropThrowTest.messages(res));
    }

    @Test
    public void test00015FieldWriteThroughUnboundKeptMutReachesTheObject() {
        var res = T0130DropThrowTest.compileOk(modules(e -> TList.of(
                e.let("r", e.rec(e.p("a", dynInt(e, 5)))),
                e.mb.set(e.fld(libCall(e, "keep_mut", e.v("r")), "a"), dynInt(e, 9)),
                logStr(e, e.fld(e.v("r"), "a")),
                e.let("n", e.rec(e.p("inner", e.rec(e.p("b", dynInt(e, 1)))))),
                e.mb.set(e.fld(e.fld(libCall(e, "keep_mut", e.v("n")), "inner"), "b"), dynInt(e, 4)),
                logStr(e, e.fld(e.fld(e.v("n"), "inner"), "b")))));
        assertIterableEquals(TList.of("9", "4"), T0130DropThrowTest.messages(res));
    }

    @Test
    public void test00017FieldOfATemporaryCompositeReadsButRefusesTheStore() {
        var res = T0130DropThrowTest.compileOk(mainOnly(e -> TList.of(
                logStr(e, e.fld(e.rec(e.p("a", dynInt(e, 1))), "a")),
                logStr(e, e.fld(e.fld(e.rec(e.p("inner", e.rec(e.p("b", dynInt(e, 2))))), "inner"), "b")))));
        assertIterableEquals(TList.of("1", "2"), T0130DropThrowTest.messages(res));
        assertCompileFails(mainOnly(e -> TList.of(e.mb.set(e.fld(e.rec(e.p("a", dynInt(e, 1))), "a"), dynInt(e, 5)))));
        assertCompileFails(mainOnly(e -> TList.of(e.mb.set(
                e.fld(e.fld(e.rec(e.p("inner", e.rec(e.p("b", dynInt(e, 2))))), "inner"), "b"), dynInt(e, 5)))));
    }

    @Test
    public void test00020WriteThroughUnmaterializedMutReachesTheBinding() {
        var res = T0130DropThrowTest.compileOk(modules(e -> TList.of(
                e.let("x", dynInt(e, 5)),
                logStr(e, libCall(e, "assign_through", e.v("x"))),
                logStr(e, e.v("x")),
                e.let("r", e.rec(e.p("a", dynInt(e, 1)))),
                logStr(e, libCall(e, "assign_through", e.fld(e.v("r"), "a"))),
                logStr(e, e.fld(e.v("r"), "a")))));
        assertIterableEquals(TList.of("7", "7", "7", "7"), T0130DropThrowTest.messages(res));
    }

    @Test
    public void test00030MutMaterializeOfSlotValueIsAnError() {
        assertCompileFails(modules(e ->
                TList.of(e.let("x", dynInt(e, 5)), logStr(e, libCall(e, "keep_mut", e.v("x"))))));
        assertCompileFails(modules(e ->
                TList.of(e.let("xs", e.dstr("s")), e.call(e.mb.log(), libCall(e, "keep_mut", e.v("xs"))))));
        assertCompileFails(modules(e -> TList.of(
                e.let("r", e.rec(e.p("a", dynInt(e, 5)))), logStr(e, libCall(e, "keep_mut", e.fld(e.v("r"), "a"))))));
    }

    @Test
    public void test00040WriteThroughMaterializedReferenceIsAnError() {
        assertCompileFails(modules(e ->
                TList.of(e.let("x", dynInt(e, 5)), logStr(e, libCall(e, "write_kept_shared", e.v("x"))))));
        assertCompileFails(modules(e -> TList.of(
                e.let("l", e.listNew(e.mb.typesInt(), dynInt(e, 1))),
                e.let("l2", libCall(e, "write_kept_mut", e.v("l"))))));
    }

    @Test
    public void test00045IsPlaceOfBindingAndPartNotTemporaryOrConstant() {
        var res = T0130DropThrowTest.compileOk(modules(e -> TList.of(
                e.let("x", dynInt(e, 5)),
                logStr(e, libCall(e, "is_place", e.v("x"))),
                e.let("r", e.rec(e.p("a", dynInt(e, 1)))),
                logStr(e, libCall(e, "is_place", e.fld(e.v("r"), "a"))),
                logStr(e, libCall(e, "is_place", e.fld(libCall(e, "keep_mut", e.v("r")), "a"))),
                logStr(e, libCall(e, "is_place", dynInt(e, 5))),
                logStr(e, libCall(e, "is_place", e.intOf(5))))));
        assertIterableEquals(TList.of("1", "1", "1", "0", "0"), T0130DropThrowTest.messages(res));
    }

    @Test
    public void test00050MakeOfATemporaryOrConstantIsAnError() {
        assertCompileFails(modules(e -> TList.of(logStr(e, libCall(e, "shared_read", dynInt(e, 5))))));
        assertCompileFails(modules(e -> TList.of(logStr(e, libCall(e, "shared_read", e.intOf(5))))));
    }
}
