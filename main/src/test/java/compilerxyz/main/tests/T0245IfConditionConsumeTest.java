package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertIterableEquals;

import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import org.junit.jupiter.api.Test;

public final class T0245IfConditionConsumeTest {
    private static SourceExpr argField(TestMbShorthand e, String... keys) {
        return e.fld(e.v("arg"), keys);
    }

    private static SourceExpr codevalueAs(TestMbShorthand e, SourceExpr type) {
        return e.eresultOk(e.mb.typesCodeValue(), e.mb.evalRetag(argField(e, "loc"), argField(e, "cv"), type));
    }

    private static SourceExpr mark(TestMbShorthand e, String suffix) {
        return e.push(e.fld(e.v("inner"), "trace"), e.cat(e.fld(e.v("inner"), "name"), e.s(suffix)));
    }

    private static TList<SourceExpr> tracingType(
            TestMbShorthand e, String definer, String name, SourceExpr aspect, SourceExpr castFrom, SourceExpr castTo) {
        var mb = e.mb;
        var o = "o_" + name;
        return TList.of(
                e.let(o, e.defObject(e.v(definer), name)),
                e.objectImpl(e.v(o), e.rec(e.p("name", mb.typesString()), e.p("trace", e.strListType()))),
                e.implInterface(
                        e.v(o),
                        mb.evalType(),
                        e.p("artifact_exporter", mb.artifactExporterImpl(o)),
                        e.p("desc", e.s(name)),
                        e.p("aspect", aspect),
                        e.p("can_cast_from", e.b(true)),
                        e.p("cast_from", castFrom),
                        e.p("can_cast_to", e.b(true)),
                        e.p("cast_to", castTo),
                        e.p("merge", e.mb.typeMergeDefault()),
                        e.p("underlying", e.v("outer")),
                        e.p("value_of_underlying", e.fld(e.v("arg"), "underlying")),
                        e.p("is_equal", e.b(false))));
    }

    private static SourceExpr instance(TestMbShorthand e, String constructor, String name) {
        return e.call(e.fld(e.v("ns"), constructor), e.rec(e.p("name", e.s(name)), e.p("trace", e.v("trace"))));
    }

    private static SourceExpr condition(TestMbShorthand e, String typeKey, boolean value) {
        return e.mb.as(e.mb.as(e.b(value), e.mb.typesBool()), e.fld(e.v("ts"), typeKey));
    }

    private static SourceExpr arm(TestMbShorthand e, String name) {
        return e.seq(
                e.mb.bind("_", e.mb.as(e.s("mark"), e.fld(e.v("ts"), name))),
                e.call(e.mb.log(), e.mb.as(e.s(name + " ran"), e.mb.typesString())));
    }

    @Test
    public void test00000ConditionsConsumedOnceBeforeArms() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var constructorParts = new TList<SourceExpr>();
        constructorParts.add(e.let("d", e.define()));
        constructorParts.addAll(tracingType(
                e,
                "d",
                "Cond",
                mb.aspectDelegateDynamic(mb.typesBool()),
                codevalueAs(e, e.v("outer")),
                e.seq(mark(e, " consumed"), e.ret(codevalueAs(e, mb.typesBool())))));
        constructorParts.addAll(tracingType(
                e,
                "d",
                "Mark",
                e.optNone(mb.typesAspect()),
                e.seq(mark(e, " evaluated"), e.ret(e.eresultOk(mb.typesCodeValue(), argField(e, "cv")))),
                mb.panic(e.s("Mark.cast_to unreachable"))));
        constructorParts.add(e.finish(e.v("d")));
        constructorParts.add(e.ret(
                e.rec(e.p("cond", e.fld(e.v("o_Cond"), "new")), e.p("mark", e.fld(e.v("o_Mark"), "new")))));
        var tracingTypes = e.lower(e.seq(
                e.let("trace", e.strList()),
                e.let("ns", e.lower(e.seq(constructorParts.toArray(SourceExpr[]::new)))),
                e.ret(e.rec(
                        e.p("c1", instance(e, "cond", "c1")),
                        e.p("c2", instance(e, "cond", "c2")),
                        e.p("arm1", instance(e, "mark", "arm1")),
                        e.p("arm2", instance(e, "mark", "arm2")),
                        e.p("else", instance(e, "mark", "else")),
                        e.p("trace", e.v("trace"))))));
        var modules = new TMap<String, SourceModule>();
        modules.put(
                "main",
                new SourceModule.V1(TList.of(
                        e.let("ts", tracingTypes),
                        mb.ifOf(
                                TList.of(
                                        new TestMb.Branch(condition(e, "c1", false), arm(e, "arm1")),
                                        new TestMb.Branch(condition(e, "c2", true), arm(e, "arm2"))),
                                Opt.some(arm(e, "else"))),
                        e.call(mb.log(), e.join(e.fld(e.v("ts"), "trace"), ",")))));
        var res = T0130DropThrowTest.compileOk(modules);
        var messages = T0130DropThrowTest.messages(res);
        assertIterableEquals(
                TList.of("arm2 ran", "c1 consumed,c2 consumed,arm1 evaluated,arm2 evaluated,else evaluated"),
                messages,
                () -> "got logs=" + messages);
    }
}
