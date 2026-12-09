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

public final class T0258SourceRecordLiftTest {
    private static TMap<String, SourceModule> modules(
            TestMbShorthand e, TList<SourceExpr> defs, SourceExpr libResult, TList<SourceExpr> main) {
        var modules = new TMap<String, SourceModule>();
        modules.put("defs", new SourceModule.V1(TList.of(e.ret(e.lower(e.mb.seq(defs))))));
        modules.put("lib", new SourceModule.V1(TList.of(e.ret(e.lower(e.seq(importDefs(e), e.ret(libResult)))))));
        var mainExprs = new TList<SourceExpr>();
        mainExprs.add(e.let("lib", e.mb.importExpr(e.s("lib"))));
        mainExprs.addAll(main);
        modules.put("main", new SourceModule.V1(mainExprs));
        return modules;
    }

    private static SourceExpr importDefs(TestMbShorthand e) {
        return e.let("defs", e.mb.importExpr(e.s("defs")));
    }

    private static SourceExpr lng(TestMbShorthand e, double value) {
        return e.mb.as(e.mb.num(value), e.mb.typesLong());
    }

    private static SourceExpr logStr(TestMbShorthand e, SourceExpr value) {
        return e.call(e.mb.log(), e.toStr(value));
    }

    private static SourceExpr log(TestMbShorthand e, SourceExpr value) {
        return e.call(e.mb.log(), value);
    }

    private static SourceExpr recordType(TestMbShorthand e) {
        return e.fld(e.v("defs"), "type");
    }

    private static TList<SourceExpr> recordDefs(
            TestMbShorthand e, TList<SourceExpr> extra, TestMbShorthand.P... exports) {
        var mb = e.mb;
        var out = new TList<SourceExpr>();
        out.add(e.let("d", e.define()));
        out.add(e.let("rb", e.callM(e.v("d"), "record", e.s("rec"))));
        out.add(e.callM(
                e.v("rb"),
                "impl",
                e.rec(e.p("i", mb.typesInt()), e.p("s", mb.typesString()), e.p("xs", e.listType(mb.typesLong())))));
        out.addAll(extra);
        out.add(e.finish(e.v("d")));
        var fields = new TList<TestMb.RecordPair>();
        fields.add(new TestMb.RecordPair("type", e.fld(e.v("rb"), "type")));
        for (var export : exports) fields.add(new TestMb.RecordPair(export.key(), export.value()));
        out.add(e.ret(mb.recordOf(fields)));
        return out;
    }

    private static SourceExpr instance(TestMbShorthand e, double i, String s, double x0, double x1) {
        return e.mb.as(
                e.rec(
                        e.p("i", e.intOf(i)),
                        e.p("s", e.dstr(s)),
                        e.p("xs", e.listNew(e.mb.typesLong(), lng(e, x0), lng(e, x1)))),
                recordType(e));
    }

    private static TList<SourceExpr> readFields(TestMbShorthand e, String record, String element) {
        return TList.of(
                logStr(e, e.fld(e.v(record), "i")),
                log(e, e.fld(e.v(record), "s")),
                e.foreach(e.fld(e.v(record), "xs"), element, logStr(e, e.v(element))));
    }

    @Test
    public void test00000RecordLiftedThenReadAndLoweredBack() {
        var e = new TestMbShorthand();
        var main = new TList<SourceExpr>();
        main.add(importDefs(e));
        main.add(e.let("got", e.fld(e.v("lib"), "rec")));
        main.addAll(readFields(e, "got", "x"));
        main.add(e.let("dyn", e.mb.as(e.v("got"), recordType(e))));
        main.addAll(readFields(e, "dyn", "y"));
        var messages = messages(compileOk(
                modules(e, recordDefs(e, TList.of()), e.rec(e.p("rec", instance(e, 7, "hi", 1, 2))), main)));
        assertIterableEquals(TList.of("7", "hi", "1", "2", "7", "hi", "1", "2"), messages);
    }

    @Test
    public void test00100RecordInsideUnionVariant() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var unionDefs = TList.of(
                e.let("u", e.callM0(e.v("d"), "union")),
                e.let(
                        "v_ok",
                        e.callM(
                                e.v("u"),
                                "variant",
                                e.rec(e.p("tag", e.s("ok")), e.p("type_ref", e.fld(e.v("rb"), "type"))))),
                e.let(
                        "_",
                        e.callM(
                                e.v("u"),
                                "variant",
                                e.rec(e.p("tag", e.s("err")), e.p("type_ref", mb.typesString())))));
        var defs = recordDefs(e, unionDefs, e.p("utype", e.fld(e.v("u"), "type")), e.p("v_ok", e.v("v_ok")));
        var libResult = e.rec(e.p(
                "u",
                mb.as(e.call(e.fld(e.v("defs"), "v_ok"), instance(e, 3, "ok!", 5, 6)), e.fld(e.v("defs"), "utype"))));
        var main = TList.of(e.matchOf(
                e.fld(e.v("lib"), "u"),
                "y",
                e.p(
                        "ok",
                        e.seq(
                                logStr(e, e.fld(e.v("y"), "i")),
                                log(e, e.fld(e.v("y"), "s")),
                                e.foreach(e.fld(e.v("y"), "xs"), "x", logStr(e, e.v("x"))))),
                e.p("err", log(e, e.v("y")))));
        var messages = messages(compileOk(modules(e, defs, libResult, main)));
        assertIterableEquals(TList.of("3", "ok!", "5", "6"), messages);
    }

    @Test
    public void test00200RecordsInsideList() {
        var e = new TestMbShorthand();
        var libResult =
                e.rec(e.p("xs", e.listNew(recordType(e), instance(e, 1, "a", 10, 11), instance(e, 2, "b", 20, 21))));
        var main = TList.of(
                importDefs(e),
                e.foreach(
                        e.fld(e.v("lib"), "xs"),
                        "r",
                        e.seq(
                                logStr(e, e.fld(e.v("r"), "i")),
                                log(e, e.fld(e.v("r"), "s")),
                                e.foreach(e.fld(e.v("r"), "xs"), "x", logStr(e, e.v("x"))))),
                e.let("dyn", e.mb.as(e.fld(e.v("lib"), "xs"), e.listType(recordType(e)))),
                e.foreach(e.v("dyn"), "r2", e.seq(logStr(e, e.fld(e.v("r2"), "i")), log(e, e.fld(e.v("r2"), "s")))));
        var messages = messages(compileOk(modules(e, recordDefs(e, TList.of()), libResult, main)));
        assertIterableEquals(TList.of("1", "a", "10", "11", "2", "b", "20", "21", "1", "a", "2", "b"), messages);
    }

    @Test
    public void test00300FieldWithoutLiftIsACapturedErrorNamingTheLiftedType() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var defs = TList.of(
                e.let("d", e.define()),
                e.let("iface", e.callM0(e.v("d"), "interface")),
                e.interfaceImpl(e.v("iface")),
                e.callM(
                        e.v("iface"),
                        "func",
                        e.rec(
                                e.p("name", e.s("ping")),
                                e.p("arg", e.tup()),
                                e.p("ret", e.retSome(mb.typesString())),
                                e.p("exception_type", mb.optNoneType()))),
                e.let("obj", e.defObject(e.v("d"), "obj")),
                e.objectImpl(e.v("obj"), mb.typesInt()),
                e.implInterface(e.v("obj"), e.fld(e.v("iface"), "type"), e.p("ping", e.dstr("pong"))),
                e.let("rb", e.callM(e.v("d"), "record", e.s("holder"))),
                e.callM(e.v("rb"), "impl", e.rec(e.p("o", e.fld(e.v("iface"), "type")))),
                e.finish(e.v("d")),
                e.ret(e.rec(e.p("type", e.fld(e.v("rb"), "type")), e.p("new", e.fld(e.v("obj"), "new")))));
        var libResult =
                e.rec(e.p("rec", mb.as(e.rec(e.p("o", e.call(e.fld(e.v("defs"), "new"), e.intOf(1)))), recordType(e))));
        var res = Helpers.compile(
                Helpers.newGx(modules(e, defs, libResult, TList.of(log(e, e.s("unreachable"))))),
                new SourceSpecAbsolute.Virtual("main"));
        TList<ExprErr> errs;
        switch (res) {
            case Result.Ok<Compile.CompileResult, TList<ExprErr>> result ->
                throw new AssertionError("compile succeeded, expected a lift error: "
                        + result.value().logs());
            case Result.Err<Compile.CompileResult, TList<ExprErr>> result -> errs = result.error();
        }
        var text = errs.toString();
        assertTrue(
                text.contains("Type record(\"rec\": record(holder)) does not implement AspectLift"),
                () -> "unexpected errors: " + text);
        assertFalse(text.contains("uncaught"), () -> "lift failure escaped as an exception: " + text);
    }
}
