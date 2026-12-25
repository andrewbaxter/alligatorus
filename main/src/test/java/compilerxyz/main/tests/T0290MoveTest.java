package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import compilerxyz.main.langhelp.CacheViewLocal;
import compilerxyz.main.langhelp.cache.CacheClient;
import compilerxyz.main.langhelp.cache.CacheReal;
import compilerxyz.main.langhelp.tools.ToolMove;
import compilerxyz.main.langhelp.tools.ToolResult;
import compilerxyz.main.safejson.JsonValueArray;
import compilerxyz.main.safejson.JsonValueBoolean;
import compilerxyz.main.safejson.JsonValueObject;
import compilerxyz.main.safejson.JsonValueString;
import compilerxyz.main.safejson.JsonValues;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public final class T0290MoveTest {
    private static Result<ToolResult, String> move(CacheReal cache, Path file, SourceExpr at, String destination)
            throws IOException {
        var args = "{\"source\": {\"local\": {\"path\": " + JsonValues.serialize(new JsonValueString(file.toString()))
                + "}}, \"import_state\": 0, \"expr\": " + at.id().value() + ", \"destination\": "
                + JsonValues.serialize(new JsonValueString(destination)) + "}";
        var result = new ToolMove()
                .toolRun(
                        new CacheViewLocal(cache, CacheClient.local(), Helpers.emptyImportCredentials()),
                        (JsonValueObject) JsonValues.parse(args));
        switch (result) {
            case Result.Ok<ToolResult, String> outcome ->
                Helpers.applyToolEdits(outcome.value().edits());
            case Result.Err<ToolResult, String> outcome -> {}
        }
        return result;
    }

    @Test
    public void test00000MoveExportedBindingWithItsImport(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var src = tmp.resolve("src");
        Files.createDirectories(src.resolve("sub"));
        var util = src.resolve("util.at");
        var lib = src.resolve("lib.at");
        var dest = src.resolve("sub").resolve("dest.at");
        var main = src.resolve("main.at");
        Helpers.writeModule(util, TList.of(e.ret(e.s("u"))));
        var shout = e.let("shout", e.cat(e.v("u"), e.s("!")));
        var local = e.let("local", e.cat(e.v("shout"), e.s("?")));
        Helpers.writeModule(
                lib,
                TList.of(
                        e.let("u", e.importLocal("util", "util.at")),
                        shout,
                        local,
                        e.ret(e.rec(e.p("shout", e.v("shout")), e.p("local", e.v("local"))))));
        Helpers.writeModule(dest, TList.of(e.ret(e.rec(e.p("other", e.s("o"))))));
        Helpers.writeModule(
                main,
                TList.of(
                        e.let("lib", e.importLocal("lib", "lib.at")),
                        e.call(e.mb.log(), e.fld(e.v("lib"), "shout")),
                        e.call(e.mb.log(), e.fld(e.v("lib"), "local"))));
        var cacheDir = tmp.resolve("cache");
        var logs = Helpers.compileOk(main, cacheDir).logs();
        assertEquals("u!", logs.get(0).message());
        assertEquals("u!?", logs.get(1).message());
        try (var cache = new CacheReal(cacheDir)) {
            var refused = switch (move(cache, lib, local, "sub/dest.at")) {
                case Result.Ok<ToolResult, String> outcome -> throw new AssertionError("expected a refusal");
                case Result.Err<ToolResult, String> outcome -> outcome.error();
            };
            assertTrue(refused.contains("is not an import"), refused);
            var moved = switch (move(cache, lib, shout, "sub/dest.at")) {
                case Result.Ok<ToolResult, String> outcome -> outcome.value();
                case Result.Err<ToolResult, String> outcome -> throw new AssertionError(outcome.error());
            };
            var report = (JsonValueObject) moved.report();
            assertEquals(1, ((JsonValueArray) report.get("imports_copied").optUnwrap()).len(), moved.toString());
            assertTrue(((JsonValueBoolean) report.get("reexported").optUnwrap()).value(), moved.toString());
            assertEquals(3, moved.edits().size(), moved.toString());
        }
        assertEquals(4, Helpers.readModule(lib).size());
        assertEquals(3, Helpers.readModule(dest).size(), "the import copy and the binding precede the return");
        var destText = Files.readString(dest);
        assertTrue(destText.contains("\"../util.at\""), destText);
        var libText = Files.readString(lib);
        assertTrue(libText.contains("\"sub/dest.at\""), libText);
        var after = Helpers.compileOk(main, tmp.resolve("cache2")).logs();
        assertEquals("u!", after.get(0).message());
        assertEquals("u!?", after.get(1).message());
        try (var cache = new CacheReal(tmp.resolve("cache2"))) {
            var circular = switch (move(cache, lib, local, "sub/dest.at")) {
                case Result.Ok<ToolResult, String> outcome -> throw new AssertionError("expected a refusal");
                case Result.Err<ToolResult, String> outcome -> outcome.error();
            };
            assertTrue(circular.contains("is not an import") || circular.contains("circular"), circular);
        }
    }

    @Test
    public void test00100MoveIntoAModuleWithoutAReturn(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var src = tmp.resolve("src");
        Files.createDirectories(src);
        var lib = src.resolve("lib.at");
        var dest = src.resolve("dest.at");
        var main = src.resolve("main.at");
        var greeting = e.let("greeting", e.s("hi"));
        Helpers.writeModule(lib, TList.of(greeting, e.ret(e.rec(e.p("greeting", e.v("greeting"))))));
        Helpers.writeModule(dest, TList.of(e.call(e.mb.log(), e.s("side"))));
        Helpers.writeModule(main, TList.of(e.call(e.mb.log(), e.fld(e.importLocal("lib", "lib.at"), "greeting"))));
        var cacheDir = tmp.resolve("cache");
        assertEquals("hi", Helpers.compileOk(main, cacheDir).logs().get(0).message());
        try (var cache = new CacheReal(cacheDir)) {
            switch (move(cache, lib, greeting, dest.toString())) {
                case Result.Ok<ToolResult, String> outcome ->
                    assertEquals(3, outcome.value().edits().size());
                case Result.Err<ToolResult, String> outcome -> throw new AssertionError(outcome.error());
            }
        }
        assertEquals(3, Helpers.readModule(dest).size(), "the binding and a new return were appended");
        assertEquals(
                "hi",
                Helpers.compileOk(main, tmp.resolve("cache2")).logs().get(0).message());
    }
}
