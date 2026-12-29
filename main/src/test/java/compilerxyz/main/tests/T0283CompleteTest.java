package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import compilerxyz.main.gen.codec.SourceExprCodec;
import compilerxyz.main.langhelp.CacheViewLocal;
import compilerxyz.main.langhelp.cache.CacheClient;
import compilerxyz.main.langhelp.cache.CacheReal;
import compilerxyz.main.langhelp.tools.ToolComplete;
import compilerxyz.main.langhelp.tools.ToolResult;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.main.safejson.JsonValueArray;
import compilerxyz.main.safejson.JsonValueNumberInt;
import compilerxyz.main.safejson.JsonValueObject;
import compilerxyz.main.safejson.JsonValueString;
import compilerxyz.main.safejson.JsonValues;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public final class T0283CompleteTest {
    private record Report(TList<String> labels, TList<String> kinds, TList<String> displays, TList<String> reasons) {}

    private static Report complete(CacheReal cache, Path main, SourceExpr at) throws IOException {
        var args = "{\"source\": {\"local\": {\"path\": " + JsonValues.serialize(new JsonValueString(main.toString()))
                + "}}, \"import_state\": 0, \"expr\": " + at.id().value() + "}";
        var result = new ToolComplete()
                .toolRun(
                        new CacheViewLocal(cache, CacheClient.local(), Helpers.emptyImportCredentials()),
                        (JsonValueObject) JsonValues.parse(args));
        var report = switch (result) {
            case Result.Ok<ToolResult, String> outcome ->
                (JsonValueObject) outcome.value().report();
            case Result.Err<ToolResult, String> outcome -> throw new AssertionError(outcome.error());
        };
        var labels = new TList<String>();
        var kinds = new TList<String>();
        var displays = new TList<String>();
        for (var item : ((JsonValueArray) report.get("completions").optUnwrap()).elements()) {
            var object = (JsonValueObject) item;
            labels.add(((JsonValueString) object.get("label").optUnwrap()).value());
            kinds.add(((JsonValueString) object.get("kind").optUnwrap()).value());
            displays.add(((JsonValueString) object.get("display").optUnwrap()).value());
        }
        var reasons = new TList<String>();
        for (var item : ((JsonValueArray) report.get("uncovered").optUnwrap()).elements()) {
            reasons.add(
                    ((JsonValueString) ((JsonValueObject) item).get("reason").optUnwrap()).value());
        }
        return new Report(labels, kinds, displays, reasons);
    }

    @Test
    public void test00000ScopeMembersAndRecordKeys(@TempDir Path tmp) throws IOException {
        scopeMembersAndRecordKeys(tmp, Helpers.ModulePrepare.PLAIN);
    }

    @Test
    public void test00001ScopeMembersAndRecordKeysAnnotated(@TempDir Path tmp) throws IOException {
        scopeMembersAndRecordKeys(tmp, Helpers.ModulePrepare.ANNOTATED);
    }

    private static void scopeMembersAndRecordKeys(Path tmp, Helpers.ModulePrepare prepare) throws IOException {
        var e = new TestMbShorthand();
        var src = tmp.resolve("src");
        Files.createDirectories(src);
        var lib = src.resolve("lib.at");
        var main = src.resolve("main.at");
        var useKey = e.mb.str("used");
        var chainKey = e.mb.str("used");
        var implEntries = TList.of(
                new SourceExpr.RecordEntry(e.s("arg"), e.mb.tupleOf()),
                new SourceExpr.RecordEntry(e.s("ret"), e.retSome(e.fld(e.v("obj"), "type"))),
                new SourceExpr.RecordEntry(e.s("exception_type"), e.mb.optNoneType()),
                new SourceExpr.RecordEntry(
                        e.s("impl_body"),
                        e.stage(e.call(
                                e.lower(e.fld(e.v("obj"), "new")),
                                e.rec(e.p("out", e.listNew(e.mb.typesString(), e.s("start"))))))),
                new SourceExpr.RecordEntry(e.s("description"), e.optNone(e.mb.typesString())));
        var implRecord = e.mb.record(implEntries);
        var implFunc = e.fld(e.v("mk"), "impl");
        var implCall = e.call(implFunc, implRecord);
        var dUse = e.v("d");
        var before = TList.of(
                e.let("d", e.define()),
                e.let("obj", e.defObject(e.v("d"), "holder")),
                e.objectImpl(e.v("obj"), e.rec(e.p("out", e.strListType()))),
                e.callM(
                        e.call(e.fld(e.v("obj"), "func"), e.s("used")),
                        "impl",
                        e.rec(
                                e.p("arg", e.mb.tupleOf()),
                                e.p("ret", e.retSome(e.mb.typesString())),
                                e.p("impl_body", e.stage(e.seq(e.ret(e.join(e.fld(e.v("inner"), "out"), ","))))),
                                e.p("exception_type", e.mb.optNoneType()))),
                e.let("mk", e.defFunc(e.v("d"), "mk")));
        var after = TList.of(e.callM0(dUse, "finish"), e.ret(e.fld(e.v("mk"), "func")));
        var body = new TList<SourceExpr>();
        body.addAll(before);
        body.add(implCall);
        body.addAll(after);
        Helpers.writeModulePrepared(prepare, e.mb, lib, body);
        var plainRecord = e.rec(e.p("a", e.n(1)));
        var xUse = e.v("x");
        Helpers.writeModulePrepared(
                prepare,
                e.mb,
                main,
                TList.of(
                        e.let("h", e.call(e.importLocal("l", "lib.at"), e.tup())),
                        e.let("x", e.call(e.mb.field(e.v("h"), useKey), e.tup())),
                        e.let(
                                "y",
                                e.call(e.mb.field(e.call(e.importLocal("l", "lib.at"), e.tup()), chainKey), e.tup())),
                        e.let("r", plainRecord),
                        e.call(e.mb.log(), xUse)));
        var cacheDir = tmp.resolve("cache");
        assertEquals("start", Helpers.compileOk(main, cacheDir).logs().get(0).message());
        var trimmedEntries = new TList<SourceExpr.RecordEntry>();
        for (int i = 0; i < implEntries.size() - 1; i++) trimmedEntries.add(implEntries.get(i));
        var trimmedBody = new TList<SourceExpr>();
        trimmedBody.addAll(before);
        trimmedBody.add(new SourceExpr(
                implCall.id(),
                new SourceExpr.Call(implFunc, new SourceExpr(implRecord.id(), new SourceExpr.Record(trimmedEntries)))));
        trimmedBody.addAll(after);
        Helpers.writeModulePrepared(prepare, e.mb, lib, trimmedBody);
        try (var cache = new CacheReal(cacheDir)) {
            var scope = complete(cache, lib, dUse);
            assertTrue(scope.labels().contains("\"d\""), scope.toString());
            assertTrue(scope.labels().contains("\"obj\""), scope.toString());
            assertTrue(scope.labels().contains("\"mk\""), scope.toString());
            assertTrue(!scope.labels().contains("\"inner\""), scope.toString());
            assertEquals(0, scope.reasons().size(), scope.toString());
            for (var kind : scope.kinds()) assertEquals(ToolComplete.KIND_SCOPE, kind);

            var outer = complete(cache, main, xUse);
            assertTrue(outer.labels().contains("\"h\""), outer.toString());
            assertTrue(outer.labels().contains("\"x\""), outer.toString());
            assertTrue(!outer.labels().contains("\"d\""), outer.toString());
            assertEquals("dynamic string", outer.displays().get(outer.labels().indexOf("\"x\"")), outer.toString());

            var members = complete(cache, main, useKey);
            assertTrue(members.labels().contains("\"used\""), members.toString());
            for (var kind : members.kinds()) assertEquals(ToolComplete.KIND_MEMBER, kind);

            var chained = complete(cache, main, chainKey);
            assertTrue(chained.labels().contains("\"used\""), chained.toString());

            var keys = complete(cache, lib, implRecord);
            assertEquals(1, keys.labels().size(), keys.toString());
            assertEquals("\"description\"", keys.labels().get(0), keys.toString());
            assertEquals(ToolComplete.KIND_RECORD_KEY, keys.kinds().get(0), keys.toString());

            var plain = complete(cache, main, plainRecord);
            assertEquals(0, plain.labels().size(), plain.toString());
            assertEquals(1, plain.reasons().size(), plain.toString());
            assertTrue(plain.reasons().get(0).contains("not an argument of a call"), plain.toString());
        }
    }

    private static JsonValue replaceById(JsonValue value, long id, JsonValue replacement) {
        return switch (value) {
            case JsonValueObject json -> {
                var idOpt = json.get("id");
                var matches = idOpt.optIsSome()
                        && switch (idOpt.optUnwrap()) {
                            case JsonValueNumberInt jsonValue -> jsonValue.value() == id;
                            default -> false;
                        };
                if (matches) yield replacement;
                var out = new TOrderedMap<String, JsonValue>();
                for (var key : json.keys())
                    out.put(key, replaceById(json.get(key).optUnwrap(), id, replacement));
                yield new JsonValueObject(out);
            }
            case JsonValueArray json -> {
                var out = new TList<JsonValue>(json.len());
                for (var element : json.elements()) out.add(replaceById(element, id, replacement));
                yield new JsonValueArray(out);
            }
            default -> value;
        };
    }

    private static SourceExpr interfaceMethod(TestMbShorthand e, String name) {
        return e.callM(
                e.v("iface"),
                "func",
                e.rec(
                        e.p("name", e.s(name)),
                        e.p("arg", e.mb.tupleOf()),
                        e.p("ret", e.retSome(e.mb.typesString())),
                        e.p("exception_type", e.mb.optNoneType())));
    }

    @Test
    public void test00100ImplInterfaceKeysThroughAnImportedInterface(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var src = tmp.resolve("src");
        Files.createDirectories(src);
        var ifc = src.resolve("ifc.at");
        var main = src.resolve("main.at");
        Helpers.writeModule(
                ifc,
                TList.of(
                        e.let("d", e.define()),
                        e.let("iface", e.callM0(e.v("d"), "interface")),
                        e.interfaceImpl(e.v("iface")),
                        interfaceMethod(e, "first"),
                        interfaceMethod(e, "second"),
                        e.finish(e.v("d")),
                        e.ret(e.fld(e.v("iface"), "type"))));
        var full = e.rec(
                e.p("first", e.stage(e.seq(e.ret(e.s("one"))))), e.p("second", e.stage(e.seq(e.ret(e.s("two"))))));
        var methods = e.call(
                e.fld(e.call(e.mb.typesMap(), e.mb.tupleOf(e.mb.typesConstkey(), e.mb.typesExpr())), "new"), full);
        Helpers.writeModule(
                main,
                TList.of(
                        e.let("i", e.importLocal("ifc", "ifc.at")),
                        e.let("d", e.define()),
                        e.let("obj", e.defObject(e.v("d"), "holder")),
                        e.objectImpl(e.v("obj"), e.mb.typesInt()),
                        e.callM(
                                e.v("obj"),
                                "impl_interface",
                                e.rec(e.p("iface_ref", e.v("i")), e.p("record", methods))),
                        e.finish(e.v("d")),
                        e.call(e.mb.log(), e.s("done"))));
        var cacheDir = tmp.resolve("cache");
        assertEquals("done", Helpers.compileOk(main, cacheDir).logs().get(0).message());
        var partial = new SourceExpr(
                full.id(),
                new SourceExpr.Record(
                        TList.of(new SourceExpr.RecordEntry(e.s("first"), e.stage(e.seq(e.ret(e.s("one"))))))));
        Files.writeString(
                main,
                JsonValues.serialize(replaceById(
                        JsonValues.parse(Files.readString(main)),
                        full.id().value(),
                        SourceExprCodec.toValue(partial))));
        try (var cache = new CacheReal(cacheDir)) {
            var keys = complete(cache, main, partial);
            assertEquals(1, keys.labels().size(), keys.toString());
            assertEquals("\"second\"", keys.labels().get(0), keys.toString());
            assertTrue(keys.displays().get(0).startsWith("func("), keys.toString());
        }
        var failedDir = tmp.resolve("cache_failed");
        try (var cache = new CacheReal(failedDir)) {
            switch (Helpers.compile(Helpers.newGxReal(cache), new SourceSpecAbsolute.Local(main.toString()))) {
                case Result.Ok<?, ?> res -> throw new AssertionError("the partial impl compiled: " + res);
                case Result.Err<?, ?> res -> {}
            }
        }
        try (var cache = new CacheReal(failedDir)) {
            var keys = complete(cache, main, partial);
            assertEquals(1, keys.labels().size(), keys.toString());
            assertEquals("\"second\"", keys.labels().get(0), keys.toString());
        }
    }
}
