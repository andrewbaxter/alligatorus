package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.langhelp.CacheViewLocal;
import compilerxyz.main.langhelp.cache.CacheClient;
import compilerxyz.main.langhelp.cache.CacheReal;
import compilerxyz.main.langhelp.tools.Tool;
import compilerxyz.main.langhelp.tools.ToolInlineInterface;
import compilerxyz.main.langhelp.tools.ToolIntroduceInterface;
import compilerxyz.main.langhelp.tools.ToolModule;
import compilerxyz.main.langhelp.tools.ToolResult;
import compilerxyz.main.safejson.JsonValueArray;
import compilerxyz.main.safejson.JsonValueNumberInt;
import compilerxyz.main.safejson.JsonValueObject;
import compilerxyz.main.safejson.JsonValueString;
import compilerxyz.main.safejson.JsonValues;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public final class T0289InterfaceToolsTest {
    private static ToolResult run(Tool tool, CacheReal cache, Path file, long expr, Opt<String> name)
            throws IOException {
        var args = "{\"source\": {\"local\": {\"path\": " + JsonValues.serialize(new JsonValueString(file.toString()))
                + "}}, \"import_state\": 0, \"expr\": " + expr
                + (name.optIsSome() ? ", \"name\": " + JsonValues.serialize(new JsonValueString(name.optUnwrap())) : "")
                + "}";
        var result = tool.toolRun(
                new CacheViewLocal(cache, CacheClient.local(), Helpers.emptyImportCredentials()),
                (JsonValueObject) JsonValues.parse(args));
        return switch (result) {
            case Result.Ok<ToolResult, String> outcome -> {
                Helpers.applyToolEdits(outcome.value().edits());
                yield outcome.value();
            }
            case Result.Err<ToolResult, String> outcome -> throw new AssertionError(outcome.error());
        };
    }

    private static SourceExpr shoutMethod(TestMbShorthand e, SourceExpr object) {
        return e.methodImpl(
                object,
                "shout",
                e.mb.tupleOf(),
                e.retSome(e.mb.typesString()),
                e.mb.optNoneType(),
                e.stage(e.seq(e.ret(e.cat(e.v("inner"), e.dstr("!"))))));
    }

    @Test
    public void test00000IntroduceThenInlineRoundTrip(@TempDir Path tmp) throws IOException {
        introduceThenInlineRoundTrip(tmp, Helpers.ModulePrepare.PLAIN);
    }

    @Test
    public void test00001IntroduceThenInlineRoundTripAnnotated(@TempDir Path tmp) throws IOException {
        introduceThenInlineRoundTrip(tmp, Helpers.ModulePrepare.ANNOTATED);
    }

    private static void introduceThenInlineRoundTrip(Path tmp, Helpers.ModulePrepare prepare) throws IOException {
        var e = new TestMbShorthand();
        var src = tmp.resolve("src");
        Files.createDirectories(src);
        var lib = src.resolve("lib.at");
        var main = src.resolve("main.at");
        var holder = e.let("holder", e.defObject(e.v("d"), "holder"));
        Helpers.writeModulePrepared(
                prepare,
                e.mb,
                lib,
                TList.of(
                        e.let("d", e.define()),
                        holder,
                        e.objectImpl(e.v("holder"), e.mb.typesString()),
                        shoutMethod(e, e.v("holder")),
                        e.let("mk", e.defFunc(e.v("d"), "mk")),
                        e.funcImpl(
                                e.v("mk"),
                                e.mb.typesString(),
                                e.retSome(e.fld(e.v("holder"), "type")),
                                e.mb.optNoneType(),
                                e.stage(e.call(e.lower(e.fld(e.v("holder"), "new")), e.v("arg")))),
                        e.finish(e.v("d")),
                        e.ret(e.fld(e.v("mk"), "func"))));
        Helpers.writeModulePrepared(
                prepare,
                e.mb,
                main,
                TList.of(
                        e.let("make", e.importLocal("lib", "lib.at")),
                        e.let("o", e.call(e.v("make"), e.dstr("x"))),
                        e.call(e.mb.log(), e.call(e.fld(e.v("o"), "shout"), e.tup()))));
        var cacheDir = tmp.resolve("cache");
        assertEquals("x!", Helpers.compileOk(main, cacheDir).logs().get(0).message());
        try (var cache = new CacheReal(cacheDir)) {
            var introduced =
                    run(new ToolIntroduceInterface(), cache, lib, holder.id().value(), Opt.some("shouter"));
            var report = (JsonValueObject) introduced.report();
            assertEquals(1, ((JsonValueArray) report.get("methods").optUnwrap()).len());
            assertEquals(2, introduced.edits().size());
        }
        assertEquals(12, Helpers.readModule(lib).size(), "interface, impl, method and impl_interface were added");
        var cache2 = tmp.resolve("cache2");
        assertEquals("x!", Helpers.compileOk(main, cache2).logs().get(0).message());
        try (var cache = new CacheReal(cache2)) {
            var shouter = -1L;
            for (var root : Helpers.readModule(lib)) {
                switch (root.variant()) {
                    case SourceExpr.Bind variant -> {
                        if (ToolModule.literalKey(variant.name()).equals(Opt.some(new ConstKey.Str("shouter")))) {
                            shouter = root.id().value();
                        }
                    }
                    default -> {}
                }
            }
            assertTrue(shouter >= 0, "the interface binding was inserted");
            var inlined = run(new ToolInlineInterface(), cache, lib, shouter, Opt.none());
            var report = (JsonValueObject) inlined.report();
            assertEquals("holder", ((JsonValueString) report.get("object").optUnwrap()).value());
            assertEquals(0, ((JsonValueNumberInt) report.get("uses").optUnwrap()).value());
            assertEquals(4, inlined.edits().size(), inlined.toString());
        }
        assertEquals(8, Helpers.readModule(lib).size());
        assertEquals(
                "x!",
                Helpers.compileOk(main, tmp.resolve("cache3")).logs().get(0).message());
    }

    @Test
    public void test00100InlineRewritesTypeUsesAndMethodReferences(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var src = tmp.resolve("src");
        Files.createDirectories(src);
        var lib = src.resolve("lib.at");
        var main = src.resolve("main.at");
        var iface = e.let("iface", e.callM0(e.v("d"), "interface"));
        var viaInterface = e.call(e.fld(e.lower(e.fld(e.v("iface"), "type")), "shout"), e.tup(e.v("o")));
        Helpers.writeModule(
                lib,
                TList.of(
                        e.let("d", e.define()),
                        iface,
                        e.interfaceImpl(e.v("iface")),
                        e.callM(
                                e.v("iface"),
                                "func",
                                e.rec(
                                        e.p("name", e.s("shout")),
                                        e.p("arg", e.mb.tupleOf()),
                                        e.p("ret", e.retSome(e.mb.typesString())),
                                        e.p("exception_type", e.mb.optNoneType()))),
                        e.let("holder", e.defObject(e.v("d"), "holder")),
                        e.objectImpl(e.v("holder"), e.mb.typesString()),
                        shoutMethod(e, e.v("holder")),
                        e.implInterface(
                                e.v("holder"),
                                e.fld(e.v("iface"), "type"),
                                e.p("shout", e.seq(e.ret(e.cat(e.v("inner"), e.dstr("!")))))),
                        e.let("mk", e.defFunc(e.v("d"), "mk")),
                        e.funcImpl(
                                e.v("mk"),
                                e.mb.typesString(),
                                e.retSome(e.fld(e.v("iface"), "type")),
                                e.mb.optNoneType(),
                                e.stage(e.call(e.lower(e.fld(e.v("holder"), "new")), e.v("arg")))),
                        e.let("shouter", e.defFunc(e.v("d"), "shouter")),
                        e.funcImpl(
                                e.v("shouter"),
                                e.mb.typesString(),
                                e.retSome(e.mb.typesString()),
                                e.mb.optNoneType(),
                                e.stage(e.seq(
                                        e.let("o", e.call(e.lower(e.fld(e.v("mk"), "func")), e.v("arg"))),
                                        e.ret(viaInterface)))),
                        e.finish(e.v("d")),
                        e.ret(e.fld(e.v("shouter"), "func"))));
        Helpers.writeModule(
                main,
                TList.of(
                        e.let("f", e.importLocal("lib", "lib.at")), e.call(e.mb.log(), e.call(e.v("f"), e.dstr("x")))));
        var cacheDir = tmp.resolve("cache");
        assertEquals("x!", Helpers.compileOk(main, cacheDir).logs().get(0).message());
        try (var cache = new CacheReal(cacheDir)) {
            var inlined = run(new ToolInlineInterface(), cache, lib, iface.id().value(), Opt.none());
            var report = (JsonValueObject) inlined.report();
            assertEquals(1, ((JsonValueNumberInt) report.get("uses").optUnwrap()).value(), inlined.toString());
            assertEquals(0, ((JsonValueArray) report.get("uncovered").optUnwrap()).len(), inlined.toString());
            assertEquals(6, inlined.edits().size(), inlined.toString());
        }
        var text = Files.readString(lib);
        assertTrue(!text.contains("\"iface\""), text);
        var roots = Helpers.readModule(lib);
        assertEquals(10, roots.size());
        var ids = new TList<Long>();
        for (var root : roots) ToolModule.ids(root, ids);
        assertTrue(ids.contains(viaInterface.id().value()), "the rewritten call keeps its id");
        assertEquals(
                "x!",
                Helpers.compileOk(main, tmp.resolve("cache2")).logs().get(0).message());
    }
}
