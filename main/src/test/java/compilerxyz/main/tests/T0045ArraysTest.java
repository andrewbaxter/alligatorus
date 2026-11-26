package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import compilerxyz.main.eval.ExprErr;
import compilerxyz.main.eval.builtin.Dir;
import compilerxyz.main.langhelp.ArtifactResolve;
import compilerxyz.main.langhelp.Compile;
import compilerxyz.main.langhelp.cache.CacheReal;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import java.io.IOException;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public final class T0045ArraysTest {
    @Test
    public void test00000BuiltinByteArray() {
        var mb = new TestMb();
        var modules = new TMap<String, SourceModule>();
        modules.put(
                "main",
                new SourceModule.V1(TList.of(
                        mb.bind("bytes", mb.call(mb.evalStrUtf8(), mb.str("hé"))),
                        mb.bind("typed", mb.as(mb.scopeUse("bytes"), mb.call(mb.typesArray(), mb.typesByte()))),
                        mb.call(
                                mb.log(),
                                mb.call(
                                        mb.field(mb.field(mb.scopeUse("typed"), mb.str("len")), mb.str("to_string")),
                                        mb.tupleOf())),
                        mb.call(
                                mb.log(),
                                mb.call(
                                        mb.field(
                                                mb.call(mb.field(mb.scopeUse("typed"), mb.str("get")), mb.num(1)),
                                                mb.str("to_string")),
                                        mb.tupleOf())),
                        mb.foreach(
                                mb.scopeUse("typed"),
                                mb.str("e"),
                                mb.seqOf(mb.call(
                                        mb.log(),
                                        mb.call(mb.field(mb.scopeUse("e"), mb.str("to_string")), mb.tupleOf())))))));
        var gx = Helpers.newGx(modules);
        var res = Helpers.compile(gx, new SourceSpecAbsolute.Virtual("main"));
        Result.Ok<Compile.CompileResult, TList<ExprErr>> resOk;
        switch (res) {
            case Result.Ok<Compile.CompileResult, TList<ExprErr>> result -> resOk = result;
            case Result.Err<Compile.CompileResult, TList<ExprErr>> result ->
                throw new AssertionError("compile failed: " + res);
        }
        var logs = resOk.value().logs();
        assertEquals(5, logs.size());
        assertEquals("3", logs.get(0).message());
        assertEquals("-61", logs.get(1).message());
        assertEquals("104", logs.get(2).message());
        assertEquals("-61", logs.get(3).message());
        assertEquals("-87", logs.get(4).message());
    }

    private static SourceExpr byteOf(TestMbShorthand e, int value) {
        return e.mb.as(e.n(value), e.mb.typesByte());
    }

    private static SourceExpr byteArrayType(TestMbShorthand e) {
        return e.call(e.mb.typesArray(), e.mb.typesByte());
    }

    private static SourceExpr logStr(TestMbShorthand e, SourceExpr value) {
        return e.call(e.mb.log(), e.toStr(value));
    }

    private static SourceExpr intArrayType(TestMbShorthand e) {
        return e.call(e.mb.typesArray(), e.mb.typesInt());
    }

    private static Compile.CompileResult compileModules(TMap<String, SourceModule> modules) {
        return switch (Helpers.compile(Helpers.newGx(modules), new SourceSpecAbsolute.Virtual("main"))) {
            case Result.Ok<Compile.CompileResult, TList<ExprErr>> result -> result.value();
            case Result.Err<Compile.CompileResult, TList<ExprErr>> result ->
                throw new AssertionError("compile failed: " + result.error());
        };
    }

    private static Compile.CompileResult compileMain(TList<SourceExpr> exprs) {
        var modules = new TMap<String, SourceModule>();
        modules.put("main", new SourceModule.V1(exprs));
        return compileModules(modules);
    }

    private static TList<String> messages(Compile.CompileResult result) {
        var out = new TList<String>();
        for (var entry : result.logs()) out.add(entry.message());
        return out;
    }

    @Test
    public void test00010ByteListToArray() {
        var e = new TestMbShorthand();
        var logs = compileMain(TList.of(
                        e.let("l", e.listNew(e.mb.typesByte(), byteOf(e, 104), byteOf(e, -61))),
                        e.push(e.v("l"), byteOf(e, -87)),
                        e.let("a", e.mb.as(e.v("l"), byteArrayType(e))),
                        logStr(e, e.fld(e.v("a"), "len")),
                        e.foreach(e.v("a"), "x", logStr(e, e.v("x"))),
                        logStr(e, e.call(e.fld(e.v("a"), "get"), e.intOf(2)))))
                .logs();
        assertEquals(5, logs.size());
        assertEquals("3", logs.get(0).message());
        assertEquals("104", logs.get(1).message());
        assertEquals("-61", logs.get(2).message());
        assertEquals("-87", logs.get(3).message());
        assertEquals("-87", logs.get(4).message());
    }

    @Test
    public void test00020EmptyListToArray() {
        var e = new TestMbShorthand();
        var logs = compileMain(TList.of(
                        e.let("a", e.mb.as(e.listNew(e.mb.typesByte()), byteArrayType(e))),
                        logStr(e, e.fld(e.v("a"), "len")),
                        e.foreach(e.v("a"), "x", logStr(e, e.v("x")))))
                .logs();
        assertEquals(1, logs.size());
        assertEquals("0", logs.get(0).message());
    }

    @Test
    public void test00030StringListToArray() {
        var e = new TestMbShorthand();
        var logs = compileMain(TList.of(
                        e.let(
                                "a",
                                e.mb.as(
                                        e.strList(e.dstr("x"), e.dstr("yz")),
                                        e.call(e.mb.typesArray(), e.mb.typesString()))),
                        logStr(e, e.fld(e.v("a"), "len")),
                        e.foreach(e.v("a"), "x", e.call(e.mb.log(), e.v("x")))))
                .logs();
        assertEquals(3, logs.size());
        assertEquals("2", logs.get(0).message());
        assertEquals("x", logs.get(1).message());
        assertEquals("yz", logs.get(2).message());
    }

    @Test
    public void test00040ListOfOtherElementRefused() {
        var e = new TestMbShorthand();
        var modules = new TMap<String, SourceModule>();
        modules.put(
                "main",
                new SourceModule.V1(TList.of(
                        e.let("l", e.listNew(e.mb.typesInt(), e.intOf(1))),
                        e.let("a", e.mb.as(e.v("l"), byteArrayType(e))),
                        logStr(e, e.fld(e.v("a"), "len")))));
        switch (Helpers.compile(Helpers.newGx(modules), new SourceSpecAbsolute.Virtual("main"))) {
            case Result.Ok<Compile.CompileResult, TList<ExprErr>> result -> throw new AssertionError("compiled");
            case Result.Err<Compile.CompileResult, TList<ExprErr>> result -> {}
        }
    }

    @Test
    public void test00050ByteListToDirFile(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var main = tmp.resolve("main.at");
        Helpers.writeModule(
                main,
                TList.of(
                        e.let("l", e.listNew(e.mb.typesByte())),
                        e.foreach(e.call(e.mb.evalStrUtf8(), e.s("hé")), "x", e.push(e.v("l"), e.v("x"))),
                        e.push(e.v("l"), byteOf(e, 10)),
                        e.ret(e.call(
                                e.mb.builtin("dir"),
                                e.mapNew(
                                        e.mb.typesString(),
                                        byteArrayType(e),
                                        e.p("a.txt", e.mb.as(e.v("l"), byteArrayType(e))))))));
        Dir dir;
        try (var cache = new CacheReal(tmp.resolve("cache"))) {
            var out =
                    switch (Helpers.compile(Helpers.newGxReal(cache), new SourceSpecAbsolute.Local(main.toString()))) {
                        case Result.Ok<Compile.CompileResult, TList<ExprErr>> result -> result.value();
                        case Result.Err<Compile.CompileResult, TList<ExprErr>> result ->
                            throw new AssertionError("compile failed: " + result.error());
                    };
            assertTrue(out.artifact().optIsSome(), "root module exported nothing");
            dir = switch (ArtifactResolve.artifactResolveDir(
                    cache, out.artifact().optUnwrap())) {
                case Result.Ok<Dir, String> result -> result.value();
                case Result.Err<Dir, String> result -> throw new AssertionError("not a dir: " + result.error());
            };
        }
        assertArrayEquals(
                new byte[] {104, -61, -87, 10}, dir.files().getOpt("a.txt").optUnwrap());
    }

    @Test
    public void test00060ArrayIsACopyOfTheList() {
        var e = new TestMbShorthand();
        var logs = messages(compileMain(TList.of(
                e.let("l", e.listNew(e.mb.typesByte(), byteOf(e, 1), byteOf(e, 2))),
                e.let("a", e.mb.as(e.v("l"), byteArrayType(e))),
                e.push(e.v("l"), byteOf(e, 3)),
                logStr(e, e.fld(e.v("a"), "len")),
                logStr(e, e.fld(e.v("l"), "len")),
                e.foreach(e.v("l"), "x", logStr(e, e.v("x"))))));
        assertIterableEquals(TList.of("2", "3", "1", "2", "3"), logs);
    }

    @Test
    public void test00070ListElementsConvertToArrayElement() {
        var e = new TestMbShorthand();
        var logs = messages(compileMain(TList.of(
                e.let("l", e.listNew(e.mb.typesByte(), byteOf(e, 104), byteOf(e, -61))),
                e.let("a", e.mb.as(e.v("l"), intArrayType(e))),
                e.let("i", e.mb.as(e.call(e.fld(e.v("a"), "get"), e.intOf(1)), e.mb.typesInt())),
                logStr(e, e.fld(e.v("a"), "len")),
                logStr(e, e.v("i")),
                e.foreach(e.v("a"), "x", logStr(e, e.v("x"))))));
        assertIterableEquals(TList.of("2", "-61", "104", "-61"), logs);
    }

    @Test
    public void test00080LiftedListToArray() {
        var e = new TestMbShorthand();
        var logs = messages(compileMain(TList.of(
                e.let(
                        "m",
                        e.lower(e.seq(e.ret(e.rec(
                                e.p("bytes", e.listNew(e.mb.typesByte(), byteOf(e, 7), byteOf(e, -8))),
                                e.p("strs", e.strList(e.dstr("p"), e.dstr("qr")))))))),
                e.let("b", e.mb.as(e.fld(e.v("m"), "bytes"), byteArrayType(e))),
                e.let("s", e.mb.as(e.fld(e.v("m"), "strs"), e.call(e.mb.typesArray(), e.mb.typesString()))),
                e.let("i", e.mb.as(e.fld(e.v("m"), "bytes"), intArrayType(e))),
                e.foreach(e.v("b"), "x", logStr(e, e.v("x"))),
                e.foreach(e.v("s"), "x", e.call(e.mb.log(), e.v("x"))),
                e.foreach(e.v("i"), "x", logStr(e, e.v("x"))))));
        assertIterableEquals(TList.of("7", "-8", "p", "qr", "7", "-8"), logs);
    }

    @Test
    public void test00090ImportedConstListToArray() {
        var e = new TestMbShorthand();
        var modules = new TMap<String, SourceModule>();
        modules.put(
                "lib",
                new SourceModule.V1(TList.of(e.ret(e.lower(e.seq(e.ret(e.rec(
                        e.p("bytes", e.listNew(e.mb.typesByte(), byteOf(e, 5), byteOf(e, 6))),
                        e.p("strs", e.strList(e.dstr("u"), e.dstr("vw")))))))))));
        modules.put(
                "main",
                new SourceModule.V1(TList.of(
                        e.let("m", e.mb.importExpr(e.s("lib"))),
                        e.let("b", e.mb.as(e.fld(e.v("m"), "bytes"), byteArrayType(e))),
                        e.let("i", e.mb.as(e.fld(e.v("m"), "bytes"), intArrayType(e))),
                        e.let("s", e.mb.as(e.fld(e.v("m"), "strs"), e.call(e.mb.typesArray(), e.mb.typesString()))),
                        e.foreach(e.v("b"), "x", logStr(e, e.v("x"))),
                        e.foreach(e.v("i"), "x", logStr(e, e.v("x"))),
                        e.foreach(e.v("s"), "x", e.call(e.mb.log(), e.v("x"))))));
        assertIterableEquals(TList.of("5", "6", "5", "6", "u", "vw"), messages(compileModules(modules)));
    }

    @Test
    public void test00100ArrayToListConvertsElements() {
        var e = new TestMbShorthand();
        var logs = messages(compileMain(TList.of(
                e.let("a", e.mb.as(e.call(e.mb.evalStrUtf8(), e.s("hé")), byteArrayType(e))),
                e.let("l", e.mb.as(e.v("a"), e.listType(e.mb.typesInt()))),
                e.push(e.v("l"), e.intOf(1000)),
                e.foreach(e.v("l"), "x", logStr(e, e.v("x"))))));
        assertIterableEquals(TList.of("104", "-61", "-87", "1000"), logs);
    }

    @Test
    public void test00110LiftedArrayToList() {
        var e = new TestMbShorthand();
        var logs = messages(compileMain(TList.of(
                e.let("m", e.lower(e.seq(e.ret(e.mb.as(e.call(e.mb.evalStrUtf8(), e.s("hé")), byteArrayType(e)))))),
                e.let("l", e.mb.as(e.v("m"), e.listType(e.mb.typesByte()))),
                e.let("i", e.mb.as(e.v("m"), e.listType(e.mb.typesInt()))),
                e.push(e.v("i"), e.intOf(1000)),
                e.foreach(e.v("l"), "x", logStr(e, e.v("x"))),
                e.foreach(e.v("i"), "x", logStr(e, e.v("x"))))));
        assertIterableEquals(TList.of("104", "-61", "-87", "104", "-61", "-87", "1000"), logs);
    }

    @Test
    public void test00120DroppingListElementsRefused() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var modules = new TMap<String, SourceModule>();
        modules.put(
                "main",
                new SourceModule.V1(TList.of(
                        e.let("canary", e.lower(T0130DropThrowTest.makeCanaryInstance(mb, "Canary", "dropped"))),
                        e.let(
                                "l",
                                e.listNew(
                                        e.v("canary"),
                                        mb.as(mb.as(e.s("a"), mb.typesString()), e.v("canary")),
                                        mb.as(mb.as(e.s("b"), mb.typesString()), e.v("canary")))),
                        e.let("a", mb.as(e.v("l"), e.call(mb.typesArray(), e.v("canary")))),
                        logStr(e, e.fld(e.v("a"), "len")))));
        switch (Helpers.compile(Helpers.newGx(modules), new SourceSpecAbsolute.Virtual("main"))) {
            case Result.Ok<Compile.CompileResult, TList<ExprErr>> result -> throw new AssertionError("compiled");
            case Result.Err<Compile.CompileResult, TList<ExprErr>> result -> {}
        }
    }
}
