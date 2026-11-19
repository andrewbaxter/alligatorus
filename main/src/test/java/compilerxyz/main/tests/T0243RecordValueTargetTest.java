package compilerxyz.main.tests;

import static compilerxyz.main.tests.T0130DropThrowTest.makeCanaryInstance;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;

import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import java.util.function.BiFunction;
import org.junit.jupiter.api.Test;

public final class T0243RecordValueTargetTest {
    private static final TList<String> TARGET_PANICKING_METHODS = TList.of(
            "cast_exception",
            "initial_bind",
            "lower",
            "source_value",
            "exit_value",
            "exit",
            "land",
            "seq",
            "jump",
            "guarded",
            "exc_cleanup",
            "exit_trampoline",
            "drop",
            "return_function",
            "stage",
            "if",
            "loop",
            "try_catch_finally",
            "match");

    private static SourceExpr recordValueImpl(TestMbShorthand e, String name, SourceExpr xx) {
        var mb = e.mb;
        var fields = e.mapNew(
                mb.typesConstkey(),
                mb.call(mb.typesEresult(), mb.typesCve()),
                e.p("a", e.eresultOk(mb.typesCve(), e.fld(e.v("arg"), "argument"))));
        var record = e.call(
                mb.builtin("eval", "record_value"),
                e.rec(e.p("xx", xx), e.p("loc", e.fld(e.v("arg"), "loc")), e.p("fields", fields)));
        return e.callM(
                e.v(name),
                "impl",
                e.rec(
                        e.p("impl_body", e.stage(e.eresultOk(mb.typesCve(), record))),
                        e.p("exception_type", mb.optNoneType()),
                        e.p("description", e.optNone(mb.typesString()))));
    }

    private static TMap<String, SourceModule> modules(BiFunction<TestMbShorthand, SourceExpr, SourceExpr> makeRecord) {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var targetMethods = new TList<TestMbShorthand.P>();
        for (var method : TARGET_PANICKING_METHODS) {
            targetMethods.add(e.p(method, mb.panic(e.s("logging target: " + method))));
        }
        targetMethods.add(e.p(
                "record",
                e.seq(
                        e.call(mb.log(), e.s("record hook")),
                        e.ret(e.pipe(
                                e.call(mb.builtin("eval", "target_dynamic"), e.tup()),
                                e.fld(mb.evalTarget(), "record"),
                                e.rec(
                                        e.p("xx", e.fld(e.v("arg"), "xx")),
                                        e.p("loc", e.fld(e.v("arg"), "loc")),
                                        e.p("code", e.fld(e.v("arg"), "code")),
                                        e.p("fields", e.fld(e.v("arg"), "fields"))))))));
        var loggingContext = e.call(
                mb.builtin("eval", "expr_context"),
                e.rec(
                        e.p(
                                "scope",
                                e.call(
                                        mb.builtin("eval", "scope"),
                                        e.rec(
                                                e.p("vx", e.call(mb.builtin("eval", "eval_context"), e.tup())),
                                                e.p("entries", e.mapNew(mb.typesConstkey(), mb.evalBinding()))))),
                        e.p("target", mb.as(e.call(e.lower(e.fld(e.v("lt"), "new")), e.tup()), mb.evalTarget())),
                        e.p("vx", e.call(mb.builtin("eval", "eval_context"), e.tup())),
                        e.p("exception_type", mb.optNoneType())));
        var modules = new TMap<String, SourceModule>();
        modules.put(
                "lib",
                new SourceModule.V1(TList.of(e.ret(e.lower(e.seq(
                        e.let("d", e.define()),
                        e.let("lt", e.defObject(e.v("d"), "logging target")),
                        e.objectImpl(e.v("lt"), e.tup()),
                        e.implInterface(e.v("lt"), mb.evalTarget(), targetMethods.toArray(TestMbShorthand.P[]::new)),
                        e.let("rv", e.callM(e.v("d"), "const_func", e.s("rv"))),
                        recordValueImpl(e, "rv", e.fld(e.v("arg"), "xx")),
                        e.let("rv_logged", e.callM(e.v("d"), "const_func", e.s("rv_logged"))),
                        recordValueImpl(e, "rv_logged", loggingContext),
                        e.finish(e.v("d")),
                        e.ret(e.rec(
                                e.p("rv", e.fld(e.v("rv"), "func")),
                                e.p("rv_logged", e.fld(e.v("rv_logged"), "func"))))))))));
        modules.put(
                "main",
                new SourceModule.V1(TList.of(
                        e.let("lib", mb.importExpr(e.s("lib"))),
                        e.let(
                                "canary",
                                e.lower(makeCanaryInstance(
                                        mb, "Canary", "value dropped", "binding dropped", e.v("outer")))),
                        e.let("r", makeRecord.apply(e, mb.as(mb.as(e.s("a"), mb.typesString()), e.v("canary")))),
                        e.call(mb.log(), e.s("in")))));
        return modules;
    }

    private static TMap<String, SourceModule> literalModules() {
        return modules((e, part) -> e.rec(e.p("a", part)));
    }

    private static TMap<String, SourceModule> recordValueModules() {
        return modules((e, part) -> e.call(e.fld(e.v("lib"), "rv"), part));
    }

    @Test
    public void test00000RecordValueComposesThroughTheTarget() {
        var res = T0130DropThrowTest.compileOk(modules((e, part) -> e.call(e.fld(e.v("lib"), "rv_logged"), part)));
        assertIterableEquals(TList.of("record hook", "in", "value dropped"), T0130DropThrowTest.messages(res));
    }

    @Test
    public void test00010RecordValueDropsLikeLiteral() {
        var literal = T0130DropThrowTest.compileOk(literalModules());
        var recordValue = T0130DropThrowTest.compileOk(recordValueModules());
        assertIterableEquals(TList.of("in", "value dropped"), T0130DropThrowTest.messages(literal));
        assertIterableEquals(T0130DropThrowTest.messages(literal), T0130DropThrowTest.messages(recordValue));
    }

    @Test
    public void test00020RecordValueBytecodeIsLiteral() {
        var literal = Helpers.compileCaptured(literalModules());
        var recordValue = Helpers.compileCaptured(recordValueModules());
        for (var name : literal.bytecode().keySet()) {
            assertEquals(Helpers.disassembled(literal, name), Helpers.disassembled(recordValue, name), name);
        }
    }
}
