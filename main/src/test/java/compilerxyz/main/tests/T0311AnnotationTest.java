package compilerxyz.main.tests;

import static compilerxyz.main.tests.T0130DropThrowTest.compileOk;
import static compilerxyz.main.tests.T0130DropThrowTest.messages;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import compilerxyz.main.eval.CompileConfigId;
import compilerxyz.main.eval.CompileId;
import compilerxyz.main.eval.ExprErr;
import compilerxyz.main.gen.codec.SourceExprCodec;
import compilerxyz.main.langhelp.CacheViewLocal;
import compilerxyz.main.langhelp.Compile;
import compilerxyz.main.langhelp.UniverseClean;
import compilerxyz.main.langhelp.cache.CacheClient;
import compilerxyz.main.langhelp.cache.CacheReal;
import compilerxyz.main.langhelp.tools.Tool;
import compilerxyz.main.langhelp.tools.ToolExtractVariable;
import compilerxyz.main.langhelp.tools.ToolInlineVariable;
import compilerxyz.main.langhelp.tools.ToolRename;
import compilerxyz.main.langhelp.tools.ToolResult;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.main.safejson.JsonValueObject;
import compilerxyz.main.safejson.JsonValueString;
import compilerxyz.main.safejson.JsonValues;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public final class T0311AnnotationTest {
    private static final String PAYLOAD_WITH_IDS = "{\"tool\": {\"id\": 900001, \"variant\": {\"seq\": []}}}";

    private static JsonValue json(String text) {
        try {
            return JsonValues.parse(text);
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    private static JsonValue comment(String text) {
        return json("{\"comment\": [{\"paragraph\": [{\"text\": " + JsonValues.serialize(new JsonValueString(text))
                + "}]}]}");
    }

    private static SourceExpr commented(TestMbShorthand e, String text, SourceExpr child) {
        return e.mb.annotationAttached(TList.of(comment(text)), child);
    }

    private static SourceExpr log(TestMbShorthand e, SourceExpr value) {
        return e.call(e.mb.log(), value);
    }

    private static TMap<String, SourceModule> modules(TList<SourceExpr> main) {
        var modules = new TMap<String, SourceModule>();
        modules.put("main", new SourceModule.V1(main));
        return modules;
    }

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
            case Result.Err<ToolResult, String> outcome -> throw new AssertionError(outcome.error());
        }
        return result;
    }

    private static int occurrences(String text, String fragment) {
        var count = 0;
        for (var at = text.indexOf(fragment); at >= 0; at = text.indexOf(fragment, at + 1)) count++;
        return count;
    }

    @Test
    public void test00000AnnotationsDoNotChangeEvaluation() {
        var e = new TestMbShorthand();
        var main = TList.of(
                e.mb.annotationStandalone(comment("module header")),
                commented(e, "the a binding", e.let("a", e.s("a"))),
                log(e, commented(e, "an argument", e.v("a"))),
                e.seq(
                        e.mb.annotationStandalone(comment("leading")),
                        commented(e, "a nested statement", log(e, e.s("b"))),
                        e.mb.annotationStandalone(comment("trailing"))),
                log(e, e.cat(commented(e, "a part", e.s("c")))),
                e.mb.annotationStandalone(json(PAYLOAD_WITH_IDS)));
        assertIterableEquals(TList.of("a", "b", "c"), messages(compileOk(modules(main))));
    }

    @Test
    public void test00100StandaloneAnnotationIsNotAValue() {
        var e = new TestMbShorthand();
        var main = TList.of(log(e, e.mb.annotationStandalone(comment("not a value"))));
        var res = Helpers.compile(Helpers.newGx(modules(main)), new SourceSpecAbsolute.Virtual("main"));
        var failed = switch (res) {
            case Result.Ok<Compile.CompileResult, TList<ExprErr>> result -> false;
            case Result.Err<Compile.CompileResult, TList<ExprErr>> result -> true;
        };
        assertTrue(failed, "a standalone annotation in a value position must fail the compile");
    }

    @Test
    public void test00200JsonShape() throws IOException {
        var e = new TestMbShorthand();
        var statement = SourceExprCodec.fromValue(json("{\"id\": 900100, \"variant\": {\"annotation_attached\": {"
                + "\"annotations\": [{\"comment\": [{\"heading\": {\"level\": 1, \"inlines\": [{\"text\": \"x\"}]}},"
                + " {\"paragraph\": [{\"link\": {\"target\": {\"code\": {\"module\": {\"none\": null},"
                + " \"element\": 900101}}, \"inlines\": [{\"strong\": [{\"text\": \"see\"}]}]}}]}]}, "
                + PAYLOAD_WITH_IDS + "],"
                + " \"child\": {\"id\": 900101, \"variant\": {\"bind\": {"
                + "\"name\": {\"id\": 900102, \"variant\": {\"literal\": {\"str\": \"x\"}}},"
                + " \"value\": {\"id\": 900103, \"variant\": {\"literal\": {\"str\": \"shaped\"}}}}}}}}}"));
        var standalone = SourceExprCodec.fromValue(
                json("{\"id\": 900104, \"variant\": {\"annotation_standalone\": " + PAYLOAD_WITH_IDS + "}}"));
        var main = TList.of(statement, standalone, log(e, e.v("x")));
        assertIterableEquals(TList.of("shaped"), messages(compileOk(modules(main))));
        assertTrue(JsonValues.equal(
                SourceExprCodec.toValue(statement),
                SourceExprCodec.toValue(SourceExprCodec.fromValue(SourceExprCodec.toValue(statement)))));
    }

    @Test
    public void test00300ToolsSeeThroughAnnotations(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var src = tmp.resolve("src");
        Files.createDirectories(src);
        var main = src.resolve("main.at");
        var aBind = commented(e, "the a binding", e.let("a", e.s("xy")));
        var bUse = e.v("b");
        var secondArg = commented(e, "second", e.v("b"));
        Helpers.writeModule(
                main,
                TList.of(
                        aBind,
                        commented(
                                e,
                                "the b binding",
                                e.let(
                                        "b",
                                        e.cat(
                                                e.mb.annotationAttached(TList.of(json(PAYLOAD_WITH_IDS)), e.v("a")),
                                                e.s(",")))),
                        log(e, e.cat(commented(e, "first", bUse), e.s("!"))),
                        log(e, e.cat(secondArg, e.s("?")))));
        var cacheDir = tmp.resolve("cache");
        var logs = Helpers.compileOk(main, cacheDir).logs();
        assertEquals("xy,!", logs.get(0).message());
        assertEquals("xy,?", logs.get(1).message());
        try (var cache = new CacheReal(cacheDir)) {
            run(new ToolInlineVariable(), cache, main, bUse, Opt.none());
            var text = Files.readString(main);
            assertEquals(2, occurrences(text, "900001"), "both inlined copies keep the payload's ids: " + text);
            assertEquals(0, occurrences(text, "the b binding"), "the inlined binding's statement is removed");
            assertEquals(1, occurrences(text, "\"first\""), "the use's annotation stays around the inlined value");
            assertEquals(3, Helpers.readModule(main).size());
        }
        var inlined = Helpers.compileOk(main, tmp.resolve("cache2")).logs();
        assertEquals("xy,!", inlined.get(0).message());
        assertEquals("xy,?", inlined.get(1).message());
        try (var cache = new CacheReal(tmp.resolve("cache2"))) {
            run(new ToolRename(), cache, main, aBind, Opt.some("z"));
        }
        var renamed = Helpers.compileOk(main, tmp.resolve("cache3")).logs();
        assertEquals("xy,!", renamed.get(0).message());
        assertEquals("xy,?", renamed.get(1).message());
        assertEquals(0, occurrences(Files.readString(main), "\"a\""), "every name site was renamed");
        try (var cache = new CacheReal(tmp.resolve("cache3"))) {
            run(new ToolExtractVariable(), cache, main, secondArg, Opt.some("second"));
        }
        var statements = Helpers.readModule(main);
        assertEquals(4, statements.size());
        var extracted = switch (statements.get(2).variant()) {
            case SourceExpr.Bind variant -> variant.value();
            default -> throw new AssertionError("the extracted binding precedes its statement");
        };
        switch (extracted.variant()) {
            case SourceExpr.AnnotationAttached variant -> {}
            default -> throw new AssertionError("the extracted value keeps its annotation");
        }
        var extractedLogs = Helpers.compileOk(main, tmp.resolve("cache4")).logs();
        assertEquals("xy,!", extractedLogs.get(0).message());
        assertEquals("xy,?", extractedLogs.get(1).message());
    }

    @Test
    public void test00400CleanReportsTheAnnotatedStatement(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var src = tmp.resolve("src");
        Files.createDirectories(src);
        var unread = commented(e, "never read", e.let("x", e.s("unread")));
        var main = src.resolve("main.at");
        Helpers.writeModule(
                main,
                TList.of(
                        unread,
                        e.mb.annotationStandalone(comment("between")),
                        e.let("y", e.s("read")),
                        log(e, e.v("y"))));
        var path = main.toAbsolutePath().normalize().toString();
        var cacheDir = tmp.resolve("cache");
        try (var cache = new CacheReal(cacheDir)) {
            var universe = cache.universeBegin("u");
            cache.universeRoot(
                    universe,
                    new CompileId(
                            new CompileConfigId(0),
                            cache.sourcesIdFor(CacheClient.local(), new SourceSpecAbsolute.Local(path))));
            T0261CacheConcurrentCompileTest.expectOk(
                    Helpers.compile(Helpers.newGxReal(cache), new SourceSpecAbsolute.Local(path)));
            cache.universeComplete(universe);
        }
        try (var cache = new CacheReal(cacheDir)) {
            var cleaned = UniverseClean.universeClean(
                    new CacheViewLocal(cache, CacheClient.local(), Helpers.emptyImportCredentials()),
                    "u",
                    TList.of(src));
            var findings = switch (cleaned) {
                case Result.Ok<UniverseClean.Cleaned, String> result ->
                    result.value().findings();
                case Result.Err<UniverseClean.Cleaned, String> result -> throw new AssertionError(result.error());
            };
            assertIterableEquals(
                    TList.of(new UniverseClean.Finding.Unused(path, unread.id().value())), findings);
        }
    }
}
