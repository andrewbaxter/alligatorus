package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertIterableEquals;

import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import org.junit.jupiter.api.Test;

public final class T0262MatchFallbackUnnarrowedTest {
    static SourceExpr argField(TestMbShorthand e, String... keys) {
        return e.fld(e.v("arg"), keys);
    }

    static SourceExpr optionType(TestMbShorthand e) {
        return e.mb.call(e.mb.typesOption(), e.mb.typesString());
    }

    static SourceExpr aspectUnion(TestMbShorthand e) {
        return e.evalBuiltin("aspect_union");
    }

    static SourceExpr aspectSome(TestMbShorthand e, SourceExpr aspect) {
        return e.mb.call(e.fld(e.mb.call(e.mb.typesOption(), e.mb.typesAspect()), "some"), aspect);
    }

    static SourceExpr optionUnion(TestMbShorthand e, String method) {
        var receiver = e.fld(
                e.mb.call(e.mb.evalAspectLookup(), e.tup(optionType(e), aspectUnion(e), argField(e, "xx"))), "value");
        return e.pipe(
                receiver,
                e.fld(aspectUnion(e), method),
                e.rec(
                        e.p("xx", argField(e, "xx")),
                        e.p("loc", argField(e, "loc")),
                        e.p("base", e.mb.evalRetag(argField(e, "loc"), argField(e, "base"), optionType(e))),
                        e.p("variant_index", argField(e, "variant_index"))));
    }

    static SourceExpr variant(TestMbShorthand e, String key, SourceExpr type) {
        return e.call(e.evalBuiltin("aspect_union_variant"), e.rec(e.p("key", e.s(key)), e.p("type", type)));
    }

    static SourceExpr matchSome(TestMbShorthand e, SourceExpr option) {
        return e.mb.matchOf(
                e.mb.as(option, e.v("view")),
                e.s("_"),
                TList.of(new TestMb.Branch(e.s("some"), e.call(e.mb.log(), e.dstr("some")))),
                Opt.some(e.call(e.mb.log(), e.dstr("fallback"))));
    }

    static SourceExpr optionView(TestMbShorthand e, SourceExpr active, SourceExpr narrow, SourceExpr bind) {
        var mb = e.mb;
        var aspect = mb.ifOf(
                TList.of(
                        new TestMb.Branch(
                                mb.operatorEq(argField(e, "key"), e.evalBuiltin("aspect_union_id")),
                                aspectSome(e, e.v("outer"))),
                        new TestMb.Branch(
                                mb.operatorEq(argField(e, "key"), mb.evalAspectBindId()), aspectSome(e, e.v("outer"))),
                        new TestMb.Branch(
                                mb.operatorEq(argField(e, "key"), mb.evalAspectBindDynamicId()),
                                aspectSome(e, e.v("outer"))),
                        new TestMb.Branch(
                                mb.operatorEq(argField(e, "key"), mb.evalAspectDynamicId()),
                                aspectSome(
                                        e,
                                        mb.call(
                                                mb.mustReinterpret(),
                                                e.tup(
                                                        e.fld(
                                                                mb.call(
                                                                        mb.evalAspectLookup(),
                                                                        e.tup(
                                                                                optionType(e),
                                                                                mb.evalAspectDynamic(),
                                                                                argField(e, "xx"))),
                                                                "value"),
                                                        mb.typesAspect()))))),
                Opt.some(e.optNone(mb.typesAspect())));
        var canCastFrom = e.pipe(
                optionType(e),
                e.fld(mb.evalType(), "is_equal"),
                e.rec(e.p("xx", argField(e, "xx")), e.p("other", argField(e, "source_type"))));
        var emptyRecord = e.call(mb.builtin("types", "record"), e.mapNew(mb.typesConstkey(), mb.evalType()));
        var constructor = e.lower(e.seq(
                e.let("d", e.define()),
                e.let("o_view", e.defObject(e.v("d"), "OptionView")),
                e.objectImpl(e.v("o_view"), e.rec(e.p("name", mb.typesString()))),
                e.implInterface(
                        e.v("o_view"),
                        mb.evalType(),
                        e.p("artifact_exporter", mb.artifactExporterImpl("o_view")),
                        e.p("desc", e.s("OptionView")),
                        e.p("aspect", aspect),
                        e.p("can_cast_from", canCastFrom),
                        e.p(
                                "cast_from",
                                e.eresultOk(
                                        mb.typesCodeValue(),
                                        mb.evalRetag(argField(e, "loc"), argField(e, "cv"), e.v("outer")))),
                        e.p("can_cast_to", e.b(false)),
                        e.p("cast_to", mb.panic(e.s("OptionView.cast_to unreachable"))),
                        e.p("merge", mb.typeMergeDefault()),
                        e.p("underlying", e.v("outer")),
                        e.p("value_of_underlying", argField(e, "underlying")),
                        e.p("is_equal", e.b(false))),
                e.implInterface(
                        e.v("o_view"),
                        aspectUnion(e),
                        e.p(
                                "variants",
                                e.seq(
                                        e.let("variants", e.listNew(mb.builtin("types", "aspect_union_variant"))),
                                        e.push(e.v("variants"), variant(e, "some", mb.typesString())),
                                        e.push(e.v("variants"), variant(e, "none", emptyRecord)),
                                        e.ret(e.v("variants")))),
                        e.p("test", optionUnion(e, "test")),
                        e.p("extract", optionUnion(e, "extract")),
                        e.p("active", active),
                        e.p("fallback_allowed", e.b(true)),
                        e.p("narrow", narrow)),
                e.implInterface(e.v("o_view"), mb.evalAspectBind(), e.p("bind", bind)),
                e.implInterface(
                        e.v("o_view"),
                        mb.evalAspectBindDynamic(),
                        e.p(
                                "bind_dynamic",
                                mb.delegateAspect(
                                        optionType(e), mb.evalAspectBindDynamic(), "bind_dynamic", "xx", "loc", "cv"))),
                e.finish(e.v("d")),
                e.ret(e.rec(e.p("view", e.fld(e.v("o_view"), "new"))))));
        return e.lower(e.seq(
                e.let("ns", constructor), e.ret(e.call(e.fld(e.v("ns"), "view"), e.rec(e.p("name", e.s("view")))))));
    }

    @Test
    public void test00000FallbackOfAnUnnarrowableUnionBindsTheValue() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var view = optionView(
                e,
                e.b(true),
                e.eresultOk(mb.typesCodeValue(), argField(e, "base")),
                mb.delegateAspect(optionType(e), mb.evalAspectBind(), "bind", "xx", "loc", "cv"));
        var modules = new TMap<String, SourceModule>();
        modules.put(
                "main",
                new SourceModule.V1(TList.of(
                        e.let("view", view),
                        matchSome(e, e.optSome(e.mb.typesString(), e.dstr("x"))),
                        matchSome(e, e.optNone(e.mb.typesString())))));
        var messages = T0130DropThrowTest.messages(T0130DropThrowTest.compileOk(modules));
        assertIterableEquals(TList.of("some", "fallback"), messages, () -> "got logs=" + messages);
    }
}
