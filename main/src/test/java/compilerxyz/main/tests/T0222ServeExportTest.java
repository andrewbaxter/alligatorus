package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.eval.ExprErr;
import compilerxyz.main.langhelp.Compile;
import compilerxyz.main.langhelp.cache.CacheReal;
import compilerxyz.main.langhelp.serve.ServeExport;
import compilerxyz.main.langserver.SourceLocal;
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

    private static List<String> listOf(CacheReal cache, Artifact artifact, TList<String> path) {
        return switch (ServeExport.exportList(cache, artifact, path)) {
            case Result.Ok<TList<String>, String> ok -> {
                var out = new ArrayList<String>();
                for (var entry : ok.value()) out.add(entry);
                yield out;
            }
            case Result.Err<TList<String>, String> err -> throw new AssertionError("list failed: " + err.error());
        };
    }

    private static String textOf(CacheReal cache, Artifact artifact, TList<String> path) {
        return switch (ServeExport.exportRead(cache, artifact, path)) {
            case Result.Ok<byte[], String> ok -> new String(ok.value(), StandardCharsets.UTF_8);
            case Result.Err<byte[], String> err -> throw new AssertionError("read failed: " + err.error());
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
                                                e.listType(
                                                        e.rec(
                                                                e.p("name", e.mb.typesString()),
                                                                e.p(
                                                                        "source",
                                                                        e.mb.call(
                                                                                e.mb.typesOption(),
                                                                                e.mb.typesString()))))))),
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
            Compile.CompileResult out =
                    switch (res) {
                        case Result.Ok<Compile.CompileResult, TList<ExprErr>> ok -> ok.value();
                        case Result.Err<Compile.CompileResult, TList<ExprErr>> err ->
                            throw new AssertionError("compile failed: " + err.error());
                    };
            assertTrue(out.artifact().optIsSome(), "root module exported nothing");
            Artifact artifact = out.artifact().optUnwrap();
            var export = ServeExport.exportDescribe(cache, artifact);
            assertTrue(export.optIsSome(), "export not described");
            assertEquals("editor", export.optUnwrap().typeName().optUnwrap());
            assertEquals(
                    new SourceLocal(lib.toString()),
                    export.optUnwrap().typeSource().optUnwrap());
            var read = ServeExport.exportRead(cache, artifact, TList.of("files", "main.wasm"));
            switch (read) {
                case Result.Ok<byte[], String> ok ->
                    assertArrayEquals(WASM.getBytes(StandardCharsets.UTF_8), ok.value());
                case Result.Err<byte[], String> err -> throw new AssertionError("read failed: " + err.error());
            }
            var missing = ServeExport.exportRead(cache, artifact, TList.of("files", "nope"));
            switch (missing) {
                case Result.Ok<byte[], String> ok -> throw new AssertionError("read a missing entry");
                case Result.Err<byte[], String> err -> assertEquals("the dir at /files has no entry nope", err.error());
            }
            assertEquals(List.of("files", "name", "input", "output"), listOf(cache, artifact, TList.of()));
            assertEquals("Hello", textOf(cache, artifact, TList.of("name")));
            assertEquals(List.of("0", "1"), listOf(cache, artifact, TList.of("input")));
            assertEquals("txt", textOf(cache, artifact, TList.of("input", "0")));
            assertEquals("md", textOf(cache, artifact, TList.of("input", "1")));
            assertEquals(List.of("0", "1"), listOf(cache, artifact, TList.of("output")));
            assertEquals(List.of("name", "source"), listOf(cache, artifact, TList.of("output", "0")));
            assertEquals("image", textOf(cache, artifact, TList.of("output", "0", "name")));
            assertEquals(List.of("some"), listOf(cache, artifact, TList.of("output", "0", "source")));
            assertEquals("lib/image.at", textOf(cache, artifact, TList.of("output", "0", "source", "some")));
            assertEquals("editor", textOf(cache, artifact, TList.of("output", "1", "name")));
            assertEquals(List.of(), listOf(cache, artifact, TList.of("output", "1", "source")));
            assertEquals(List.of("main.wasm", "notes.txt"), listOf(cache, artifact, TList.of("files")));
            switch (ServeExport.exportList(cache, artifact, TList.of("files", "notes.txt"))) {
                case Result.Ok<TList<String>, String> ok -> throw new AssertionError("listed a file's parts");
                case Result.Err<TList<String>, String> err ->
                    assertEquals("the file at /files/notes.txt has no parts", err.error());
            }
            switch (ServeExport.exportRead(cache, artifact, TList.of("input", "2"))) {
                case Result.Ok<byte[], String> ok -> throw new AssertionError("read past the list's end");
                case Result.Err<byte[], String> err ->
                    assertEquals("the list at /input has 2 elements, not 2", err.error());
            }
        }
    }
}
