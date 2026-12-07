package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertIterableEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import compilerxyz.main.eval.value.ValueDynamic;
import compilerxyz.main.eval.value.ValueDynamicSource;
import compilerxyz.main.eval.value.string.TypeStringDynamic;
import compilerxyz.main.gen.GenType;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import org.junit.jupiter.api.Test;

public final class T0273TypeUnderlyingTest {
    static SourceExpr argField(TestMbShorthand e, String... keys) {
        return e.fld(e.v("arg"), keys);
    }

    static SourceExpr wrappedOf(TestMbShorthand e, String method) {
        return e.pipe(e.fld(e.v("inner"), "wrapped"), e.fld(e.mb.evalValue(), method), e.tup());
    }

    static SourceExpr typeMethod(TestMbShorthand e, SourceExpr type, String method, SourceExpr arg) {
        return e.pipe(type, e.fld(e.mb.evalType(), method), arg);
    }

    static SourceExpr valueOfUnderlying(TestMbShorthand e, SourceExpr type, SourceExpr underlying) {
        return typeMethod(
                e, type, "value_of_underlying", e.rec(e.p("xx", argField(e, "xx")), e.p("underlying", underlying)));
    }

    @Test
    public void test00000WrapperTypeBuildsItsValueFromTheUnderlyingRegister() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var wrapConstructor = e.lower(e.seq(
                e.let("d", e.define()),
                e.let("o_wrap", e.defObject(e.v("d"), "Wrap")),
                e.objectImpl(e.v("o_wrap"), e.rec(e.p("wrapped", mb.evalValue()))),
                e.implInterface(
                        e.v("o_wrap"),
                        mb.evalValue(),
                        e.p("artifact_exporter", e.optNone(mb.builtin("eval", "artifact_exporter"))),
                        e.p("type", wrappedOf(e, "type")),
                        e.p("underlying", wrappedOf(e, "underlying"))),
                e.finish(e.v("d")),
                e.ret(e.fld(e.v("o_wrap"), "new"))));
        var canCastFrom = typeMethod(
                e,
                typeMethod(e, e.v("outer"), "underlying", e.tup()),
                "is_equal",
                e.rec(e.p("xx", argField(e, "xx")), e.p("other", argField(e, "source_type"))));
        var cvValue = e.fld(e.call(argField(e, "cv", "value"), e.tup()), "value");
        var wrapped = valueOfUnderlying(e, e.v("outer"), valueOfUnderlying(e, mb.typesString(), cvValue));
        var castFrom = e.eresultOk(
                mb.typesCodeValue(),
                e.call(mb.evalCodeValue(), e.rec(e.p("code", argField(e, "cv", "code")), e.p("value", wrapped))));
        var wrapTypeConstructor = e.lower(e.seq(
                e.let("wrap_new", wrapConstructor),
                e.let("d", e.define()),
                e.let("o_wt", e.defObject(e.v("d"), "WrapT")),
                e.objectImpl(e.v("o_wt"), e.tup()),
                e.implInterface(
                        e.v("o_wt"),
                        mb.evalType(),
                        e.p("artifact_exporter", mb.artifactExporterImpl("o_wt")),
                        e.p("desc", e.s("WrapT")),
                        e.p("aspect", e.optNone(mb.typesAspect())),
                        e.p("can_cast_from", canCastFrom),
                        e.p("cast_from", castFrom),
                        e.p("can_cast_to", e.b(false)),
                        e.p("cast_to", mb.panic(e.s("WrapT.cast_to unreachable"))),
                        e.p("merge", mb.typeMergeDefault()),
                        e.p("is_equal", e.b(false)),
                        e.p("underlying", mb.typesString()),
                        e.p(
                                "value_of_underlying",
                                e.call(e.lowerV("wrap_new"), e.rec(e.p("wrapped", argField(e, "underlying")))))),
                e.finish(e.v("d")),
                e.ret(e.fld(e.v("o_wt"), "new"))));
        var wrapType = e.lower(e.seq(e.let("wt_new", wrapTypeConstructor), e.ret(e.call(e.v("wt_new"), e.tup()))));
        var modules = new TMap<String, SourceModule>();
        modules.put(
                "main",
                new SourceModule.V1(TList.of(
                        e.let("wt", wrapType),
                        e.let("w", mb.as(e.dstr("x"), e.v("wt"))),
                        e.call(mb.log(), e.v("w")),
                        e.call(mb.log(), e.cat(e.dstr("plain "), mb.as(e.dstr("y"), e.v("wt")))),
                        e.call(
                                mb.log(),
                                e.cat(
                                        e.dstr("under "),
                                        typeMethod(
                                                e,
                                                typeMethod(e, e.v("wt"), "underlying", e.tup()),
                                                "desc",
                                                e.tup()))))));
        var messages = T0130DropThrowTest.messages(T0130DropThrowTest.compileOk(modules));
        assertIterableEquals(TList.of("x", "plain y", "under dynamic string"), messages, () -> "got logs=" + messages);
    }

    @Test
    public void test00100PlainTypesAreTheirOwnUnderlying() {
        var string = new TypeStringDynamic();
        assertSame(string, string.typeUnderlying());
        var object = GenType.dynamicType();
        assertSame(object, object.typeUnderlying());
        var dynamic = new ValueDynamic(new ValueDynamicSource.Constant("x"), string);
        assertSame(dynamic, dynamic.valueUnderlying());
    }
}
