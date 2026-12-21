package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import compilerxyz.main.eval.CompileConfigId;
import compilerxyz.main.eval.CompileId;
import compilerxyz.main.langhelp.cache.CacheReal;
import compilerxyz.main.langhelp.serve.ServeRename;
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
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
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
            var unit = new CompileId(
                    new CompileConfigId(0), cache.sourcesIdFor(new SourceSpecAbsolute.Local(main.toString())));
            switch (ServeRename.rename(cache, unit, id(useKey), "renamed")) {
                case Result.Ok<ServeRename.Renamed, String> result -> {
                    assertEquals(
                            2, result.value().edits().size(), result.value().toString());
                    assertTrue(
                            result.value().uncovered().isEmpty(), result.value().toString());
                }
                case Result.Err<ServeRename.Renamed, String> result -> throw new AssertionError(result.error());
            }
            assertEquals("renamed", literalIn(lib, id(methodName)));
            assertEquals("renamed", literalIn(main, id(useKey)));
            switch (ServeRename.rename(cache, unit, id(hUseName), "holder")) {
                case Result.Ok<ServeRename.Renamed, String> result -> {
                    assertEquals(
                            2, result.value().edits().size(), result.value().toString());
                    assertTrue(
                            result.value().uncovered().isEmpty(), result.value().toString());
                }
                case Result.Err<ServeRename.Renamed, String> result -> throw new AssertionError(result.error());
            }
            assertEquals("holder", literalIn(main, id(hName)));
            assertEquals("holder", literalIn(main, id(hUseName)));
        }
        assertEquals(
                "start",
                Helpers.compileOk(main, tmp.resolve("cache2")).logs().get(0).message());
    }
}
