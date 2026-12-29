package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import compilerxyz.main.langhelp.CacheViewLocal;
import compilerxyz.main.langhelp.cache.CacheClient;
import compilerxyz.main.langhelp.cache.CacheReal;
import compilerxyz.main.langhelp.tools.ToolInlineFunction;
import compilerxyz.main.langhelp.tools.ToolModule;
import compilerxyz.main.langhelp.tools.ToolResult;
import compilerxyz.main.safejson.JsonValueNumberInt;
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

public final class T0287InlineFunctionTest {
    private static Result<ToolResult, String> inline(CacheReal cache, Path file, SourceExpr at) throws IOException {
        var args = "{\"source\": {\"local\": {\"path\": " + JsonValues.serialize(new JsonValueString(file.toString()))
                + "}}, \"import_state\": 0, \"expr\": " + at.id().value() + "}";
        var result = new ToolInlineFunction()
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

    private static TList<SourceExpr> library(TestMbShorthand e, TList<SourceExpr> fBody) {
        return TList.of(
                e.let("d", e.define()),
                e.let("g", e.defFunc(e.v("d"), "g")),
                e.funcImpl(
                        e.v("g"),
                        e.mb.typesString(),
                        e.retSome(e.mb.typesString()),
                        e.mb.optNoneType(),
                        e.stage(e.seq(
                                e.let("doubled", e.cat(e.v("arg"), e.v("arg"))),
                                e.ret(e.cat(e.v("doubled"), e.dstr("!")))))),
                e.let("f", e.defFunc(e.v("d"), "f")),
                e.funcImpl(
                        e.v("f"),
                        e.mb.typesString(),
                        e.retSome(e.mb.typesString()),
                        e.mb.optNoneType(),
                        e.stage(e.mb.seq(fBody))),
                e.finish(e.v("d")),
                e.ret(e.fld(e.v("f"), "func")));
    }

    private static Path writeMain(TestMbShorthand e, Path src) throws IOException {
        var main = src.resolve("main.at");
        Helpers.writeModule(
                main,
                TList.of(
                        e.let("f", e.importLocal("lib", "lib.at")), e.call(e.mb.log(), e.call(e.v("f"), e.dstr("x")))));
        return main;
    }

    @Test
    public void test00000InlineBoundCall(@TempDir Path tmp) throws IOException {
        inlineBoundCall(tmp, Helpers.ModulePrepare.PLAIN);
    }

    @Test
    public void test00001InlineBoundCallAnnotated(@TempDir Path tmp) throws IOException {
        inlineBoundCall(tmp, Helpers.ModulePrepare.ANNOTATED);
    }

    private static void inlineBoundCall(Path tmp, Helpers.ModulePrepare prepare) throws IOException {
        var e = new TestMbShorthand();
        var src = tmp.resolve("src");
        Files.createDirectories(src);
        var lib = src.resolve("lib.at");
        var call = e.call(e.lower(e.fld(e.v("g"), "func")), e.v("arg"));
        var rBind = e.let("r", call);
        Helpers.writeModulePrepared(
                prepare, e.mb, lib, library(e, TList.of(rBind, e.ret(e.cat(e.dstr("["), e.v("r"), e.dstr("]"))))));
        var main = writeMain(e, src);
        var cacheDir = tmp.resolve("cache");
        assertEquals("[xx!]", Helpers.compileOk(main, cacheDir).logs().get(0).message());
        try (var cache = new CacheReal(cacheDir)) {
            var result = switch (inline(cache, lib, call)) {
                case Result.Ok<ToolResult, String> outcome -> outcome.value();
                case Result.Err<ToolResult, String> outcome -> throw new AssertionError(outcome.error());
            };
            var report = (JsonValueObject) result.report();
            assertEquals("g", ((JsonValueString) report.get("function").optUnwrap()).value());
            assertEquals(3, ((JsonValueNumberInt) report.get("statements").optUnwrap()).value());
        }
        var ids = new TList<Long>();
        for (var root : Helpers.readModule(lib)) ToolModule.ids(root, ids);
        assertTrue(ids.contains(rBind.id().value()), "the binding the call was bound to keeps its id");
        var seen = new TList<Long>();
        for (var id : ids) {
            assertTrue(id >= 0 && !seen.contains(id), "ids are fresh and unique: " + id);
            seen.add(id);
        }
        assertEquals(
                "[xx!]",
                Helpers.compileOk(main, tmp.resolve("cache2")).logs().get(0).message());
    }

    @Test
    public void test00100RefusedWhenTheBodyBindsANameBoundAtTheCallSite(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var src = tmp.resolve("src");
        Files.createDirectories(src);
        var lib = src.resolve("lib.at");
        var call = e.call(e.lower(e.fld(e.v("g"), "func")), e.v("arg"));
        Helpers.writeModule(
                lib,
                library(
                        e,
                        TList.of(
                                e.let("doubled", e.dstr("z")),
                                e.let("r", call),
                                e.ret(e.cat(e.v("doubled"), e.v("r"))))));
        var main = writeMain(e, src);
        var cacheDir = tmp.resolve("cache");
        assertEquals("zxx!", Helpers.compileOk(main, cacheDir).logs().get(0).message());
        try (var cache = new CacheReal(cacheDir)) {
            var refused = switch (inline(cache, lib, call)) {
                case Result.Ok<ToolResult, String> outcome -> throw new AssertionError("expected a refusal");
                case Result.Err<ToolResult, String> outcome -> outcome.error();
            };
            assertTrue(refused.contains("already bound at the call site"), refused);
        }
    }
}
