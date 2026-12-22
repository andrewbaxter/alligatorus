package compilerxyz.main.tests;

import static compilerxyz.main.tests.T0130DropThrowTest.compileOk;
import static compilerxyz.main.tests.T0130DropThrowTest.makeCanaryInstance;
import static compilerxyz.main.tests.T0130DropThrowTest.messages;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;

import compilerxyz.main.gen.GenBindingSlot;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import org.junit.jupiter.api.Test;

public final class T0271BindingSlotRetypeTest {
    @Test
    public void test00000RetypeIsTheMethodOfBindingSlot() {
        var names = new TList<String>();
        for (var m : GenBindingSlot.link().methods()) names.add(m.langName());
        assertIterableEquals(TList.of("retype"), names, () -> "got methods=" + names);
    }

    @Test
    public void test00100ParameterBindsThroughRetypedSlot() {
        var e = new TestMbShorthand();
        var arg = e.v("arg");
        var retyped = e.pipe(
                e.fld(arg, "slot"),
                e.fld(e.evalBuiltin("binding_slot"), "retype"),
                e.rec(e.p("xx", e.fld(arg, "xx")), e.p("type", e.mb.typesString())));
        var dynamicSlot = e.call(e.mb.mustReinterpret(), e.tup(retyped, e.evalBuiltin("binding_slot_dynamic")));
        var binding = e.call(
                e.evalBuiltin("binding_dynamic"),
                e.rec(e.p("dynamic_key", e.fld(dynamicSlot, "id")), e.p("type", e.v("outer"))));
        var canary = makeCanaryInstance(e.mb, "Canary", "dropped", binding);
        var func = e.lower(e.seq(
                e.let("canary", e.mb.importExpr(e.s("lib"))),
                e.let("d", e.define()),
                e.let("nfr", e.defFunc(e.v("d"), "f")),
                e.funcImpl(
                        e.v("nfr"),
                        e.v("canary"),
                        e.mb.optNoneType(),
                        e.mb.optNoneType(),
                        e.stage(e.seq(e.let("p", e.v("arg")), e.call(e.mb.log(), e.s("in_f"))))),
                e.finish(e.v("d")),
                e.ret(e.fld(e.v("nfr"), "func"))));
        var modules = new TMap<String, SourceModule>();
        modules.put("lib", new SourceModule.V1(TList.of(e.let("canary", e.lower(canary)), e.ret(e.v("canary")))));
        modules.put(
                "main",
                new SourceModule.V1(TList.of(
                        e.let("f", func),
                        e.let("canary", e.mb.importExpr(e.s("lib"))),
                        e.call(e.v("f"), e.mb.as(e.dstr("X"), e.v("canary"))),
                        e.call(e.mb.log(), e.s("after")))));
        var messages = messages(compileOk(modules));
        assertIterableEquals(TList.of("in_f", "dropped", "after"), messages, () -> "got logs=" + messages);
    }

    @Test
    public void test00200SourceObjectImplementsBindingSlot() {
        var e = new TestMbShorthand();
        var slotType = e.lower(e.seq(
                e.let("d", e.define()),
                e.let("w", e.defObject(e.v("d"), "slot")),
                e.objectImpl(e.v("w"), e.mb.typesString()),
                e.implInterface(
                        e.v("w"),
                        e.evalBuiltin("binding_slot"),
                        e.p("retype", e.call(e.lower(e.fld(e.v("w"), "new")), e.dstr("retyped")))),
                e.finish(e.v("d")),
                e.ret(e.fld(e.v("w"), "type"))));
        var modules = new TMap<String, SourceModule>();
        modules.put(
                "main",
                new SourceModule.V1(
                        TList.of(e.let("slot", slotType), e.call(e.mb.log(), e.s("defined")), e.ret(e.v("slot")))));
        var messages = messages(compileOk(modules));
        assertIterableEquals(TList.of("defined"), messages, () -> "got logs=" + messages);
    }
}
