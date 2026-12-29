package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import compilerxyz.main.gen.codec.SourceExprCodec;
import compilerxyz.main.langhelp.CacheViewLocal;
import compilerxyz.main.langhelp.cache.CacheClient;
import compilerxyz.main.langhelp.cache.CacheReal;
import compilerxyz.main.langhelp.tools.ToolChangeSignature;
import compilerxyz.main.langhelp.tools.ToolResult;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.main.safejson.JsonValueArray;
import compilerxyz.main.safejson.JsonValueNumberInt;
import compilerxyz.main.safejson.JsonValueObject;
import compilerxyz.main.safejson.JsonValueString;
import compilerxyz.main.safejson.JsonValues;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public final class T0288ChangeSignatureTest {
    private static JsonValue withoutIds(JsonValue value) {
        return switch (value) {
            case JsonValueObject json -> {
                var out = new TOrderedMap<String, JsonValue>();
                for (var key : json.keys()) {
                    if (key.equals("id")) continue;
                    out.put(key, withoutIds(json.get(key).optUnwrap()));
                }
                yield new JsonValueObject(out);
            }
            case JsonValueArray json -> {
                var out = new TList<JsonValue>(json.len());
                for (var element : json.elements()) out.add(withoutIds(element));
                yield new JsonValueArray(out);
            }
            default -> value;
        };
    }

    private static String expression(SourceExpr expr) {
        return JsonValues.serialize(withoutIds(SourceExprCodec.toValue(expr)));
    }

    private static Result<ToolResult, String> change(CacheReal cache, Path file, SourceExpr at, String parameters)
            throws IOException {
        var args = "{\"source\": {\"local\": {\"path\": " + JsonValues.serialize(new JsonValueString(file.toString()))
                + "}}, \"import_state\": 0, \"expr\": " + at.id().value() + ", \"parameters\": " + parameters + "}";
        var result = new ToolChangeSignature()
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
    public void test00000RenameReorderAddAcrossModules(@TempDir Path tmp) throws IOException {
        renameReorderAddAcrossModules(tmp, Helpers.ModulePrepare.PLAIN);
    }

    @Test
    public void test00001RenameReorderAddAcrossModulesAnnotated(@TempDir Path tmp) throws IOException {
        renameReorderAddAcrossModules(tmp, Helpers.ModulePrepare.ANNOTATED);
    }

    private static void renameReorderAddAcrossModules(Path tmp, Helpers.ModulePrepare prepare) throws IOException {
        var e = new TestMbShorthand();
        var src = tmp.resolve("src");
        Files.createDirectories(src);
        var lib = src.resolve("lib.at");
        var main = src.resolve("main.at");
        var fBind = e.let("f", e.defFunc(e.v("d"), "f"));
        Helpers.writeModulePrepared(
                prepare,
                e.mb,
                lib,
                TList.of(
                        e.let("d", e.define()),
                        fBind,
                        e.funcImpl(
                                e.v("f"),
                                e.rec(e.p("a", e.mb.typesString()), e.p("b", e.mb.typesString())),
                                e.retSome(e.mb.typesString()),
                                e.mb.optNoneType(),
                                e.stage(e.seq(
                                        e.ret(e.cat(e.fld(e.v("arg"), "a"), e.dstr("-"), e.fld(e.v("arg"), "b")))))),
                        e.finish(e.v("d")),
                        e.ret(e.fld(e.v("f"), "func"))));
        var callArg = e.rec(e.p("a", e.dstr("x")), e.p("b", e.dstr("y")));
        Helpers.writeModulePrepared(
                prepare,
                e.mb,
                main,
                TList.of(e.let("f", e.importLocal("lib", "lib.at")), e.call(e.mb.log(), e.call(e.v("f"), callArg))));
        var cacheDir = tmp.resolve("cache");
        assertEquals("x-y", Helpers.compileOk(main, cacheDir).logs().get(0).message());
        try (var cache = new CacheReal(cacheDir)) {
            var refused = switch (change(cache, lib, fBind, "[{\"name\": \"a\", \"from\": \"a\"}]")) {
                case Result.Ok<ToolResult, String> outcome -> throw new AssertionError("expected a refusal");
                case Result.Err<ToolResult, String> outcome -> outcome.error();
            };
            assertTrue(refused.contains("removed but still read"), refused);
            var parameters = "[{\"name\": \"second\", \"from\": \"b\"}, {\"name\": \"first\", \"from\": \"a\"},"
                    + " {\"name\": \"third\", \"type\": " + expression(e.mb.typesString()) + ", \"argument\": "
                    + expression(e.dstr("z")) + "}]";
            var result = switch (change(cache, lib, fBind, parameters)) {
                case Result.Ok<ToolResult, String> outcome -> outcome.value();
                case Result.Err<ToolResult, String> outcome -> throw new AssertionError(outcome.error());
            };
            var report = (JsonValueObject) result.report();
            assertEquals(1, ((JsonValueNumberInt) report.get("call_sites").optUnwrap()).value());
            assertEquals(0, ((JsonValueArray) report.get("uncovered").optUnwrap()).len());
            assertEquals(4, result.edits().size(), result.toString());
        }
        var mainText = Files.readString(main);
        assertTrue(mainText.contains("\"third\""), mainText);
        assertTrue(mainText.indexOf("\"second\"") < mainText.indexOf("\"first\""), mainText);
        var libText = Files.readString(lib);
        assertTrue(!libText.contains("\"a\"") && libText.contains("\"first\""), libText);
        assertEquals(
                "x-y",
                Helpers.compileOk(main, tmp.resolve("cache2")).logs().get(0).message());
    }
}
