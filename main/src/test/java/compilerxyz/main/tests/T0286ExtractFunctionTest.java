package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import compilerxyz.main.langhelp.CacheViewLocal;
import compilerxyz.main.langhelp.cache.CacheClient;
import compilerxyz.main.langhelp.cache.CacheReal;
import compilerxyz.main.langhelp.tools.ToolExtractFunction;
import compilerxyz.main.langhelp.tools.ToolModule;
import compilerxyz.main.langhelp.tools.ToolResult;
import compilerxyz.main.safejson.JsonValueArray;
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

public final class T0286ExtractFunctionTest {
    private static Result<ToolResult, String> extract(
            CacheReal cache, Path file, SourceExpr at, long count, String name) throws IOException {
        var args = "{\"source\": {\"local\": {\"path\": " + JsonValues.serialize(new JsonValueString(file.toString()))
                + "}}, \"import_state\": 0, \"expr\": " + at.id().value() + ", \"count\": " + count + ", \"name\": "
                + JsonValues.serialize(new JsonValueString(name)) + "}";
        var result = new ToolExtractFunction()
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

    private static TList<SourceExpr> library(TestMbShorthand e, TList<SourceExpr> body) {
        return TList.of(
                e.let("d", e.define()),
                e.let("f", e.defFunc(e.v("d"), "f")),
                e.funcImpl(
                        e.v("f"),
                        e.mb.typesString(),
                        e.retSome(e.mb.typesString()),
                        e.mb.optNoneType(),
                        e.stage(e.mb.seq(body))),
                e.finish(e.v("d")),
                e.ret(e.fld(e.v("f"), "func")));
    }

    private static void writeMain(TestMbShorthand e, Path main) throws IOException {
        Helpers.writeModule(
                main,
                TList.of(
                        e.let("f", e.importLocal("lib", "lib.at")), e.call(e.mb.log(), e.call(e.v("f"), e.dstr("x")))));
    }

    @Test
    public void test00000CapturesParameterAndLocalReturnsOneValue(@TempDir Path tmp) throws IOException {
        capturesParameterAndLocalReturnsOneValue(tmp, Helpers.ModulePrepare.PLAIN);
    }

    @Test
    public void test00001CapturesParameterAndLocalReturnsOneValueAnnotated(@TempDir Path tmp) throws IOException {
        capturesParameterAndLocalReturnsOneValue(tmp, Helpers.ModulePrepare.ANNOTATED);
    }

    private static void capturesParameterAndLocalReturnsOneValue(Path tmp, Helpers.ModulePrepare prepare)
            throws IOException {
        var e = new TestMbShorthand();
        var src = tmp.resolve("src");
        Files.createDirectories(src);
        var lib = src.resolve("lib.at");
        var main = src.resolve("main.at");
        var midBind = e.let("mid", e.cat(e.v("prefix"), e.dstr("-")));
        var tailBind = e.let("tail", e.cat(e.v("mid"), e.v("arg")));
        Helpers.writeModulePrepared(
                prepare,
                e.mb,
                lib,
                library(
                        e,
                        TList.of(
                                e.let("prefix", e.cat(e.dstr("<"), e.v("arg"))),
                                midBind,
                                tailBind,
                                e.ret(e.cat(e.v("tail"), e.dstr(">"))))));
        writeMain(e, main);
        var cacheDir = tmp.resolve("cache");
        assertEquals("<x-x>", Helpers.compileOk(main, cacheDir).logs().get(0).message());
        try (var cache = new CacheReal(cacheDir)) {
            var result = switch (extract(cache, lib, midBind, 2, "helper")) {
                case Result.Ok<ToolResult, String> outcome -> outcome.value();
                case Result.Err<ToolResult, String> outcome -> throw new AssertionError(outcome.error());
            };
            var report = (JsonValueObject) result.report();
            var parameters = new TList<String>();
            for (var p : ((JsonValueArray) report.get("parameters").optUnwrap()).elements()) {
                parameters.add(((JsonValueString) p).value());
            }
            assertEquals(TList.of("prefix", "arg").toString(), parameters.toString());
            assertEquals("tail", ((JsonValueString) report.get("output").optUnwrap()).value());
            assertEquals(2, result.edits().size());
        }
        var roots = Helpers.readModule(lib);
        assertEquals(7, roots.size(), "two declarations were inserted before the enclosing impl");
        var ids = new TList<Long>();
        for (var root : roots) ToolModule.ids(root, ids);
        assertTrue(ids.contains(tailBind.id().value()), "the moved statements keep their ids");
        var seen = new TList<Long>();
        for (var id : ids) {
            assertTrue(id >= 0 && !seen.contains(id), "ids are fresh and unique: " + id);
            seen.add(id);
        }
        assertEquals(
                "<x-x>",
                Helpers.compileOk(main, tmp.resolve("cache2")).logs().get(0).message());
    }

    @Test
    public void test00100NoCapturesNoOutputAndReturnRefused(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var src = tmp.resolve("src");
        Files.createDirectories(src);
        var lib = src.resolve("lib.at");
        var main = src.resolve("main.at");
        var logStatement = e.call(e.mb.log(), e.dstr("inside"));
        var retStatement = e.ret(e.cat(e.v("arg"), e.dstr("!")));
        Helpers.writeModule(lib, library(e, TList.of(logStatement, retStatement)));
        writeMain(e, main);
        var cacheDir = tmp.resolve("cache");
        var logs = Helpers.compileOk(main, cacheDir).logs();
        assertEquals("inside", logs.get(0).message());
        assertEquals("x!", logs.get(1).message());
        try (var cache = new CacheReal(cacheDir)) {
            var refused = switch (extract(cache, lib, logStatement, 2, "both")) {
                case Result.Ok<ToolResult, String> outcome -> throw new AssertionError("expected a refusal");
                case Result.Err<ToolResult, String> outcome -> outcome.error();
            };
            assertTrue(refused.contains("returns from the enclosing function"), refused);
            switch (extract(cache, lib, logStatement, 1, "side")) {
                case Result.Ok<ToolResult, String> outcome -> {
                    var report = (JsonValueObject) outcome.value().report();
                    assertEquals(0, ((JsonValueArray) report.get("parameters").optUnwrap()).len());
                }
                case Result.Err<ToolResult, String> outcome -> throw new AssertionError(outcome.error());
            }
        }
        var after = Helpers.compileOk(main, tmp.resolve("cache2")).logs();
        assertEquals("inside", after.get(0).message());
        assertEquals("x!", after.get(1).message());
    }
}
