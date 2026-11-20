package compilerxyz.main.tests;

import static compilerxyz.main.tests.T0130DropThrowTest.makeCanaryInstance;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import compilerxyz.main.eval.ExprErr;
import compilerxyz.main.langhelp.Compile;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import java.util.function.BiFunction;
import org.junit.jupiter.api.Test;

public final class T0243RecordValueHostTest {
    private static SourceExpr recordValueImpl(TestMbShorthand e) {
        var mb = e.mb;
        var fields = e.mapNew(
                mb.typesConstkey(),
                mb.call(mb.typesEresult(), mb.typesCve()),
                e.p("a", e.eresultOk(mb.typesCve(), e.fld(e.v("arg"), "argument"))));
        var record = e.call(
                mb.builtin("eval", "record_value"), e.rec(e.p("loc", e.fld(e.v("arg"), "loc")), e.p("fields", fields)));
        var codeNone = e.call(mb.builtin("eval", "code_none"), e.fld(e.v("arg"), "loc"));
        var cv = mb.matchEr(
                record,
                "__r",
                e.eresultOk(
                        mb.typesCve(),
                        e.call(mb.evalCodevalue(), e.rec(e.p("code", codeNone), e.p("value", e.v("__r"))))),
                errs -> e.eresultErrs(mb.typesCve(), errs));
        return e.callM(
                e.v("rv"),
                "impl",
                e.rec(
                        e.p("impl_body", e.stage(cv)),
                        e.p("exception_type", mb.optNoneType()),
                        e.p("description", e.optNone(mb.typesString()))));
    }

    private static TMap<String, SourceModule> modules(BiFunction<TestMbShorthand, SourceExpr, SourceExpr> makeRecord) {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var modules = new TMap<String, SourceModule>();
        modules.put(
                "lib",
                new SourceModule.V1(TList.of(e.ret(e.lower(e.seq(
                        e.let("d", e.define()),
                        e.let("rv", e.callM(e.v("d"), "const_func", e.s("rv"))),
                        recordValueImpl(e),
                        e.finish(e.v("d")),
                        e.ret(e.rec(e.p("rv", e.fld(e.v("rv"), "func"))))))))));
        modules.put(
                "main",
                new SourceModule.V1(TList.of(
                        e.let("lib", mb.importExpr(e.s("lib"))),
                        e.let("canary", e.lower(makeCanaryInstance(mb, "Canary", "dropped", e.v("outer")))),
                        e.let("r", makeRecord.apply(e, e.s("a"))),
                        e.call(mb.log(), e.fld(e.v("r"), "a")),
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
    public void test00000RecordValueOfConstantsIsTheHostRecord() {
        var literal = T0130DropThrowTest.compileOk(literalModules());
        var recordValue = T0130DropThrowTest.compileOk(recordValueModules());
        assertIterableEquals(TList.of("a", "in"), T0130DropThrowTest.messages(literal));
        assertIterableEquals(T0130DropThrowTest.messages(literal), T0130DropThrowTest.messages(recordValue));
    }

    @Test
    public void test00010RecordValueOfConstantsBytecodeIsLiteral() {
        var literal = Helpers.compileCaptured(literalModules());
        var recordValue = Helpers.compileCaptured(recordValueModules());
        for (var name : literal.bytecode().keySet()) {
            assertEquals(Helpers.disassembled(literal, name), Helpers.disassembled(recordValue, name), name);
        }
    }

    @Test
    public void test00020RecordValueRefusesARuntimeField() {
        var modules = modules((e, part) ->
                e.call(e.fld(e.v("lib"), "rv"), e.mb.as(e.mb.as(part, e.mb.typesString()), e.v("canary"))));
        var res = Helpers.compile(Helpers.newGx(modules), new SourceSpecAbsolute.Virtual("main"));
        switch (res) {
            case Result.Ok<Compile.CompileResult, TList<ExprErr>> ok ->
                throw new AssertionError("record_value of a runtime field compiled: " + ok.value());
            case Result.Err<Compile.CompileResult, TList<ExprErr>> err -> {
                var refused = false;
                for (var error : err.error()) {
                    if (error.message().contains("holds a runtime value")) refused = true;
                }
                assertTrue(refused, "errors: " + err.error());
            }
        }
    }
}
