package compilerxyz.main.langhelp.cache;

import compilerxyz.main.eval.BindSite;
import compilerxyz.main.eval.CallEdge;
import compilerxyz.main.eval.CompileConfigId;
import compilerxyz.main.eval.CompileId;
import compilerxyz.main.eval.SourceId;
import compilerxyz.main.eval.StatementSite;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.main.safejson.JsonValueArray;
import compilerxyz.main.safejson.JsonValueNumberInt;
import compilerxyz.main.safejson.JsonValueObject;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import compilerxyz.prelude.util.TOrderedMap;
import compilerxyz.prelude.util.TSet;

public final class UniverseFactsCodec {
    private final CompileProductCodec product = new CompileProductCodec();

    public UniverseFactsCodec() {}

    public JsonValue universeFactsCodecToValue(CacheReal.UniverseFacts facts) {
        var obj = new TOrderedMap<String, JsonValue>();
        var compiles = new TList<JsonValue>();
        for (var id : facts.compiles()) {
            compiles.add(new JsonValueArray(TList.of(
                    new JsonValueNumberInt(id.compileConfig().value()),
                    new JsonValueNumberInt(id.source().value()))));
        }
        obj.put("compiles", new JsonValueArray(compiles));
        var failed = new TList<JsonValue>();
        for (var id : facts.failed()) failed.add(new JsonValueNumberInt(id.value()));
        obj.put("failed", new JsonValueArray(failed));
        var failedSites = new TList<JsonValue>();
        for (var site : facts.failedSites()) {
            failedSites.add(new JsonValueArray(
                    TList.of(new JsonValueNumberInt(site.source().value()), new JsonValueNumberInt(site.expr()))));
        }
        obj.put("failed_sites", new JsonValueArray(failedSites));
        obj.put("binds", product.compileProductCodecBindsToValue(facts.binds()));
        obj.put("failed_statements", product.compileProductCodecSitesToValue(facts.failedStatements()));
        obj.put("statements", product.compileProductCodecSitesToValue(facts.statements()));
        obj.put("functions", product.compileProductCodecSitesToValue(facts.functions()));
        obj.put("bodies", product.compileProductCodecSitesToValue(facts.bodies()));
        obj.put("interface_methods", product.compileProductCodecSitesToValue(facts.interfaceMethods()));
        obj.put("root_calls", product.compileProductCodecSitesToValue(facts.rootCalls()));
        var calls = new TSet<CallEdge>();
        for (var entry : facts.calls().entrySet()) {
            for (var to : entry.getValue()) calls.add(new CallEdge(entry.getKey(), to));
        }
        obj.put("calls", product.compileProductCodecCallsToValue(calls));
        obj.put("interrupted", product.compileProductCodecSitesToValue(facts.interrupted()));
        return new JsonValueObject(obj);
    }

    public CacheReal.UniverseFacts universeFactsCodecFromValue(JsonValue value) {
        var obj = (JsonValueObject) value;
        var compiles = new TSet<CompileId>();
        for (var element : ((JsonValueArray) obj.get("compiles").optUnwrap()).elements()) {
            var fields = ((JsonValueArray) element).elements();
            compiles.add(new CompileId(
                    new CompileConfigId(((JsonValueNumberInt) fields.get(0)).value()),
                    new SourceId(((JsonValueNumberInt) fields.get(1)).value())));
        }
        var failed = new TSet<SourceId>();
        for (var element : ((JsonValueArray) obj.get("failed").optUnwrap()).elements()) {
            failed.add(new SourceId(((JsonValueNumberInt) element).value()));
        }
        var failedSites = new TSet<BindSite>();
        for (var element : ((JsonValueArray) obj.get("failed_sites").optUnwrap()).elements()) {
            var fields = ((JsonValueArray) element).elements();
            failedSites.add(new BindSite(
                    new SourceId(((JsonValueNumberInt) fields.get(0)).value()),
                    ((JsonValueNumberInt) fields.get(1)).value()));
        }
        var calls = new TMap<StatementSite, TSet<StatementSite>>();
        for (var edge :
                product.compileProductCodecCallsFromValue(obj.get("calls").optUnwrap())) {
            calls.computeIfAbsentT(edge.from(), k -> new TSet<>()).add(edge.to());
        }
        return new CacheReal.UniverseFacts(
                compiles,
                failed,
                failedSites,
                product.compileProductCodecBindsFromValue(obj.get("binds").optUnwrap()),
                product.compileProductCodecSitesFromValue(
                        obj.get("failed_statements").optUnwrap()),
                product.compileProductCodecSitesFromValue(obj.get("statements").optUnwrap()),
                product.compileProductCodecSitesFromValue(obj.get("functions").optUnwrap()),
                product.compileProductCodecSitesFromValue(obj.get("bodies").optUnwrap()),
                product.compileProductCodecSitesFromValue(
                        obj.get("interface_methods").optUnwrap()),
                product.compileProductCodecSitesFromValue(obj.get("root_calls").optUnwrap()),
                calls,
                product.compileProductCodecSitesFromValue(obj.get("interrupted").optUnwrap()));
    }
}
