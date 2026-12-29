package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.langhelp.CacheViewLocal;
import compilerxyz.main.langhelp.cache.CacheClient;
import compilerxyz.main.langhelp.cache.CacheReal;
import compilerxyz.main.langhelp.tools.Tool;
import compilerxyz.main.langhelp.tools.ToolExtractVariable;
import compilerxyz.main.langhelp.tools.ToolInlineVariable;
import compilerxyz.main.langhelp.tools.ToolModule;
import compilerxyz.main.langhelp.tools.ToolResult;
import compilerxyz.main.safejson.JsonValue;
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

public final class T0285InlineExtractVariableTest {
    private static Result<ToolResult, String> run(
            Tool tool, CacheReal cache, Path main, SourceExpr at, Opt<String> name) throws IOException {
        var args = "{\"source\": {\"local\": {\"path\": " + JsonValues.serialize(new JsonValueString(main.toString()))
                + "}}, \"import_state\": 0, \"expr\": " + at.id().value()
                + (name.optIsSome() ? ", \"name\": " + JsonValues.serialize(new JsonValueString(name.optUnwrap())) : "")
                + "}";
        var result = tool.toolRun(
                new CacheViewLocal(cache, CacheClient.local(), Helpers.emptyImportCredentials()),
                (JsonValueObject) JsonValues.parse(args));
        switch (result) {
            case Result.Ok<ToolResult, String> outcome ->
                Helpers.applyToolEdits(outcome.value().edits());
            case Result.Err<ToolResult, String> outcome -> {}
        }
        return result;
    }

    private static ToolResult ok(Result<ToolResult, String> result) {
        return switch (result) {
            case Result.Ok<ToolResult, String> outcome -> outcome.value();
            case Result.Err<ToolResult, String> outcome -> throw new AssertionError(outcome.error());
        };
    }

    private static String err(Result<ToolResult, String> result) {
        return switch (result) {
            case Result.Ok<ToolResult, String> outcome -> throw new AssertionError("expected a refusal: " + outcome);
            case Result.Err<ToolResult, String> outcome -> outcome.error();
        };
    }

    private static void ids(JsonValue value, TList<Long> out) {
        switch (value) {
            case JsonValueObject json -> {
                for (var key : json.keys()) {
                    var inner = json.get(key).optUnwrap();
                    switch (inner) {
                        case JsonValueNumberInt number when key.equals("id") -> out.add(number.value());
                        default -> ids(inner, out);
                    }
                }
            }
            case JsonValueArray json -> {
                for (var element : json.elements()) ids(element, out);
            }
            default -> {}
        }
    }

    private static TList<Long> idsIn(Path file) throws IOException {
        var out = new TList<Long>();
        ids(JsonValues.parse(Files.readString(file)), out);
        return out;
    }

    private static void assertIdsUnique(Path file) throws IOException {
        var ids = idsIn(file);
        var seen = new TList<Long>();
        for (var id : ids) {
            assertTrue(id >= 0, "negative id " + id + " left in " + file);
            assertTrue(!seen.contains(id), "duplicate id " + id + " in " + file);
            seen.add(id);
        }
    }

    private static int countBinds(Path file, String name) throws IOException {
        var count = 0;
        for (var expr : Helpers.readModule(file)) {
            switch (ToolModule.unannotated(expr).variant()) {
                case SourceExpr.Bind variant -> {
                    if (ToolModule.literalKey(variant.name()).equals(Opt.some(new ConstKey.Str(name)))) count++;
                }
                default -> {}
            }
        }
        return count;
    }

    @Test
    public void test00000InlineThenExtractAtModuleRoot(@TempDir Path tmp) throws IOException {
        inlineThenExtractAtModuleRoot(tmp, Helpers.ModulePrepare.PLAIN);
    }

    @Test
    public void test00001InlineThenExtractAtModuleRootAnnotated(@TempDir Path tmp) throws IOException {
        inlineThenExtractAtModuleRoot(tmp, Helpers.ModulePrepare.ANNOTATED);
    }

    private static void inlineThenExtractAtModuleRoot(Path tmp, Helpers.ModulePrepare prepare) throws IOException {
        var e = new TestMbShorthand();
        var src = tmp.resolve("src");
        Files.createDirectories(src);
        var main = src.resolve("main.at");
        var joinCall = e.cat(e.v("a"), e.s(","));
        var bUse = e.v("b");
        var bBind = e.let("b", joinCall);
        Helpers.writeModulePrepared(
                prepare,
                e.mb,
                main,
                TList.of(
                        e.let("a", e.s("xy")),
                        bBind,
                        e.let("n", e.s("!")),
                        e.call(e.mb.log(), e.cat(bUse, e.v("n"))),
                        e.call(e.mb.log(), e.cat(e.v("b"), e.s("?")))));
        var cacheDir = tmp.resolve("cache");
        var logs = Helpers.compileOk(main, cacheDir).logs();
        assertEquals("xy,!", logs.get(0).message());
        assertEquals("xy,?", logs.get(1).message());
        try (var cache = new CacheReal(cacheDir)) {
            var inlined = ok(run(new ToolInlineVariable(), cache, main, bUse, Opt.none()));
            assertEquals(3, inlined.edits().size(), inlined.toString());
            assertEquals(
                    2,
                    ((JsonValueArray) ((JsonValueObject) inlined.report())
                                    .get("uses")
                                    .optUnwrap())
                            .len(),
                    inlined.toString());
            assertIdsUnique(main);
            assertEquals(0, countBinds(main, "b"));
            assertTrue(idsIn(main).contains(joinCall.id().value()), "the first inlined copy keeps its ids");
            assertEquals(4, Helpers.readModule(main).size());

            var extracted = ok(run(new ToolExtractVariable(), cache, main, joinCall, Opt.some("joined")));
            assertEquals(2, extracted.edits().size(), extracted.toString());
            assertIdsUnique(main);
            assertEquals(1, countBinds(main, "joined"));
            assertEquals(5, Helpers.readModule(main).size());
            assertTrue(idsIn(main).contains(joinCall.id().value()), "the extracted expression keeps its ids");

            var taken = err(run(new ToolExtractVariable(), cache, main, joinCall, Opt.some("n")));
            assertTrue(taken.contains("already bound"), taken);
        }
        var after = Helpers.compileOk(main, tmp.resolve("cache2")).logs();
        assertEquals("xy,!", after.get(0).message());
        assertEquals("xy,?", after.get(1).message());
    }

    @Test
    public void test00100RefusalsShadowingSetConditionalAndName(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var src = tmp.resolve("src");
        Files.createDirectories(src);
        var main = src.resolve("main.at");
        var sUse = e.v("s");
        var condLiteral = e.s("z");
        var keyLiteral = e.mb.str("join");
        var mUse = e.v("m");
        Helpers.writeModule(
                main,
                TList.of(
                        e.let("a", e.s("x")),
                        e.let("s", e.cat(e.v("a"))),
                        e.let("a", e.s("y")),
                        e.call(e.mb.log(), e.cat(sUse, e.v("a"))),
                        e.let("m", e.listNew(e.mb.typesString(), e.s("m"))),
                        e.mb.set(mUse, e.listNew(e.mb.typesString(), e.s("n"))),
                        e.call(e.mb.log(), e.join(e.v("m"), "")),
                        e.ifOnly(
                                e.b(true),
                                e.call(
                                        e.mb.log(),
                                        e.mb.call(
                                                e.mb.field(e.listNew(e.mb.typesString(), condLiteral), keyLiteral),
                                                e.s(""))))));
        var cacheDir = tmp.resolve("cache");
        var logs = Helpers.compileOk(main, cacheDir).logs();
        assertEquals("xy", logs.get(0).message());
        assertEquals("n", logs.get(1).message());
        assertEquals("z", logs.get(2).message());
        try (var cache = new CacheReal(cacheDir)) {
            var shadowed = err(run(new ToolInlineVariable(), cache, main, sUse, Opt.none()));
            assertTrue(shadowed.contains("resolves differently"), shadowed);

            var assigned = err(run(new ToolInlineVariable(), cache, main, mUse, Opt.none()));
            assertTrue(assigned.contains("assigned to"), assigned);

            var conditional = err(run(new ToolExtractVariable(), cache, main, condLiteral, Opt.some("z")));
            assertTrue(conditional.contains("conditionally"), conditional);

            var key = err(run(new ToolExtractVariable(), cache, main, keyLiteral, Opt.some("k")));
            assertTrue(key.contains("name or key"), key);
        }
        assertEquals(
                "xy",
                Helpers.compileOk(main, tmp.resolve("cache2")).logs().get(0).message());
    }

    @Test
    public void test00200ExtractInsideAStagedBody(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var src = tmp.resolve("src");
        Files.createDirectories(src);
        var lib = src.resolve("lib.at");
        var main = src.resolve("main.at");
        var innerOut = e.fld(e.v("inner"), "out");
        var stagedBodyStatement = e.ret(e.join(innerOut, ","));
        var stagedSeq = e.seq(stagedBodyStatement);
        Helpers.writeModule(
                lib,
                TList.of(
                        e.let("d", e.define()),
                        e.let("obj", e.defObject(e.v("d"), "holder")),
                        e.objectImpl(e.v("obj"), e.rec(e.p("out", e.strListType()))),
                        e.callM(
                                e.call(e.fld(e.v("obj"), "func"), e.s("used")),
                                "impl",
                                e.rec(
                                        e.p("arg", e.mb.tupleOf()),
                                        e.p("ret", e.retSome(e.mb.typesString())),
                                        e.p("impl_body", e.stage(stagedSeq)),
                                        e.p("exception_type", e.mb.optNoneType()))),
                        e.let("mk", e.defFunc(e.v("d"), "mk")),
                        e.funcImpl(
                                e.v("mk"),
                                e.mb.tupleOf(),
                                e.retSome(e.fld(e.v("obj"), "type")),
                                e.mb.optNoneType(),
                                e.stage(e.call(
                                        e.lower(e.fld(e.v("obj"), "new")),
                                        e.rec(e.p("out", e.listNew(e.mb.typesString(), e.s("start"), e.s("end"))))))),
                        e.finish(e.v("d")),
                        e.ret(e.fld(e.v("mk"), "func"))));
        Helpers.writeModule(
                main,
                TList.of(
                        e.let("h", e.call(e.importLocal("l", "lib.at"), e.tup())),
                        e.call(e.mb.log(), e.callM0(e.v("h"), "used"))));
        var cacheDir = tmp.resolve("cache");
        assertEquals(
                "start,end", Helpers.compileOk(main, cacheDir).logs().get(0).message());
        try (var cache = new CacheReal(cacheDir)) {
            var extracted = ok(run(new ToolExtractVariable(), cache, lib, innerOut, Opt.some("out")));
            var statement = (JsonValueObject)
                    ((JsonValueObject) extracted.report()).get("statement").optUnwrap();
            assertEquals(
                    stagedBodyStatement.id().value(),
                    ((JsonValueNumberInt) statement.get("expr").optUnwrap()).value(),
                    extracted.toString());
            assertIdsUnique(lib);
            var outOfStage = err(run(new ToolExtractVariable(), cache, lib, stagedSeq, Opt.some("body")));
            assertTrue(outOfStage.contains("stage"), outOfStage);
        }
        assertEquals(
                "start,end",
                Helpers.compileOk(main, tmp.resolve("cache2")).logs().get(0).message());
    }
}
