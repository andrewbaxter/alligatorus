package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;

import compilerxyz.main.langhelp.cache.CacheReal;
import compilerxyz.main.langhelp.tools.ToolEdit;
import compilerxyz.main.langhelp.tools.ToolRename;
import compilerxyz.main.langhelp.tools.ToolResult;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.main.safejson.JsonValueArray;
import compilerxyz.main.safejson.JsonValueNumberInt;
import compilerxyz.main.safejson.JsonValueObject;
import compilerxyz.main.safejson.JsonValueString;
import compilerxyz.main.safejson.JsonValues;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public final class T0282RenameTest {
    private static long id(SourceExpr e) {
        return e.id().value();
    }

    private static Opt<String> literalAt(JsonValue value, long id) {
        switch (value) {
            case JsonValueObject json -> {
                var idOpt = json.get("id");
                var matches = idOpt.optIsSome()
                        && switch (idOpt.optUnwrap()) {
                            case JsonValueNumberInt jsonValue -> jsonValue.value() == id;
                            default -> false;
                        };
                if (matches) {
                    var variant = (JsonValueObject) json.get("variant").optUnwrap();
                    var literal = (JsonValueObject) variant.get("literal").optUnwrap();
                    return Opt.some(((JsonValueString) literal.get("str").optUnwrap()).value());
                }
                for (var key : json.keys()) {
                    var found = literalAt(json.get(key).optUnwrap(), id);
                    if (found.optIsSome()) return found;
                }
                return Opt.none();
            }
            case JsonValueArray json -> {
                for (var element : json.elements()) {
                    var found = literalAt(element, id);
                    if (found.optIsSome()) return found;
                }
                return Opt.none();
            }
            default -> {
                return Opt.none();
            }
        }
    }

    private static JsonValue applyEdit(JsonValue value, ToolEdit edit) {
        return switch (value) {
            case JsonValueObject json -> {
                var idOpt = json.get("id");
                var matches = idOpt.optIsSome()
                        && switch (idOpt.optUnwrap()) {
                            case JsonValueNumberInt jsonValue -> jsonValue.value() == edit.expr();
                            default -> false;
                        };
                if (matches) {
                    yield setPath(
                            json, TList.from(List.of(edit.path().substring(1).split("\\."))), 0, edit.value());
                }
                var out = new TOrderedMap<String, JsonValue>();
                for (var key : json.keys()) out.put(key, applyEdit(json.get(key).optUnwrap(), edit));
                yield new JsonValueObject(out);
            }
            case JsonValueArray json -> {
                var out = new TList<JsonValue>(json.len());
                for (var element : json.elements()) out.add(applyEdit(element, edit));
                yield new JsonValueArray(out);
            }
            default -> value;
        };
    }

    private static JsonValue setPath(JsonValue at, TList<String> path, int index, JsonValue value) {
        if (index == path.size()) return value;
        var object = (JsonValueObject) at;
        var out = new TOrderedMap<String, JsonValue>();
        for (var key : object.keys()) {
            var inner = object.get(key).optUnwrap();
            out.put(key, key.equals(path.get(index)) ? setPath(inner, path, index + 1, value) : inner);
        }
        return new JsonValueObject(out);
    }

    private static Result<ToolResult, String> rename(CacheReal cache, Path main, long expr, String name)
            throws IOException {
        var args = "{\"source\": {\"local\": {\"path\": " + JsonValues.serialize(new JsonValueString(main.toString()))
                + "}}, \"import_state\": 0, \"expr\": " + expr + ", \"name\": "
                + JsonValues.serialize(new JsonValueString(name)) + "}";
        var renamed = new ToolRename().toolRun(cache, (JsonValueObject) JsonValues.parse(args));
        switch (renamed) {
            case Result.Ok<ToolResult, String> result -> {
                for (var edit : result.value().edits()) {
                    var file = Path.of(((SourceSpecAbsolute.Local) edit.source()).path());
                    Files.writeString(
                            file, JsonValues.serialize(applyEdit(JsonValues.parse(Files.readString(file)), edit)));
                }
            }
            case Result.Err<ToolResult, String> result -> {}
        }
        return renamed;
    }

    private static String literalIn(Path file, long id) throws IOException {
        var found = literalAt(JsonValues.parse(Files.readString(file)), id);
        if (found.optIsNone()) throw new AssertionError("no string literal " + id + " in " + file);
        return found.optUnwrap();
    }

    @Test
    public void test00000RenameMethodKeyAcrossModulesAndLocalBinding(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var src = tmp.resolve("src");
        Files.createDirectories(src);
        var lib = src.resolve("lib.at");
        var main = src.resolve("main.at");
        var methodName = e.mb.str("used");
        Helpers.writeModule(
                lib,
                TList.of(
                        e.let("d", e.define()),
                        e.let("obj", e.defObject(e.v("d"), "holder")),
                        e.objectImpl(e.v("obj"), e.rec(e.p("out", e.strListType()))),
                        e.callM(
                                e.call(e.fld(e.v("obj"), "func"), methodName),
                                "impl",
                                e.rec(
                                        e.p("arg", e.mb.tupleOf()),
                                        e.p("ret", e.retSome(e.mb.typesString())),
                                        e.p(
                                                "impl_body",
                                                e.stage(e.seq(e.ret(e.join(e.fld(e.v("inner"), "out"), ","))))),
                                        e.p("exception_type", e.mb.optNoneType()))),
                        e.let("mk", e.defFunc(e.v("d"), "mk")),
                        e.funcImpl(
                                e.v("mk"),
                                e.mb.tupleOf(),
                                e.retSome(e.fld(e.v("obj"), "type")),
                                e.mb.optNoneType(),
                                e.stage(e.call(
                                        e.lower(e.fld(e.v("obj"), "new")),
                                        e.rec(e.p("out", e.listNew(e.mb.typesString(), e.s("start"))))))),
                        e.finish(e.v("d")),
                        e.ret(e.fld(e.v("mk"), "func"))));
        var useKey = e.mb.str("used");
        var hName = e.mb.str("h");
        var hUseName = e.mb.str("h");
        var libImport = e.mb.field(
                e.mb.importRecord(TList.of(new SourceExpr.RecordEntry(e.mb.str("l"), e.mb.sourceLocal(e.s("lib.at"))))),
                e.mb.str("l"));
        var hBind = new SourceExpr(e.mb.id(), new SourceExpr.Bind(hName, e.call(libImport, e.tup())));
        var hUse = new SourceExpr(e.mb.id(), new SourceExpr.ScopeUse(hUseName));
        var useField = e.mb.field(hUse, useKey);
        Helpers.writeModule(main, TList.of(hBind, e.let("x", e.call(useField, e.tup())), e.call(e.mb.log(), e.v("x"))));
        var cacheDir = tmp.resolve("cache");
        assertEquals("start", Helpers.compileOk(main, cacheDir).logs().get(0).message());
        try (var cache = new CacheReal(cacheDir)) {
            switch (rename(cache, main, id(useKey), "renamed")) {
                case Result.Ok<ToolResult, String> result -> {
                    assertEquals(
                            2, result.value().edits().size(), result.value().toString());
                    assertEquals(
                            "{\"uncovered\":[]}",
                            JsonValues.serialize(result.value().report()));
                    assertEquals(
                            ToolRename.LITERAL_PATH,
                            result.value().edits().get(0).path());
                }
                case Result.Err<ToolResult, String> result -> throw new AssertionError(result.error());
            }
            assertEquals("renamed", literalIn(lib, id(methodName)));
            assertEquals("renamed", literalIn(main, id(useKey)));
            switch (rename(cache, main, id(hUseName), "holder")) {
                case Result.Ok<ToolResult, String> result -> {
                    assertEquals(
                            2, result.value().edits().size(), result.value().toString());
                    assertEquals(
                            "{\"uncovered\":[]}",
                            JsonValues.serialize(result.value().report()));
                }
                case Result.Err<ToolResult, String> result -> throw new AssertionError(result.error());
            }
            assertEquals("holder", literalIn(main, id(hName)));
            assertEquals("holder", literalIn(main, id(hUseName)));
            switch (rename(cache, main, id(useKey), "again")) {
                case Result.Ok<ToolResult, String> result -> {
                    assertEquals(
                            2, result.value().edits().size(), result.value().toString());
                }
                case Result.Err<ToolResult, String> result -> throw new AssertionError(result.error());
            }
            assertEquals("again", literalIn(lib, id(methodName)));
            assertEquals("again", literalIn(main, id(useKey)));
        }
        assertEquals(
                "start",
                Helpers.compileOk(main, tmp.resolve("cache2")).logs().get(0).message());
    }
}
