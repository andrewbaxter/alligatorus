package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.eval.ExprErr;
import compilerxyz.main.langhelp.CacheView;
import compilerxyz.main.langhelp.CacheViewLocal;
import compilerxyz.main.langhelp.Compile;
import compilerxyz.main.langhelp.cache.CacheClient;
import compilerxyz.main.langhelp.cache.CacheReal;
import compilerxyz.main.langhelp.serve.ServeExport;
import compilerxyz.main.langserver.SourceLocal;
import compilerxyz.main.langserver.SourceLocalData;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public final class T0222ServeExportTest {
    private static final String WASM = "\0asm\1\0\0\0";

    private static CacheView view(CacheReal cache) {
        return new CacheViewLocal(cache, CacheClient.local(), Helpers.emptyImportCredentials());
    }

    private static List<String> listOf(CacheView cache, Artifact artifact, TList<String> path) {
        return switch (ServeExport.exportList(cache, artifact, path)) {
            case Result.Ok<TList<String>, String> result -> {
                var out = new ArrayList<String>();
                for (var entry : result.value()) out.add(entry);
                yield out;
            }
            case Result.Err<TList<String>, String> result -> throw new AssertionError("list failed: " + result.error());
        };
    }

    private static String textOf(CacheView cache, Artifact artifact, TList<String> path) {
        return switch (ServeExport.exportRead(cache, artifact, path)) {
            case Result.Ok<byte[], String> result -> new String(result.value(), StandardCharsets.UTF_8);
            case Result.Err<byte[], String> result -> throw new AssertionError("read failed: " + result.error());
        };
    }

    @Test
    public void test00000DescribeAndRead(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var dirType = e.mb.builtin("types", "dir");
        var lib = tmp.resolve("editor.at");
        T0047FileTest.writeModule(
                lib,
                TList.of(e.ret(e.lower(e.seq(
                        e.let("d", e.define()),
                        e.let("editor_o", e.defObject(e.v("d"), "editor")),
                        e.objectImpl(
                                e.v("editor_o"),
                                e.rec(
                                        e.p("files", dirType),
                                        e.p("name", e.mb.typesString()),
                                        e.p("input", e.strListType()),
                                        e.p(
                                                "output",
                                                e.listType(e.rec(
                                                        e.p("name", e.mb.typesString()),
                                                        e.p(
                                                                "source",
                                                                e.mb.call(e.mb.typesOption(), e.mb.typesString()))))))),
                        e.let("build_b", e.defFunc(e.v("d"), "build")),
                        e.funcImpl(
                                e.v("build_b"),
                                dirType,
                                e.retSome(e.fld(e.v("editor_o"), "type")),
                                e.mb.optNoneType(),
                                e.stage(e.call(
                                        e.lower(e.fld(e.v("editor_o"), "new")),
                                        e.rec(
                                                e.p("files", e.v("arg")),
                                                e.p("name", e.s("Hello")),
                                                e.p("input", e.strList(e.s("txt"), e.s("md"))),
                                                e.p(
                                                        "output",
                                                        e.listNew(
                                                                e.rec(
                                                                        e.p("name", e.mb.typesString()),
                                                                        e.p(
                                                                                "source",
                                                                                e.mb.call(
                                                                                        e.mb.typesOption(),
                                                                                        e.mb.typesString()))),
                                                                e.rec(
                                                                        e.p("name", e.s("image")),
                                                                        e.p(
                                                                                "source",
                                                                                e.optSome(
                                                                                        e.mb.typesString(),
                                                                                        e.s("lib/image.at")))),
                                                                e.rec(
                                                                        e.p("name", e.s("editor")),
                                                                        e.p(
                                                                                "source",
                                                                                e.optNone(e.mb.typesString()))))))))),
                        e.finish(e.v("d")),
                        e.ret(e.rec(e.p("build", e.fld(e.v("build_b"), "func")))))))));
        var main = tmp.resolve("main.at");
        T0047FileTest.writeModule(
                main,
                TList.of(
                        e.let("editor", e.importLocal("editor", "editor.at")),
                        e.ret(e.call(
                                e.fld(e.v("editor"), "build"),
                                e.call(
                                        e.mb.builtin("dir"),
                                        e.mapNew(
                                                e.mb.typesString(),
                                                e.call(e.mb.typesArray(), e.mb.typesByte()),
                                                e.p("main.wasm", T0048ExecTest.bytesOf(e, WASM)),
                                                e.p("notes.txt", T0048ExecTest.bytesOf(e, "hi\n"))))))));
        try (var cache = new CacheReal(tmp.resolve("cache"))) {
            var res = Helpers.compile(Helpers.newGxReal(cache), new SourceSpecAbsolute.Local(main.toString()));
            Compile.CompileResult out = switch (res) {
                case Result.Ok<Compile.CompileResult, TList<ExprErr>> result -> result.value();
                case Result.Err<Compile.CompileResult, TList<ExprErr>> result ->
                    throw new AssertionError("compile failed: " + result.error());
            };
            assertTrue(out.artifact().optIsSome(), "root module exported nothing");
            Artifact artifact = out.artifact().optUnwrap();
            var export = ServeExport.exportDescribe(view(cache), artifact);
            assertTrue(export.optIsSome(), "export not described");
            assertEquals("editor", export.optUnwrap().typeName().orElseThrow());
            assertEquals(
                    new SourceLocal(new SourceLocalData(lib.toString())),
                    export.optUnwrap().typeSource().orElseThrow());
            var read = ServeExport.exportRead(view(cache), artifact, TList.of("files", "main.wasm"));
            switch (read) {
                case Result.Ok<byte[], String> result ->
                    assertArrayEquals(WASM.getBytes(StandardCharsets.UTF_8), result.value());
                case Result.Err<byte[], String> result -> throw new AssertionError("read failed: " + result.error());
            }
            var missing = ServeExport.exportRead(view(cache), artifact, TList.of("files", "nope"));
            switch (missing) {
                case Result.Ok<byte[], String> result -> throw new AssertionError("read a missing entry");
                case Result.Err<byte[], String> result ->
                    assertEquals("the dir at /files has no entry nope", result.error());
            }
            assertEquals(List.of("files", "name", "input", "output"), listOf(view(cache), artifact, TList.of()));
            assertEquals("Hello", textOf(view(cache), artifact, TList.of("name")));
            assertEquals(List.of("0", "1"), listOf(view(cache), artifact, TList.of("input")));
            assertEquals("txt", textOf(view(cache), artifact, TList.of("input", "0")));
            assertEquals("md", textOf(view(cache), artifact, TList.of("input", "1")));
            assertEquals(List.of("0", "1"), listOf(view(cache), artifact, TList.of("output")));
            assertEquals(List.of("name", "source"), listOf(view(cache), artifact, TList.of("output", "0")));
            assertEquals("image", textOf(view(cache), artifact, TList.of("output", "0", "name")));
            assertEquals(List.of("some"), listOf(view(cache), artifact, TList.of("output", "0", "source")));
            assertEquals("lib/image.at", textOf(view(cache), artifact, TList.of("output", "0", "source", "some")));
            assertEquals("editor", textOf(view(cache), artifact, TList.of("output", "1", "name")));
            assertEquals(List.of(), listOf(view(cache), artifact, TList.of("output", "1", "source")));
            assertEquals(List.of("main.wasm", "notes.txt"), listOf(view(cache), artifact, TList.of("files")));
            switch (ServeExport.exportList(view(cache), artifact, TList.of("files", "notes.txt"))) {
                case Result.Ok<TList<String>, String> result -> throw new AssertionError("listed a file's parts");
                case Result.Err<TList<String>, String> result ->
                    assertEquals("the file at /files/notes.txt has no parts", result.error());
            }
            switch (ServeExport.exportRead(view(cache), artifact, TList.of("input", "2"))) {
                case Result.Ok<byte[], String> result -> throw new AssertionError("read past the list's end");
                case Result.Err<byte[], String> result ->
                    assertEquals("the list at /input has 2 elements, not 2", result.error());
            }
        }
    }

    @Test
    public void test00100DirHtmlNestedRead(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var main = tmp.resolve("main.at");
        T0047FileTest.writeModule(
                main,
                TList.of(e.ret(e.call(
                        e.mb.builtin("dir_html"),
                        e.mapNew(
                                e.mb.typesString(),
                                e.call(e.mb.typesArray(), e.mb.typesByte()),
                                e.p("index.html", T0048ExecTest.bytesOf(e, "<link href=css/site.css>")),
                                e.p("css/site.css", T0048ExecTest.bytesOf(e, "h1 {}")))))));
        try (var cache = new CacheReal(tmp.resolve("cache"))) {
            var res = Helpers.compile(Helpers.newGxReal(cache), new SourceSpecAbsolute.Local(main.toString()));
            Compile.CompileResult out = switch (res) {
                case Result.Ok<Compile.CompileResult, TList<ExprErr>> result -> result.value();
                case Result.Err<Compile.CompileResult, TList<ExprErr>> result ->
                    throw new AssertionError("compile failed: " + result.error());
            };
            assertTrue(out.artifact().optIsSome(), "root module exported nothing");
            Artifact artifact = out.artifact().optUnwrap();
            var export = ServeExport.exportDescribe(view(cache), artifact);
            assertTrue(export.optIsSome(), "export not described");
            assertEquals("dir_html", export.optUnwrap().exporter());
            assertEquals(List.of("index.html", "css/site.css"), listOf(view(cache), artifact, TList.of()));
            assertEquals("<link href=css/site.css>", textOf(view(cache), artifact, TList.of("index.html")));
            assertEquals("h1 {}", textOf(view(cache), artifact, TList.of("css", "site.css")));
            switch (ServeExport.exportRead(view(cache), artifact, TList.of("css"))) {
                case Result.Ok<byte[], String> result -> throw new AssertionError("read a directory as a file");
                case Result.Err<byte[], String> result -> {}
            }
        }
    }

    @Test
    public void test00200UnionStep(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var main = tmp.resolve("main.at");
        T0047FileTest.writeModule(
                main,
                TList.of(
                        e.let(
                                "lib",
                                e.lower(e.seq(
                                        e.let("d", e.define()),
                                        e.let("u", e.call(e.fld(e.v("d"), "union"), e.mb.tupleOf())),
                                        e.let(
                                                "new_a",
                                                e.call(
                                                        e.fld(e.v("u"), "variant"),
                                                        e.rec(
                                                                e.p("tag", e.s("a")),
                                                                e.p("type_ref", e.rec(e.p("x", e.mb.typesString())))))),
                                        e.let(
                                                "new_b",
                                                e.call(
                                                        e.fld(e.v("u"), "variant"),
                                                        e.rec(
                                                                e.p("tag", e.s("b")),
                                                                e.p("type_ref", e.mb.typesString())))),
                                        e.finish(e.v("d")),
                                        e.ret(e.rec(
                                                e.p("type", e.fld(e.v("u"), "type")),
                                                e.p("a", e.v("new_a")),
                                                e.p("b", e.v("new_b"))))))),
                        e.ret(e.rec(e.p(
                                "items",
                                e.listNew(
                                        e.fld(e.v("lib"), "type"),
                                        e.call(e.fld(e.v("lib"), "a"), e.rec(e.p("x", e.s("hi")))),
                                        e.call(e.fld(e.v("lib"), "b"), e.s("yo"))))))));
        try (var cache = new CacheReal(tmp.resolve("cache"))) {
            var res = Helpers.compile(Helpers.newGxReal(cache), new SourceSpecAbsolute.Local(main.toString()));
            Compile.CompileResult out = switch (res) {
                case Result.Ok<Compile.CompileResult, TList<ExprErr>> result -> result.value();
                case Result.Err<Compile.CompileResult, TList<ExprErr>> result ->
                    throw new AssertionError("compile failed: " + result.error());
            };
            assertTrue(out.artifact().optIsSome(), "root module exported nothing");
            Artifact artifact = out.artifact().optUnwrap();
            assertEquals(List.of("a"), listOf(view(cache), artifact, TList.of("items", "0")));
            assertEquals(List.of("x"), listOf(view(cache), artifact, TList.of("items", "0", "a")));
            assertEquals("hi", textOf(view(cache), artifact, TList.of("items", "0", "a", "x")));
            assertEquals(List.of("b"), listOf(view(cache), artifact, TList.of("items", "1")));
            assertEquals("yo", textOf(view(cache), artifact, TList.of("items", "1", "b")));
            switch (ServeExport.exportRead(view(cache), artifact, TList.of("items", "1", "a"))) {
                case Result.Ok<byte[], String> result -> throw new AssertionError("read the inactive variant");
                case Result.Err<byte[], String> result ->
                    assertEquals("the union at /items/1 is variant b, not a", result.error());
            }
        }
    }
}
