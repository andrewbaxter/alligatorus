package compilerxyz.main.tests;

import static compilerxyz.main.tests.Helpers.jsonArr;
import static compilerxyz.main.tests.Helpers.jsonField;
import static compilerxyz.main.tests.Helpers.jsonNum;
import static compilerxyz.main.tests.Helpers.jsonObj;
import static compilerxyz.main.tests.Helpers.jsonStr;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import compilerxyz.main.artifact.ArtifactBody;
import compilerxyz.main.artifact.ArtifactBodyExporter;
import compilerxyz.main.artifact.ArtifactIdSource;
import compilerxyz.main.eval.CompileConfigId;
import compilerxyz.main.eval.CompileId;
import compilerxyz.main.eval.ExprErr;
import compilerxyz.main.eval.SourceId;
import compilerxyz.main.langhelp.Compile;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.main.safejson.JsonValueNull;
import compilerxyz.main.safejson.JsonValues;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import java.io.IOException;
import org.junit.jupiter.api.Test;

public final class T0100ImportTest {
    @Test
    public void test00100ImportLiteral() {
        var mb = new TestMb();
        var modules = new TMap<String, SourceModule>();
        modules.put("other", new SourceModule.V1(TList.of(mb.return_(mb.str("Hello world (mortar)")))));
        modules.put("main", new SourceModule.V1(TList.of(mb.call(mb.log(), mb.importExpr(mb.str("other"))))));
        var gxa = Helpers.newGxWithArtifacts(modules);
        var res = Helpers.compile(gxa.gx(), new SourceSpecAbsolute.Virtual("main"));
        assertTrue(
                switch (res) {
                    case Result.Ok<?, ?> result -> true;
                    case Result.Err<?, ?> result -> false;
                },
                () -> "compile failed: " + res);
        @SuppressWarnings("unchecked")
        var ok = ((Result.Ok<Compile.CompileResult, TList<ExprErr>>) res).value();
        assertEquals(1, ok.logs().size());
        assertEquals("Hello world (mortar)", ok.logs().get(0).message());
        assertEquals(1, gxa.artifacts().data.size(), gxa.artifacts().data.toString());
        assertEquals(1, Helpers.artifactsByTag(gxa.artifacts(), "type_metadata").size());
    }

    @Test
    public void test00200ImportDefinitionset() throws IOException {
        var mb = new TestMb();
        var toStringBody = mb.call(mb.field(mb.scopeUse("inner"), mb.str("toUpperCase")), mb.tupleOf());
        var implConsumeDynamic = mb.call(
                mb.field(mb.scopeUse("ndr"), mb.str("impl_interface")),
                mb.recordOf(TList.of(
                        new TestMb.RecordPair("iface_ref", mb.evalAspectConsumeDynamic()),
                        new TestMb.RecordPair(
                                "record",
                                mb.call(
                                        mb.field(
                                                mb.call(mb.typesMap(), mb.tupleOf(mb.typesConstkey(), mb.typesExpr())),
                                                mb.str("new")),
                                        mb.recordOf(TList.of(new TestMb.RecordPair(
                                                "to_dynamic",
                                                mb.stage(mb.delegateAspect(
                                                        mb.typesString(),
                                                        mb.evalAspectConsumeDynamic(),
                                                        "to_dynamic",
                                                        "xx",
                                                        "loc",
                                                        "cv"))))))))));
        var implDynamic = mb.call(
                mb.field(mb.scopeUse("ndr"), mb.str("impl_interface")),
                mb.recordOf(TList.of(
                        new TestMb.RecordPair("iface_ref", mb.evalAspectDynamic()),
                        new TestMb.RecordPair(
                                "record",
                                mb.call(
                                        mb.field(
                                                mb.call(mb.typesMap(), mb.tupleOf(mb.typesConstkey(), mb.typesExpr())),
                                                mb.str("new")),
                                        mb.recordOf(TList.of(
                                                new TestMb.RecordPair(
                                                        "jvm_class",
                                                        mb.stage(mb.delegateAspect(
                                                                mb.typesString(),
                                                                mb.evalAspectDynamic(),
                                                                "jvm_class",
                                                                "xx"))),
                                                new TestMb.RecordPair(
                                                        "value",
                                                        mb.stage(mb.delegateAspect(
                                                                mb.typesString(),
                                                                mb.evalAspectDynamic(),
                                                                "value",
                                                                "xx",
                                                                "type",
                                                                "source"))),
                                                new TestMb.RecordPair(
                                                        "source",
                                                        mb.stage(mb.delegateAspect(
                                                                mb.typesString(),
                                                                mb.evalAspectDynamic(),
                                                                "source",
                                                                "xx",
                                                                "value"))))))))));
        var implBind = mb.call(
                mb.field(mb.scopeUse("ndr"), mb.str("impl_interface")),
                mb.recordOf(TList.of(
                        new TestMb.RecordPair("iface_ref", mb.evalAspectBind()),
                        new TestMb.RecordPair(
                                "record",
                                mb.call(
                                        mb.field(
                                                mb.call(mb.typesMap(), mb.tupleOf(mb.typesConstkey(), mb.typesExpr())),
                                                mb.str("new")),
                                        mb.recordOf(TList.of(new TestMb.RecordPair(
                                                "bind",
                                                mb.stage(mb.delegateAspect(
                                                        mb.typesString(),
                                                        mb.evalAspectBind(),
                                                        "bind",
                                                        "xx",
                                                        "loc",
                                                        "cv"))))))))));
        var implBindDynamic = mb.call(
                mb.field(mb.scopeUse("ndr"), mb.str("impl_interface")),
                mb.recordOf(TList.of(
                        new TestMb.RecordPair("iface_ref", mb.evalAspectBindDynamic()),
                        new TestMb.RecordPair(
                                "record",
                                mb.call(
                                        mb.field(
                                                mb.call(mb.typesMap(), mb.tupleOf(mb.typesConstkey(), mb.typesExpr())),
                                                mb.str("new")),
                                        mb.recordOf(TList.of(new TestMb.RecordPair(
                                                "bind_dynamic",
                                                mb.stage(mb.delegateAspect(
                                                        mb.typesString(),
                                                        mb.evalAspectBindDynamic(),
                                                        "bind_dynamic",
                                                        "xx",
                                                        "loc",
                                                        "cv"))))))))));
        var implField = mb.call(
                mb.field(mb.scopeUse("ndr"), mb.str("impl_interface")),
                mb.recordOf(TList.of(
                        new TestMb.RecordPair("iface_ref", mb.evalAspectField()),
                        new TestMb.RecordPair(
                                "record",
                                mb.call(
                                        mb.field(
                                                mb.call(mb.typesMap(), mb.tupleOf(mb.typesConstkey(), mb.typesExpr())),
                                                mb.str("new")),
                                        mb.recordOf(TList.of(new TestMb.RecordPair(
                                                "field",
                                                mb.stage(mb.delegateAspect(
                                                        mb.typesString(),
                                                        mb.evalAspectField(),
                                                        "field",
                                                        "xx",
                                                        "loc",
                                                        "value",
                                                        "key"))))))))));
        var toStringName = mb.str("to_string");
        var toStringDecl = mb.call(mb.field(mb.scopeUse("ndr"), mb.str("func")), toStringName);
        var toStringImpl = mb.call(
                mb.field(mb.scopeUse("mnfr"), mb.str("impl")),
                mb.recordOf(TList.of(
                        new TestMb.RecordPair("arg", mb.tupleOf()),
                        new TestMb.RecordPair("ret", mb.optSomeType(mb.typesString())),
                        new TestMb.RecordPair("impl_body", mb.stage(toStringBody)),
                        new TestMb.RecordPair("exception_type", mb.optNoneType()))));
        var modules = new TMap<String, SourceModule>();
        modules.put(
                "other",
                new SourceModule.V1(TList.of(
                        mb.bind(
                                "ctor",
                                mb.lower(mb.seqOf(
                                        mb.bind("d", mb.call(mb.define(), mb.tupleOf())),
                                        mb.bind(
                                                "ndr",
                                                mb.call(mb.field(mb.scopeUse("d"), mb.str("object")), mb.str("upper"))),
                                        mb.call(
                                                mb.field(mb.scopeUse("ndr"), mb.str("impl")),
                                                mb.recordOf(TList.of(
                                                        new TestMb.RecordPair("inner", mb.typesString()),
                                                        new TestMb.RecordPair("description", mb.optNoneString())))),
                                        implConsumeDynamic,
                                        implDynamic,
                                        implBind,
                                        implBindDynamic,
                                        implField,
                                        mb.bind("mnfr", toStringDecl),
                                        toStringImpl,
                                        mb.call(mb.field(mb.scopeUse("d"), mb.str("finish")), mb.tupleOf()),
                                        mb.return_(mb.field(mb.scopeUse("ndr"), mb.str("new")))))),
                        mb.return_(mb.call(mb.scopeUse("ctor"), mb.str("hello"))))));
        modules.put(
                "main",
                new SourceModule.V1(TList.of(
                        mb.bind("val", mb.importExpr(mb.str("other"))),
                        mb.call(mb.log(), mb.call(mb.field(mb.scopeUse("val"), mb.str("to_string")), mb.tupleOf())))));
        var gxa = Helpers.newGxWithArtifacts(modules);
        var res = Helpers.compile(gxa.gx(), new SourceSpecAbsolute.Virtual("main"));
        assertTrue(
                switch (res) {
                    case Result.Ok<?, ?> result -> true;
                    case Result.Err<?, ?> result -> false;
                },
                () -> "compile failed: " + res);
        @SuppressWarnings("unchecked")
        var ok = ((Result.Ok<Compile.CompileResult, TList<ExprErr>>) res).value();
        assertEquals(1, ok.logs().size());
        assertEquals("HELLO", ok.logs().get(0).message());
        var tags = new TList<String>();
        for (var art : gxa.artifacts().data.entrySet())
            tags.add(art.getValue().exporter().toString());
        assertEquals(29, gxa.artifacts().data.size(), String.join("\n", tags));
        var emptyArt = Helpers.artifactByTag(gxa.artifacts(), "record");
        assertEquals(
                new ArtifactBodyExporter.Body(new ArtifactBody(jsonStr("record"), new ArtifactBodyExporter.Root())),
                emptyArt.exporter());
        assertJsonEquals(jsonArr(), emptyArt.data());
        var objArt = Helpers.artifactByTag(gxa.artifacts(), "source_object_dynamic");
        assertEquals(
                new ArtifactBodyExporter.Body(
                        new ArtifactBody(jsonStr("source_object_dynamic"), new ArtifactBodyExporter.Root())),
                objArt.exporter());
        assertJsonEquals(
                jsonObj(
                        jsonField("def_set", artifactRef(23)),
                        jsonField("def_set_id", defSetIdJson()),
                        jsonField("name", jsonObj(jsonField("some", jsonStr("upper")))),
                        jsonField("identity", jsonObj(jsonField("source", creationJson(579)))),
                        jsonField(
                                "state",
                                jsonObj(jsonField(
                                        "source", creationJson(toStringImpl.id().value())))),
                        jsonField("metadata", artifactRef(26)),
                        jsonField("underlying_type", typeArtifact("string_dynamic")),
                        jsonField(
                                "methods",
                                jsonArr(jsonObj(
                                        jsonField("key", jsonObj(jsonField("str", jsonStr("to_string")))),
                                        jsonField("arg_type", artifactRef(24)),
                                        jsonField(
                                                "ret_type", jsonObj(jsonField("some", typeArtifact("string_dynamic")))),
                                        jsonField("exception_type", jsonObj(jsonField("none", new JsonValueNull()))),
                                        jsonField("jvm_method_name", jsonStr("_0")),
                                        jsonField("captured_externals", jsonArr()),
                                        jsonField("declaration", declarationJson(toStringDecl)),
                                        jsonField(
                                                "key_literal",
                                                jsonObj(jsonField("some", declarationJson(toStringName)))),
                                        jsonField("metadata", artifactRef(25))))),
                        jsonField(
                                "interface_impls",
                                jsonArr(
                                        interfaceImpl(
                                                implConsumeDynamic,
                                                4024,
                                                methodImpl(
                                                        4024,
                                                        "to_dynamic",
                                                        "_iface0_method0",
                                                        externalType(),
                                                        externalUnique(1024))),
                                        interfaceImpl(
                                                implDynamic,
                                                4068,
                                                methodImpl(
                                                        4068,
                                                        "jvm_class",
                                                        "_iface1_method0",
                                                        externalType(),
                                                        externalUnique(1068)),
                                                methodImpl(
                                                        4068,
                                                        "value",
                                                        "_iface1_method1",
                                                        externalType(),
                                                        externalUnique(1068)),
                                                methodImpl(
                                                        4068,
                                                        "source",
                                                        "_iface1_method2",
                                                        externalType(),
                                                        externalUnique(1068))),
                                        interfaceImpl(
                                                implBind,
                                                4022,
                                                methodImpl(
                                                        4022,
                                                        "bind",
                                                        "_iface2_method0",
                                                        externalType(),
                                                        externalUnique(1022))),
                                        interfaceImpl(
                                                implBindDynamic,
                                                4023,
                                                methodImpl(
                                                        4023,
                                                        "bind_dynamic",
                                                        "_iface3_method0",
                                                        externalType(),
                                                        externalUnique(1023))),
                                        interfaceImpl(
                                                implField,
                                                4015,
                                                methodImpl(
                                                        4015,
                                                        "field",
                                                        "_iface4_method0",
                                                        externalType(),
                                                        externalUnique(1015))))),
                        jsonField("binary_name", jsonStr("SourceObject$0_0_0e571_0_0")),
                        jsonField(
                                "compiled_class",
                                jsonObj(jsonField(
                                        "some",
                                        jsonObj(
                                                jsonField("bytecode", jsonStr("BYTECODE")),
                                                jsonField("locs", jsonStr("LOCS")),
                                                jsonField("companions", jsonArr()))))),
                        jsonField(
                                "compiled_exporter_class",
                                jsonObj(jsonField(
                                        "some",
                                        jsonObj(
                                                jsonField("bytecode", jsonStr("BYTECODE")),
                                                jsonField("locs", jsonStr("LOCS")),
                                                jsonField("companions", jsonArr())))))),
                Helpers.jsonRedacted(objArt.data()));
        var metadataArts = Helpers.artifactsByTag(gxa.artifacts(), "type_metadata");
        assertEquals(25, metadataArts.size());
        var expectedMetadata =
                JsonValues.parse("""
                {"alligatorus/display": "object(upper)", "alligatorus/fields": [], "alligatorus/methods": \
                [{"key": {"str": "to_string"}, "type": {"display": "func(record()) -> dynamic string", \
                "identity": {"none": null}, "metadata": {"some": {"ref": {"compile_id": {"compile_config": 0, \
                "source": 0}, "index": 25}}}, "path": {"none": null}}, \
                "definition": {"some": "DEFINITION"}}], "alligatorus/interfaces": \
                [{"builtin": 4024}, {"builtin": 4068}, {"builtin": 4022}, {"builtin": 4023}, {"builtin": 4015}]}
                """.replace("\"DEFINITION\"", JsonValues.serialize(declarationJson(toStringName))));
        var methodMetadata = JsonValues.parse("""
                {"alligatorus/display": "func(record()) -> dynamic string", "alligatorus/param": {"display": \
                "record()", "identity": {"none": null}, "metadata": {"some": {"body": {"data": \
                {"alligatorus/display": "record()", "alligatorus/fields": []}, "exporter": {"body": {"data": \
                "type_metadata", "exporter": {"root": {}}}}}}}, "path": {"none": null}}, "alligatorus/ret": \
                {"display": "dynamic string", "identity": {"none": null}, "metadata": {"none": null}, "path": \
                {"some": "types.string"}}}
                """);
        assertJsonEquals(
                methodMetadata,
                gxa.artifacts()
                        .artifactsGet(new ArtifactIdSource(new CompileId(new CompileConfigId(0), new SourceId(0)), 25))
                        .optUnwrap()
                        .data());
        var upperMetadata = new TList<JsonValue>();
        for (var art : metadataArts) {
            if (JsonValues.serialize(art.data()).contains("object(upper)")) upperMetadata.add(art.data());
        }
        assertEquals(1, upperMetadata.size());
        assertJsonEquals(expectedMetadata, upperMetadata.get(0));
        var defSetArt = Helpers.artifactByTag(gxa.artifacts(), "definition_set");
        assertEquals(
                new ArtifactBodyExporter.Body(
                        new ArtifactBody(jsonStr("definition_set"), new ArtifactBodyExporter.Root())),
                defSetArt.exporter());
        assertJsonEquals(
                jsonObj(
                        jsonField("def_set_id", defSetIdJson()),
                        jsonField("dependencies", jsonArr()),
                        jsonField("functions", jsonArr()),
                        jsonField("interfaces", jsonArr()),
                        jsonField("objects", jsonArr(artifactRef(22))),
                        jsonField("unions", jsonArr())),
                defSetArt.data());
    }

    private static JsonValue typeArtifact(String tag) {
        return jsonObj(jsonField(
                "body",
                jsonObj(
                        jsonField("data", new JsonValueNull()),
                        jsonField(
                                "exporter",
                                jsonObj(jsonField(
                                        "body",
                                        jsonObj(
                                                jsonField("data", jsonStr(tag)),
                                                jsonField("exporter", jsonObj(jsonField("root", jsonObj()))))))))));
    }

    private static JsonValue defSetIdJson() {
        return creationJson(571);
    }

    private static JsonValue creationJson(long expr) {
        return jsonObj(
                jsonField(
                        "compile_id",
                        jsonObj(jsonField("compile_config", jsonNum(0)), jsonField("source", jsonNum(0)))),
                jsonField(
                        "loc",
                        jsonObj(
                                jsonField("source", jsonNum(0)),
                                jsonField("expr", jsonObj(jsonField("some", jsonNum(expr)))),
                                jsonField("site", jsonObj(jsonField("none", new JsonValueNull()))))),
                jsonField("ordinal", jsonNum(0)));
    }

    private static JsonValue artifactRef(long index) {
        return jsonObj(jsonField(
                "ref",
                jsonObj(
                        jsonField(
                                "compile_id",
                                jsonObj(jsonField("compile_config", jsonNum(0)), jsonField("source", jsonNum(0)))),
                        jsonField("index", jsonNum(index)))));
    }

    private static JsonValue externalType() {
        return jsonObj(jsonField(
                "host_type",
                jsonObj(
                        jsonField("artifact", typeArtifact("string_dynamic")),
                        jsonField(
                                "entry_type",
                                jsonObj(jsonField(
                                        "body",
                                        jsonObj(
                                                jsonField("data", jsonStr("compilerxyz.main.eval.Type")),
                                                jsonField(
                                                        "exporter",
                                                        jsonObj(jsonField(
                                                                "body",
                                                                jsonObj(
                                                                        jsonField("data", jsonStr("object_dynamic")),
                                                                        jsonField(
                                                                                "exporter",
                                                                                jsonObj(jsonField(
                                                                                        "root", jsonObj()))))))))))))));
    }

    private static void assertJsonEquals(JsonValue expected, JsonValue actual) {
        assertTrue(JsonValues.equal(expected, actual), () -> "expected: " + expected + " but was: " + actual);
    }

    private static JsonValue externalUnique(long builtinId) {
        return jsonObj(jsonField("unique_ref", builtinUnique(builtinId)));
    }

    private static JsonValue builtinUnique(long identityId) {
        return jsonObj(jsonField("builtin", jsonNum(identityId)));
    }

    private static JsonValue bodyArtifact(String tag, JsonValue data) {
        return jsonObj(jsonField(
                "body",
                jsonObj(
                        jsonField("data", data),
                        jsonField(
                                "exporter",
                                jsonObj(jsonField(
                                        "body",
                                        jsonObj(
                                                jsonField("data", jsonStr(tag)),
                                                jsonField("exporter", jsonObj(jsonField("root", jsonObj()))))))))));
    }

    private static JsonValue methodImpl(
            long ifaceIdentityId, String name, String jvmMethodName, JsonValue... externals) {
        return jsonObj(
                jsonField(
                        "interface_method",
                        bodyArtifact(
                                "source_interface_method",
                                jsonObj(jsonField(
                                        "builtin",
                                        jsonObj(
                                                jsonField("iface", builtinUnique(ifaceIdentityId)),
                                                jsonField("key", jsonObj(jsonField("str", jsonStr(name))))))))),
                jsonField("jvm_method_name", jsonStr(jvmMethodName)),
                jsonField("captured_externals", jsonArr(externals)));
    }

    private static JsonValue interfaceImpl(SourceExpr declaration, long identityId, JsonValue... methodImpls) {
        return jsonObj(
                jsonField(
                        "iface",
                        bodyArtifact(
                                "source_interface_dynamic", jsonObj(jsonField("builtin", builtinUnique(identityId))))),
                jsonField("method_impls", jsonArr(methodImpls)),
                jsonField("declaration", declarationJson(declaration)));
    }

    private static JsonValue declarationJson(SourceExpr declaration) {
        return jsonObj(
                jsonField("source", jsonNum(0)),
                jsonField(
                        "expr",
                        jsonObj(jsonField("some", jsonNum(declaration.id().value())))),
                jsonField("site", jsonObj(jsonField("none", new JsonValueNull()))));
    }

    @Test
    public void test00300ImportTransitiveDefinitionset() {
        var mb = new TestMb();
        var modules = new TMap<String, SourceModule>();
        modules.put(
                "module_b",
                new SourceModule.V1(TList.of(
                        mb.bind("d", mb.call(mb.define(), mb.tupleOf())),
                        mb.bind("nfr", mb.call(mb.field(mb.scopeUse("d"), mb.str("func")), mb.str("func_b"))),
                        mb.bind("f", mb.field(mb.scopeUse("nfr"), mb.str("func"))),
                        mb.call(
                                mb.field(mb.scopeUse("nfr"), mb.str("impl")),
                                mb.recordOf(TList.of(
                                        new TestMb.RecordPair("arg", mb.tupleOf()),
                                        new TestMb.RecordPair("ret", mb.optSomeType(mb.typesString())),
                                        new TestMb.RecordPair("impl_body", mb.stage(mb.str("hello"))),
                                        new TestMb.RecordPair("exception_type", mb.optNoneType()),
                                        new TestMb.RecordPair("description", mb.optNoneString())))),
                        mb.call(mb.field(mb.scopeUse("d"), mb.str("finish")), mb.tupleOf()),
                        mb.return_(mb.scopeUse("f")))));
        modules.put(
                "module_a",
                new SourceModule.V1(TList.of(
                        mb.bind("func_b", mb.importExpr(mb.str("module_b"))),
                        mb.bind("d", mb.call(mb.define(), mb.tupleOf())),
                        mb.bind("nfr", mb.call(mb.field(mb.scopeUse("d"), mb.str("func")), mb.str("func_a"))),
                        mb.bind("f", mb.field(mb.scopeUse("nfr"), mb.str("func"))),
                        mb.call(
                                mb.field(mb.scopeUse("nfr"), mb.str("impl")),
                                mb.recordOf(TList.of(
                                        new TestMb.RecordPair("arg", mb.tupleOf()),
                                        new TestMb.RecordPair("ret", mb.optSomeType(mb.typesString())),
                                        new TestMb.RecordPair(
                                                "impl_body",
                                                mb.stage(mb.call(mb.lower(mb.scopeUse("func_b")), mb.tupleOf()))),
                                        new TestMb.RecordPair("exception_type", mb.optNoneType()),
                                        new TestMb.RecordPair("description", mb.optNoneString())))),
                        mb.call(mb.field(mb.scopeUse("d"), mb.str("finish")), mb.tupleOf()),
                        mb.return_(mb.scopeUse("f")))));
        modules.put(
                "main",
                new SourceModule.V1(TList.of(
                        mb.bind("func_a", mb.importExpr(mb.str("module_a"))),
                        mb.call(mb.log(), mb.call(mb.scopeUse("func_a"), mb.tupleOf())))));
        var gx = Helpers.newGx(modules);
        var res = Helpers.compile(gx, new SourceSpecAbsolute.Virtual("main"));
        assertTrue(
                switch (res) {
                    case Result.Ok<?, ?> result -> true;
                    case Result.Err<?, ?> result -> false;
                },
                () -> "compile failed: " + res);
        @SuppressWarnings("unchecked")
        var ok = ((Result.Ok<Compile.CompileResult, TList<ExprErr>>) res).value();
        assertEquals(1, ok.logs().size());
        assertEquals("hello", ok.logs().get(0).message());
    }

    @Test
    public void test00400ImportCycle() {
        var mb = new TestMb();
        var modules = new TMap<String, SourceModule>();
        modules.put("module_a", new SourceModule.V1(TList.of(mb.return_(mb.importExpr(mb.str("module_b"))))));
        modules.put("module_b", new SourceModule.V1(TList.of(mb.return_(mb.importExpr(mb.str("module_a"))))));
        modules.put("main", new SourceModule.V1(TList.of(mb.return_(mb.importExpr(mb.str("module_a"))))));
        var gx = Helpers.newGx(modules);
        var res = Helpers.compile(gx, new SourceSpecAbsolute.Virtual("main"));
        assertTrue(
                switch (res) {
                    case Result.Ok<?, ?> result -> false;
                    case Result.Err<?, ?> result -> true;
                },
                () -> "expected import cycle error, got: " + res);
    }
}
