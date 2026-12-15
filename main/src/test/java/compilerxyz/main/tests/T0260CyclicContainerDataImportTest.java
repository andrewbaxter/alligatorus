package compilerxyz.main.tests;

import static compilerxyz.main.tests.T0130DropThrowTest.compileOk;
import static compilerxyz.main.tests.T0130DropThrowTest.messages;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
import org.junit.jupiter.api.Test;

public final class T0260CyclicContainerDataImportTest {
    private static SourceExpr logStr(TestMbShorthand e, SourceExpr value) {
        return e.call(e.mb.log(), e.toStr(value));
    }

    private static SourceExpr defs(TestMbShorthand e, TList<SourceExpr> before, TestMbShorthand.P... nodeFields) {
        var mb = e.mb;
        var groupType = e.fld(e.v("group"), "type");
        var body = new TList<SourceExpr>();
        body.add(e.let("d", e.define()));
        body.addAll(before);
        body.add(e.let("node", e.callM(e.v("d"), "record", e.s("node"))));
        body.add(e.let("group", e.callM(e.v("d"), "record", e.s("group"))));
        var fields = new TList<TestMb.RecordPair>();
        fields.add(new TestMb.RecordPair("name", mb.typesString()));
        fields.add(new TestMb.RecordPair("group", groupType));
        for (var field : nodeFields) fields.add(new TestMb.RecordPair(field.key(), field.value()));
        body.add(e.callM(e.v("node"), "impl", mb.recordOf(fields)));
        body.add(e.callM(e.v("group"), "impl", e.rec(e.p("members", e.listType(e.fld(e.v("node"), "type"))))));
        body.add(e.let("holder", e.defObject(e.v("d"), "holder")));
        body.add(e.objectImpl(e.v("holder"), e.rec(e.p("g", groupType))));
        body.add(e.methodImpl(
                e.v("holder"),
                "group",
                mb.tupleOf(),
                e.retSome(groupType),
                mb.optNoneType(),
                e.stage(e.fld(e.v("inner"), "g"))));
        body.add(e.finish(e.v("d")));
        body.add(e.ret(e.rec(
                e.p("node", e.fld(e.v("node"), "type")),
                e.p("group", groupType),
                e.p("holder_new", e.fld(e.v("holder"), "new")))));
        return e.lower(mb.seq(body));
    }

    private static SourceExpr lib(TestMbShorthand e, SourceExpr result) {
        var nodeType = e.fld(e.v("defs"), "node");
        return e.lower(e.seq(
                e.let("defs", e.mb.importExpr(e.s("defs"))),
                e.let("members", e.mb.as(e.listNew(nodeType), e.listType(nodeType))),
                e.let("g", e.mb.as(e.rec(e.p("members", e.v("members"))), e.fld(e.v("defs"), "group"))),
                e.push(e.v("members"), e.mb.as(e.rec(e.p("name", e.dstr("a")), e.p("group", e.v("g"))), nodeType)),
                e.push(e.v("members"), e.mb.as(e.rec(e.p("name", e.dstr("b")), e.p("group", e.v("g"))), nodeType)),
                e.ret(result)));
    }

    private static TMap<String, SourceModule> modules(
            TestMbShorthand e, SourceExpr defs, SourceExpr lib, SourceExpr group) {
        var modules = new TMap<String, SourceModule>();
        modules.put("defs", new SourceModule.V1(TList.of(e.ret(defs))));
        modules.put("lib", new SourceModule.V1(TList.of(e.ret(lib))));
        modules.put(
                "main",
                new SourceModule.V1(TList.of(
                        e.let("lib", e.mb.importExpr(e.s("lib"))),
                        e.let("members", e.fld(group, "members")),
                        logStr(e, e.fld(e.v("members"), "len")),
                        e.foreach(
                                e.v("members"),
                                "n",
                                e.seq(
                                        e.call(e.mb.log(), e.fld(e.v("n"), "name")),
                                        logStr(e, e.fld(e.v("n"), "group", "members", "len")))))));
        return modules;
    }

    @Test
    public void test00000ListReachableFromItsOwnElementsImports() {
        var e = new TestMbShorthand();
        var group = e.callM(e.v("lib"), "group", e.tup());
        assertIterableEquals(
                TList.of("2", "a", "2", "b", "2"),
                messages(compileOk(modules(
                        e,
                        defs(e, TList.of()),
                        lib(e, e.call(e.fld(e.v("defs"), "holder_new"), e.rec(e.p("g", e.v("g"))))),
                        group))));
    }

    @Test
    public void test00100MutuallyRecursiveRecordsLiftAtTheModuleRoot() {
        var e = new TestMbShorthand();
        var group = e.fld(e.v("lib"), "g");
        assertIterableEquals(
                TList.of("2", "a", "2", "b", "2"),
                messages(compileOk(modules(e, defs(e, TList.of()), lib(e, e.rec(e.p("g", e.v("g")))), group))));
    }

    @Test
    public void test00200RecursiveRecordsWithAnUnliftableFieldFailToLift() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var iface = TList.of(
                e.let("iface", e.callM0(e.v("d"), "interface")),
                e.interfaceImpl(e.v("iface")),
                e.callM(
                        e.v("iface"),
                        "func",
                        e.rec(
                                e.p("name", e.s("ping")),
                                e.p("arg", e.tup()),
                                e.p("ret", e.retSome(mb.typesString())),
                                e.p("exception_type", mb.optNoneType()))));
        var defs = defs(e, iface, e.p("peer", e.fld(e.v("iface"), "type")));
        var nodeType = e.fld(e.v("defs"), "node");
        var lib = e.lower(e.seq(
                e.let("defs", e.mb.importExpr(e.s("defs"))),
                e.ret(e.rec(e.p(
                        "g",
                        e.mb.as(
                                e.rec(e.p("members", e.mb.as(e.listNew(nodeType), e.listType(nodeType)))),
                                e.fld(e.v("defs"), "group")))))));
        var res = Helpers.compile(
                Helpers.newGx(modules(e, defs, lib, e.fld(e.v("lib"), "g"))), new SourceSpecAbsolute.Virtual("main"));
        TList<ExprErr> errs;
        switch (res) {
            case Result.Ok<Compile.CompileResult, TList<ExprErr>> result ->
                throw new AssertionError("compile succeeded, expected a lift error: "
                        + result.value().logs());
            case Result.Err<Compile.CompileResult, TList<ExprErr>> result -> errs = result.error();
        }
        var text = errs.toString();
        assertTrue(
                text.contains("Type record(\"g\": record(group)) does not implement AspectLift"),
                () -> "unexpected errors: " + text);
        assertFalse(text.contains("uncaught"), () -> "lift failure escaped as an exception: " + text);
    }
}
