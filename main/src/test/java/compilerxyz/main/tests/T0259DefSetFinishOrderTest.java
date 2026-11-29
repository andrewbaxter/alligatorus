package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import compilerxyz.main.langhelp.Compile;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import org.junit.jupiter.api.Test;

public final class T0259DefSetFinishOrderTest {
    private static TList<SourceExpr> openInterface(TestMbShorthand e) {
        return TList.of(
                e.let("da", e.define()),
                e.let("iface", e.callM0(e.v("da"), "interface")),
                e.interfaceImpl(e.v("iface")),
                e.callM(
                        e.v("iface"),
                        "func",
                        e.rec(
                                e.p("name", e.s("to_string")),
                                e.p("arg", e.mb.tupleOf()),
                                e.p("ret", e.retSome(e.mb.typesString())),
                                e.p("exception_type", e.mb.optNoneType()))));
    }

    private static TList<SourceExpr> upper(TestMbShorthand e, String definer) {
        return TList.of(
                e.let("upper", e.defObject(e.v(definer), "upper")),
                e.objectImpl(e.v("upper"), e.mb.typesString()),
                e.implInterface(
                        e.v("upper"),
                        e.fld(e.v("iface"), "type"),
                        e.p("to_string", e.call(e.fld(e.v("inner"), "toUpperCase"), e.tup()))));
    }

    private static SourceExpr makeUpper(TestMbShorthand e) {
        return e.funcImpl(
                e.v("mk"),
                e.mb.typesString(),
                e.retSome(e.fld(e.v("iface"), "type")),
                e.mb.optNoneType(),
                e.stage(e.call(e.lower(e.fld(e.v("upper"), "new")), e.v("arg"))));
    }

    private static Result<Compile.CompileResult, ?> compile(TList<SourceExpr> module) {
        var modules = new TMap<String, SourceModule>();
        modules.put("main", new SourceModule.V1(module));
        return Helpers.compile(Helpers.newGx(modules), new SourceSpecAbsolute.Virtual("main"));
    }

    private static void assertReported(TList<SourceExpr> module) {
        var res = compile(module);
        switch (res) {
            case Result.Ok<?, ?> result -> throw new AssertionError("expected a compile error; got: " + res);
            case Result.Err<?, ?> result ->
                assertFalse(res.toString().contains("uncaught java"), () -> "expected a reported error; got: " + res);
        }
    }

    @Test
    public void test00000ObjectImplementsInterfaceOfOpenSet() {
        var e = new TestMbShorthand();
        var module = new TList<SourceExpr>();
        module.addAll(openInterface(e));
        module.add(e.let("db", e.define()));
        module.addAll(upper(e, "db"));
        module.add(e.finish(e.v("db")));
        module.add(e.finish(e.v("da")));
        assertReported(module);
    }

    @Test
    public void test00100FunctionCastsToInterfaceOfOpenSet() {
        var e = new TestMbShorthand();
        var module = new TList<SourceExpr>();
        module.addAll(openInterface(e));
        module.addAll(upper(e, "da"));
        module.add(e.let("db", e.define()));
        module.add(e.let("mk", e.defFunc(e.v("db"), "make_upper")));
        module.add(makeUpper(e));
        module.add(e.finish(e.v("db")));
        module.add(e.finish(e.v("da")));
        assertReported(module);
    }

    @Test
    public void test00200FunctionUsesMethodOfInterfaceOfOpenSet() {
        var e = new TestMbShorthand();
        var module = new TList<SourceExpr>();
        module.addAll(openInterface(e));
        module.add(e.let("db", e.define()));
        module.add(e.let("show", e.defFunc(e.v("db"), "show")));
        module.add(e.funcImpl(
                e.v("show"),
                e.fld(e.v("iface"), "type"),
                e.retSome(e.mb.typesString()),
                e.mb.optNoneType(),
                e.stage(e.call(e.fld(e.lower(e.fld(e.v("iface"), "type")), "to_string"), e.tup(e.v("arg"))))));
        module.add(e.finish(e.v("db")));
        module.add(e.finish(e.v("da")));
        assertReported(module);
    }

    @Test
    public void test00250FunctionUsesObjectOfIncompleteOpenSet() {
        var e = new TestMbShorthand();
        var module = new TList<SourceExpr>();
        module.add(e.let("da", e.define()));
        module.add(e.let("box", e.defObject(e.v("da"), "box")));
        module.add(e.objectImpl(e.v("box"), e.mb.typesString()));
        module.add(e.let("later", e.defFunc(e.v("da"), "later")));
        module.add(e.let("db", e.define()));
        module.add(e.let("mk", e.defFunc(e.v("db"), "make_box")));
        module.add(e.funcImpl(
                e.v("mk"),
                e.mb.typesString(),
                e.retSome(e.fld(e.v("box"), "type")),
                e.mb.optNoneType(),
                e.stage(e.call(e.lower(e.fld(e.v("box"), "new")), e.v("arg")))));
        module.add(e.finish(e.v("db")));
        module.add(e.funcImpl(
                e.v("later"),
                e.mb.typesString(),
                e.retSome(e.mb.typesString()),
                e.mb.optNoneType(),
                e.stage(e.v("arg"))));
        module.add(e.finish(e.v("da")));
        assertReported(module);
    }

    @Test
    public void test00260SecondOpenSetIsReported() {
        var e = new TestMbShorthand();
        var module = new TList<SourceExpr>();
        module.addAll(openInterface(e));
        module.add(e.let("box", e.defObject(e.v("da"), "box")));
        module.add(e.objectImpl(e.v("box"), e.mb.typesString()));
        module.add(e.let("db", e.define()));
        module.add(e.let("mk", e.defFunc(e.v("db"), "make_box")));
        module.add(e.funcImpl(
                e.v("mk"),
                e.mb.typesString(),
                e.retSome(e.fld(e.v("box"), "type")),
                e.mb.optNoneType(),
                e.stage(e.call(e.lower(e.fld(e.v("box"), "new")), e.v("arg")))));
        module.add(e.finish(e.v("db")));
        module.add(e.finish(e.v("da")));
        assertReported(module);
    }

    @Test
    public void test00265SetsOpenedOneAfterAnotherCompile() {
        var e = new TestMbShorthand();
        var module = new TList<SourceExpr>();
        module.add(e.let("da", e.define()));
        module.add(e.let("box", e.defObject(e.v("da"), "box")));
        module.add(e.objectImpl(e.v("box"), e.mb.typesString()));
        module.add(e.finish(e.v("da")));
        module.add(e.let("db", e.define()));
        module.add(e.let("mk", e.defFunc(e.v("db"), "make_box")));
        module.add(e.funcImpl(
                e.v("mk"),
                e.mb.typesString(),
                e.retSome(e.fld(e.v("box"), "type")),
                e.mb.optNoneType(),
                e.stage(e.call(e.lower(e.fld(e.v("box"), "new")), e.v("arg")))));
        module.add(e.finish(e.v("db")));
        module.add(e.call(e.mb.log(), e.s("done")));
        switch (compile(module)) {
            case Result.Ok<Compile.CompileResult, ?> result ->
                assertEquals("done", result.value().logs().get(0).message());
            case Result.Err<Compile.CompileResult, ?> result -> throw new AssertionError("compile failed: " + result);
        }
    }

    private static TList<SourceExpr> finishedSet(TestMbShorthand e) {
        var module = new TList<SourceExpr>();
        module.addAll(openInterface(e));
        module.add(e.let("box", e.defObject(e.v("da"), "box")));
        module.add(e.objectImpl(e.v("box"), e.mb.typesString()));
        module.add(e.finish(e.v("da")));
        return module;
    }

    @Test
    public void test00268FinishedSetCompiles() {
        var e = new TestMbShorthand();
        var module = finishedSet(e);
        module.add(e.call(e.mb.log(), e.s("done")));
        switch (compile(module)) {
            case Result.Ok<Compile.CompileResult, ?> result ->
                assertEquals("done", result.value().logs().get(0).message());
            case Result.Err<Compile.CompileResult, ?> result -> throw new AssertionError("compile failed: " + result);
        }
    }

    @Test
    public void test00270InterfaceMethodAfterFinish() {
        var e = new TestMbShorthand();
        var module = finishedSet(e);
        module.add(e.callM(
                e.v("iface"),
                "func",
                e.rec(
                        e.p("name", e.s("late")),
                        e.p("arg", e.mb.tupleOf()),
                        e.p("ret", e.retSome(e.mb.typesString())),
                        e.p("exception_type", e.mb.optNoneType()))));
        assertReported(module);
    }

    @Test
    public void test00280FunctionAfterFinish() {
        var e = new TestMbShorthand();
        var module = finishedSet(e);
        module.add(e.let("late", e.defFunc(e.v("da"), "late")));
        module.add(e.funcImpl(
                e.v("late"),
                e.mb.typesString(),
                e.retSome(e.mb.typesString()),
                e.mb.optNoneType(),
                e.stage(e.v("arg"))));
        assertReported(module);
    }

    @Test
    public void test00290ObjectMethodAfterFinish() {
        var e = new TestMbShorthand();
        var module = finishedSet(e);
        module.add(e.callM(e.v("box"), "func", e.s("late")));
        assertReported(module);
    }

    @Test
    public void test00300FunctionJoinsOpenSet() {
        var e = new TestMbShorthand();
        var lib = new TList<SourceExpr>();
        lib.addAll(openInterface(e));
        lib.addAll(upper(e, "da"));
        lib.add(e.let("mk", e.defFunc(e.v("da"), "make_upper")));
        lib.add(makeUpper(e));
        lib.add(e.finish(e.v("da")));
        lib.add(e.ret(e.rec(e.p("make_upper", e.fld(e.v("mk"), "func")), e.p("iface_t", e.fld(e.v("iface"), "type")))));
        var res = compile(TList.of(
                e.let("lib", e.lower(e.seq(lib.toArray(SourceExpr[]::new)))),
                e.call(
                        e.mb.log(),
                        e.call(
                                e.fld(e.v("lib"), "iface_t", "to_string"),
                                e.tup(e.call(e.fld(e.v("lib"), "make_upper"), e.s("hello")))))));
        switch (res) {
            case Result.Ok<Compile.CompileResult, ?> result ->
                assertEquals("HELLO", result.value().logs().get(0).message());
            case Result.Err<Compile.CompileResult, ?> result -> throw new AssertionError("compile failed: " + res);
        }
    }

    private static void assertExportReported(TList<SourceExpr> lib, SourceExpr use) {
        var e = new TestMbShorthand();
        var modules = new TMap<String, SourceModule>();
        modules.put("lib", new SourceModule.V1(TList.of(e.ret(e.lower(e.mb.seq(lib))))));
        modules.put("main", new SourceModule.V1(TList.of(e.let("lib", e.mb.importExpr(e.s("lib"))), use)));
        var res = Helpers.compile(Helpers.newGx(modules), new SourceSpecAbsolute.Virtual("main"));
        switch (res) {
            case Result.Ok<?, ?> result -> throw new AssertionError("expected a compile error; got: " + res);
            case Result.Err<?, ?> result ->
                assertFalse(res.toString().contains("uncaught java"), () -> "expected a reported error; got: " + res);
        }
    }

    @Test
    public void test00400ExportingFunctionOfUnfinishedSet() {
        var e = new TestMbShorthand();
        assertExportReported(
                TList.of(
                        e.let("da", e.define()),
                        e.let("echo", e.defFunc(e.v("da"), "echo")),
                        e.funcImpl(
                                e.v("echo"),
                                e.mb.typesString(),
                                e.retSome(e.mb.typesString()),
                                e.mb.optNoneType(),
                                e.stage(e.v("arg"))),
                        e.ret(e.rec(e.p("echo", e.fld(e.v("echo"), "func"))))),
                e.call(e.mb.log(), e.call(e.fld(e.v("lib"), "echo"), e.s("hello"))));
    }

    @Test
    public void test00410ExportingRecordOfUnfinishedSet() {
        var e = new TestMbShorthand();
        assertExportReported(
                TList.of(
                        e.let("da", e.define()),
                        e.let("r", e.callM(e.v("da"), "record", e.s("r"))),
                        e.callM(e.v("r"), "impl", e.rec(e.p("x", e.mb.typesString()))),
                        e.ret(e.rec(e.p("t", e.fld(e.v("r"), "type"))))),
                e.call(e.mb.log(), e.fld(e.mb.as(e.rec(e.p("x", e.s("a"))), e.fld(e.v("lib"), "t")), "x")));
    }

    @Test
    public void test00420ExportingUnionOfUnfinishedSet() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        assertExportReported(
                TList.of(
                        e.let("da", e.define()),
                        e.let("u", e.callM0(e.v("da"), "union")),
                        e.let(
                                "num",
                                e.callM(
                                        e.v("u"),
                                        "variant",
                                        e.rec(e.p("tag", e.s("num")), e.p("type_ref", mb.typesString())))),
                        e.ret(e.rec(e.p("t", e.fld(e.v("u"), "type")), e.p("num", e.v("num"))))),
                e.let("x", mb.as(e.call(e.fld(e.v("lib"), "num"), e.s("a")), e.fld(e.v("lib"), "t"))));
    }

    @Test
    public void test00430ExportingInterfaceOfUnfinishedSet() {
        var e = new TestMbShorthand();
        var lib = new TList<SourceExpr>();
        lib.addAll(openInterface(e));
        lib.add(e.ret(e.rec(e.p("t", e.fld(e.v("iface"), "type")))));
        assertExportReported(lib, e.let("t", e.fld(e.v("lib"), "t")));
    }

    @Test
    public void test00440ExportingObjectOfUnfinishedSet() {
        var e = new TestMbShorthand();
        assertExportReported(
                TList.of(
                        e.let("da", e.define()),
                        e.let("box", e.defObject(e.v("da"), "box")),
                        e.objectImpl(e.v("box"), e.mb.typesString()),
                        e.ret(e.rec(e.p("new_box", e.fld(e.v("box"), "new"))))),
                e.let("b", e.call(e.fld(e.v("lib"), "new_box"), e.s("a"))));
    }

    @Test
    public void test00500DefinitionBuilderTypesAreNamed() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var functions = e.listNew(mb.builtin("types", "definition_function"));
        var records = e.listNew(mb.builtin("types", "definition_record"));
        var unions = e.listNew(mb.builtin("types", "definition_union"));
        var module = TList.of(
                e.let(
                        "lib",
                        e.lower(e.seq(
                                e.let("da", e.define()),
                                e.let("functions", functions),
                                e.let("records", records),
                                e.let("unions", unions),
                                e.push(e.v("functions"), e.defFunc(e.v("da"), "echo")),
                                e.push(e.v("records"), e.callM(e.v("da"), "record", e.s("r"))),
                                e.push(e.v("unions"), e.callM0(e.v("da"), "union")),
                                e.let("echo", e.callM(e.v("functions"), "get", e.n(0))),
                                e.funcImpl(
                                        e.v("echo"),
                                        mb.typesString(),
                                        e.retSome(mb.typesString()),
                                        mb.optNoneType(),
                                        e.stage(e.v("arg"))),
                                e.callM(
                                        e.callM(e.v("records"), "get", e.n(0)),
                                        "impl",
                                        e.rec(e.p("x", mb.typesString()))),
                                e.finish(e.v("da")),
                                e.ret(e.rec(e.p("echo", e.fld(e.v("echo"), "func"))))))),
                e.call(mb.log(), e.call(e.fld(e.v("lib"), "echo"), e.s("hello"))));
        switch (compile(module)) {
            case Result.Ok<Compile.CompileResult, ?> result ->
                assertEquals("hello", result.value().logs().get(0).message());
            case Result.Err<Compile.CompileResult, ?> result -> throw new AssertionError("compile failed: " + result);
        }
    }
}
