package compilerxyz.main.tests;

import static compilerxyz.main.tests.T0130DropThrowTest.compileOk;
import static compilerxyz.main.tests.T0130DropThrowTest.messages;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;

import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import org.junit.jupiter.api.Test;

public final class T0260CyclicContainerDataImportTest {
    private static SourceExpr logStr(TestMbShorthand e, SourceExpr value) {
        return e.call(e.mb.log(), e.toStr(value));
    }

    @Test
    public void test00000ListReachableFromItsOwnElementsImports() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var groupType = e.fld(e.v("group"), "type");
        var defs = e.lower(e.seq(
                e.let("d", e.define()),
                e.let("node", e.callM(e.v("d"), "record", e.s("node"))),
                e.let("group", e.callM(e.v("d"), "record", e.s("group"))),
                e.callM(e.v("node"), "impl", e.rec(e.p("name", mb.typesString()), e.p("group", groupType))),
                e.callM(e.v("group"), "impl", e.rec(e.p("members", e.listType(e.fld(e.v("node"), "type"))))),
                e.let("holder", e.defObject(e.v("d"), "holder")),
                e.objectImpl(e.v("holder"), e.rec(e.p("g", groupType))),
                e.methodImpl(
                        e.v("holder"),
                        "group",
                        mb.tupleOf(),
                        e.retSome(groupType),
                        mb.optNoneType(),
                        e.stage(e.fld(e.v("inner"), "g"))),
                e.finish(e.v("d")),
                e.ret(e.rec(
                        e.p("node", e.fld(e.v("node"), "type")),
                        e.p("group", groupType),
                        e.p("holder_new", e.fld(e.v("holder"), "new"))))));
        var nodeType = e.fld(e.v("defs"), "node");
        var lib = e.lower(e.seq(
                e.let("defs", e.mb.importExpr(e.s("defs"))),
                e.let("members", e.mb.as(e.listNew(nodeType), e.listType(nodeType))),
                e.let("g", e.mb.as(e.rec(e.p("members", e.v("members"))), e.fld(e.v("defs"), "group"))),
                e.push(e.v("members"), e.mb.as(e.rec(e.p("name", e.dstr("a")), e.p("group", e.v("g"))), nodeType)),
                e.push(e.v("members"), e.mb.as(e.rec(e.p("name", e.dstr("b")), e.p("group", e.v("g"))), nodeType)),
                e.ret(e.call(e.fld(e.v("defs"), "holder_new"), e.rec(e.p("g", e.v("g")))))));
        var modules = new TMap<String, SourceModule>();
        modules.put("defs", new SourceModule.V1(TList.of(e.ret(defs))));
        modules.put("lib", new SourceModule.V1(TList.of(e.ret(lib))));
        modules.put(
                "main",
                new SourceModule.V1(TList.of(
                        e.let("lib", e.mb.importExpr(e.s("lib"))),
                        e.let("members", e.fld(e.callM(e.v("lib"), "group", e.tup()), "members")),
                        logStr(e, e.fld(e.v("members"), "len")),
                        e.foreach(
                                e.v("members"),
                                "n",
                                e.seq(
                                        e.call(e.mb.log(), e.fld(e.v("n"), "name")),
                                        logStr(e, e.fld(e.v("n"), "group", "members", "len")))))));
        assertIterableEquals(TList.of("2", "a", "2", "b", "2"), messages(compileOk(modules)));
    }
}
