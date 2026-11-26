package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertIterableEquals;

import compilerxyz.main.langhelp.Compile;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import org.junit.jupiter.api.Test;

public final class T0225MapRecordListTest {
    private static TList<String> compileLogs(SourceExpr main) {
        var modules = new TMap<String, SourceModule>();
        modules.put("main", new SourceModule.V1(TList.of(main)));
        var res = Helpers.compile(Helpers.newGx(modules), new SourceSpecAbsolute.Virtual("main"));
        Result.Ok<Compile.CompileResult, ?> ok;
        switch (res) {
            case Result.Ok<Compile.CompileResult, ?> result -> ok = result;
            case Result.Err<Compile.CompileResult, ?> result -> throw new AssertionError("compile failed: " + res);
        }
        var out = new TList<String>();
        for (var log : ok.value().logs()) out.add(log.message());
        return out;
    }

    private static SourceExpr recordType(TestMbShorthand e) {
        return e.lower(e.seq(
                e.let(
                        "m",
                        e.mapNew(
                                e.mb.typesConstkey(),
                                e.mb.evalType(),
                                e.p("kind", e.mb.typesInt()),
                                e.p("path", e.strListType()))),
                e.ret(e.call(e.mb.builtin("types", "record"), e.v("m")))));
    }

    private static SourceExpr entry(TestMbShorthand e, double kind, String... path) {
        var elems = new SourceExpr[path.length];
        for (int i = 0; i < path.length; i++) elems[i] = e.dstr(path[i]);
        return e.mb.as(
                e.rec(e.p("kind", e.mb.as(e.n(kind), e.mb.typesInt())), e.p("path", e.strList(elems))), e.v("t"));
    }

    @Test
    public void test00000RecordWithListAsMapValueThroughForeach() {
        var e = new TestMbShorthand();
        var main = e.seq(
                e.let("t", recordType(e)),
                e.let(
                        "m",
                        e.mapNew(e.mb.typesString(), e.v("t"), e.p("x", entry(e, 1, "a", "b")), e.p("y", entry(e, 2)))),
                e.foreach(
                        e.v("m"),
                        "en",
                        e.seq(
                                e.call(e.mb.log(), e.fld(e.v("en"), "key")),
                                e.call(e.mb.log(), e.toStr(e.fld(e.fld(e.v("en"), "value"), "kind"))),
                                e.foreach(
                                        e.fld(e.fld(e.v("en"), "value"), "path"), "s", e.call(e.mb.log(), e.v("s"))))));
        assertIterableEquals(TList.of("x", "1", "a", "b", "y", "2"), compileLogs(main));
    }

    @Test
    public void test00010RecordWithListAsMapValueThroughGet() {
        var e = new TestMbShorthand();
        var main = e.seq(
                e.let("t", recordType(e)),
                e.let("m", e.mapNew(e.mb.typesString(), e.v("t"), e.p("x", entry(e, 3, "c")))),
                e.let("r", e.callM(e.v("m"), "get", e.dstr("x"))),
                e.call(e.mb.log(), e.toStr(e.fld(e.v("r"), "kind"))),
                e.foreach(e.fld(e.v("r"), "path"), "s", e.call(e.mb.log(), e.v("s"))),
                e.let("l", e.strList()),
                e.foreach(
                        e.v("m"),
                        "en",
                        e.foreach(e.fld(e.fld(e.v("en"), "value"), "path"), "s2", e.push(e.v("l"), e.v("s2")))),
                e.call(e.mb.log(), e.join(e.v("l"), ",")));
        assertIterableEquals(TList.of("3", "c", "c"), compileLogs(main));
    }

    private static SourceExpr borrow(TestMbShorthand e, double id, double kind, String... path) {
        var elems = new SourceExpr[path.length];
        for (int i = 0; i < path.length; i++) elems[i] = e.dstr(path[i]);
        return e.mb.as(
                e.rec(
                        e.p("id", e.mb.as(e.n(id), e.mb.typesInt())),
                        e.p("kind", e.mb.as(e.n(kind), e.mb.typesInt())),
                        e.p("path", e.strList(elems))),
                e.v("bt"));
    }

    @Test
    public void test00020NestedRecordListInMapValueCopied() {
        var e = new TestMbShorthand();
        var main = e.seq(
                e.let(
                        "tys",
                        e.lower(e.seq(
                                e.let(
                                        "bm",
                                        e.mapNew(
                                                e.mb.typesConstkey(),
                                                e.mb.evalType(),
                                                e.p("id", e.mb.typesInt()),
                                                e.p("kind", e.mb.typesInt()),
                                                e.p("path", e.strListType()))),
                                e.let("bt", e.call(e.mb.builtin("types", "record"), e.v("bm"))),
                                e.let(
                                        "lm",
                                        e.mapNew(
                                                e.mb.typesConstkey(),
                                                e.mb.evalType(),
                                                e.p("gen", e.mb.typesInt()),
                                                e.p("items", e.listType(e.v("bt"))))),
                                e.ret(e.rec(
                                        e.p("bt", e.v("bt")),
                                        e.p("lt", e.call(e.mb.builtin("types", "record"), e.v("lm")))))))),
                e.let("bt", e.fld(e.v("tys"), "bt")),
                e.let("lt", e.fld(e.v("tys"), "lt")),
                e.let(
                        "m",
                        e.mapNew(
                                e.mb.typesString(),
                                e.v("lt"),
                                e.p(
                                        "1/7",
                                        e.mb.as(
                                                e.rec(
                                                        e.p("gen", e.mb.as(e.n(1), e.mb.typesInt())),
                                                        e.p(
                                                                "items",
                                                                e.listNew(
                                                                        e.v("bt"),
                                                                        borrow(e, 10, 0, "a"),
                                                                        borrow(e, 11, 1, "a", "b")))),
                                                e.v("lt"))))),
                e.let("adds", e.listNew(e.v("lt"))),
                e.foreach(
                        e.v("m"),
                        "en",
                        e.seq(
                                e.let("v", e.fld(e.v("en"), "value")),
                                e.let("items", e.listNew(e.v("bt"))),
                                e.foreach(
                                        e.fld(e.v("v"), "items"),
                                        "b",
                                        e.push(
                                                e.v("items"),
                                                e.mb.as(
                                                        e.rec(
                                                                e.p("id", e.fld(e.v("b"), "id")),
                                                                e.p("kind", e.fld(e.v("b"), "kind")),
                                                                e.p("path", e.fld(e.v("b"), "path"))),
                                                        e.v("bt")))),
                                e.push(
                                        e.v("adds"),
                                        e.mb.as(
                                                e.rec(
                                                        e.p("gen", e.mb.as(e.n(2), e.mb.typesInt())),
                                                        e.p("items", e.v("items"))),
                                                e.v("lt"))))),
                e.foreach(
                        e.v("adds"),
                        "ad",
                        e.foreach(
                                e.fld(e.v("ad"), "items"),
                                "b2",
                                e.call(
                                        e.mb.log(),
                                        e.cat(
                                                e.toStr(e.fld(e.v("b2"), "id")),
                                                e.s(":"),
                                                e.toStr(e.fld(e.v("b2"), "kind")),
                                                e.s(":"),
                                                e.join(e.fld(e.v("b2"), "path"), "."))))),
                e.let("got", e.callM(e.v("m"), "get", e.dstr("1/7"))),
                e.foreach(e.fld(e.v("got"), "items"), "b3", e.call(e.mb.log(), e.toStr(e.fld(e.v("b3"), "id")))));
        assertIterableEquals(TList.of("10:0:a", "11:1:a.b", "10", "11"), compileLogs(main));
    }
}
