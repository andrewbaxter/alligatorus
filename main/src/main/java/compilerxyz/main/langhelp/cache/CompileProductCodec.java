package compilerxyz.main.langhelp.cache;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.ArtifactJson;
import compilerxyz.main.eval.ArtifactExprErr;
import compilerxyz.main.eval.BindSite;
import compilerxyz.main.eval.BindUse;
import compilerxyz.main.eval.CallEdge;
import compilerxyz.main.eval.CompileConfigId;
import compilerxyz.main.eval.CompileId;
import compilerxyz.main.eval.CompileRes;
import compilerxyz.main.eval.CompileResResult;
import compilerxyz.main.eval.CompileTraceCodec;
import compilerxyz.main.eval.ExprErr;
import compilerxyz.main.eval.LogEntry;
import compilerxyz.main.eval.SiteRecords;
import compilerxyz.main.eval.SourceId;
import compilerxyz.main.eval.StatementSite;
import compilerxyz.main.gen.codec.ArtifactExprErrCodec;
import compilerxyz.main.langhelp.Compiles;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.main.safejson.JsonValueArray;
import compilerxyz.main.safejson.JsonValueBoolean;
import compilerxyz.main.safejson.JsonValueNumberInt;
import compilerxyz.main.safejson.JsonValueObject;
import compilerxyz.main.safejson.JsonValueString;
import compilerxyz.main.syntax.RemoteOrigin;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import compilerxyz.prelude.util.TOrderedMap;
import compilerxyz.prelude.util.TSet;

public final class CompileProductCodec {
    private static final long BIND_EVALUATED = 1;
    private static final long BIND_READ = 2;
    private static final long BIND_DROPPED = 4;
    private final CompileTraceCodec traceCodec = new CompileTraceCodec();

    public CompileProductCodec() {}

    public JsonValue compileProductCodecResToValue(CompileRes res) {
        var obj = new TOrderedMap<String, JsonValue>();
        obj.put("start", new JsonValueNumberInt(res.startMs()));
        obj.put("end", new JsonValueNumberInt(res.endMs()));
        obj.put("local", new JsonValueBoolean(res.local()));
        var logsArr = new TList<JsonValue>();
        for (var log : res.logs()) {
            var lm = new TOrderedMap<String, JsonValue>();
            lm.put("t", new JsonValueNumberInt(log.timestampMs()));
            lm.put("m", new JsonValueString(log.message()));
            logsArr.add(new JsonValueObject(lm));
        }
        obj.put("logs", new JsonValueArray(logsArr));
        switch (res.result()) {
            case CompileResResult.Err compileResResult -> {
                var errors = new TList<JsonValue>();
                for (var error : compileResResult.errors()) {
                    errors.add(ArtifactExprErrCodec.toValue(ArtifactExprErr.fromExprErr(error)));
                }
                obj.put("errors", new JsonValueArray(errors));
            }
            case CompileResResult.Ok compileResResult -> {
                if (compileResResult.artifact().optIsSome()) {
                    obj.put(
                            "artifact",
                            ArtifactJson.encodeArtifact(
                                    compileResResult.artifact().optUnwrap()));
                }
            }
        }
        return new JsonValueObject(obj);
    }

    public CompileRes compileProductCodecResFromValue(JsonValue value) {
        var obj = (JsonValueObject) value;
        var startMs = ((JsonValueNumberInt) obj.get("start").optUnwrap()).value();
        var endMs = ((JsonValueNumberInt) obj.get("end").optUnwrap()).value();
        var local = ((JsonValueBoolean) obj.get("local").optUnwrap()).value();
        var logsArr = (JsonValueArray) obj.get("logs").optUnwrap();
        var logs = new TList<LogEntry>();
        for (var e : logsArr.elements()) {
            var lo = (JsonValueObject) e;
            var t = ((JsonValueNumberInt) lo.get("t").optUnwrap()).value();
            var m = ((JsonValueString) lo.get("m").optUnwrap()).value();
            logs.add(new LogEntry(t, m));
        }
        var errorsJson = obj.get("errors");
        if (errorsJson.optIsSome()) {
            var errors = new TList<ExprErr>();
            for (var e : ((JsonValueArray) errorsJson.optUnwrap()).elements()) {
                errors.add(ArtifactExprErrCodec.fromValue(e).toExprErr());
            }
            return new CompileRes(startMs, endMs, logs, local, new CompileResResult.Err(errors));
        }
        var artifactJson = obj.get("artifact");
        Opt<Artifact> art = Opt.none();
        if (artifactJson.optIsSome()) {
            art = Opt.some(ArtifactJson.decodeArtifact(artifactJson.optUnwrap()));
        }
        return new CompileRes(startMs, endMs, logs, local, new CompileResResult.Ok(art));
    }

    public JsonValue compileProductCodecErrorsToValue(TList<ExprErr> errors) {
        var out = new TList<JsonValue>();
        for (var error : errors) out.add(ArtifactExprErrCodec.toValue(ArtifactExprErr.fromExprErr(error)));
        return new JsonValueArray(out);
    }

    public TList<ExprErr> compileProductCodecErrorsFromValue(JsonValue value) {
        var out = new TList<ExprErr>();
        for (var e : ((JsonValueArray) value).elements())
            out.add(ArtifactExprErrCodec.fromValue(e).toExprErr());
        return out;
    }

    private static JsonValue localMetaToValue(Compiles.LocalMeta meta) {
        return new JsonValueArray(
                TList.of(new JsonValueString(meta.path()), new JsonValueNumberInt(meta.timestampMs())));
    }

    private static Compiles.LocalMeta localMetaFromValue(JsonValue value) {
        var fields = ((JsonValueArray) value).elements();
        return new Compiles.LocalMeta(
                ((JsonValueString) fields.get(0)).value(), ((JsonValueNumberInt) fields.get(1)).value());
    }

    public JsonValue compileProductCodecToValue(Compiles.CompileProduct product) {
        var obj = new TOrderedMap<String, JsonValue>();
        obj.put("res", compileProductCodecResToValue(product.res()));
        if (product.local().optIsSome())
            obj.put("local", localMetaToValue(product.local().optUnwrap()));
        var deps = new TList<JsonValue>();
        for (var dep : product.deps()) {
            deps.add(new JsonValueArray(TList.of(
                    new JsonValueNumberInt(dep.compileConfig().value()),
                    new JsonValueNumberInt(dep.source().value()))));
        }
        obj.put("deps", new JsonValueArray(deps));
        var fetches = new TList<JsonValue>();
        for (var fetch : product.fetches()) fetches.add(new JsonValueString(fetch.remoteOriginKey()));
        obj.put("fetches", new JsonValueArray(fetches));
        var localData = new TList<JsonValue>();
        for (var data : product.localData()) localData.add(localMetaToValue(data));
        obj.put("local_data", new JsonValueArray(localData));
        obj.put("binds", compileProductCodecBindsToValue(product.binds()));
        var sites = new TOrderedMap<String, JsonValue>();
        sites.put("statements", compileProductCodecSitesToValue(product.sites().statements()));
        sites.put("functions", compileProductCodecSitesToValue(product.sites().functions()));
        sites.put("bodies", compileProductCodecSitesToValue(product.sites().bodies()));
        sites.put(
                "interface_methods",
                compileProductCodecSitesToValue(product.sites().interfaceMethods()));
        sites.put("root_calls", compileProductCodecSitesToValue(product.sites().rootCalls()));
        sites.put("calls", compileProductCodecCallsToValue(product.sites().calls()));
        sites.put("interrupted", compileProductCodecSitesToValue(product.sites().interrupted()));
        obj.put("sites", new JsonValueObject(sites));
        obj.put("trace", traceCodec.compileTraceCodecToValue(product.trace()));
        return new JsonValueObject(obj);
    }

    public Compiles.CompileProduct compileProductCodecFromValue(JsonValue value) {
        var obj = (JsonValueObject) value;
        var res = compileProductCodecResFromValue(obj.get("res").optUnwrap());
        var local = obj.get("local").optMap(CompileProductCodec::localMetaFromValue);
        var deps = new TList<CompileId>();
        for (var dep : ((JsonValueArray) obj.get("deps").optUnwrap()).elements()) {
            var fields = ((JsonValueArray) dep).elements();
            deps.add(new CompileId(
                    new CompileConfigId(((JsonValueNumberInt) fields.get(0)).value()),
                    new SourceId(((JsonValueNumberInt) fields.get(1)).value())));
        }
        var fetches = new TList<RemoteOrigin>();
        for (var fetch : ((JsonValueArray) obj.get("fetches").optUnwrap()).elements()) {
            fetches.add(MustCast.mustCast(
                            SourceSpecAbsolute.Remote.class,
                            SourceSpecAbsolute.sourceSpecAbsoluteParseKey(
                                    "remote:" + ((JsonValueString) fetch).value() + "!"))
                    .origin());
        }
        var localData = new TList<Compiles.LocalMeta>();
        for (var data : ((JsonValueArray) obj.get("local_data").optUnwrap()).elements()) {
            localData.add(localMetaFromValue(data));
        }
        var binds = compileProductCodecBindsFromValue(obj.get("binds").optUnwrap());
        var sites = (JsonValueObject) obj.get("sites").optUnwrap();
        var records = new SiteRecords(
                compileProductCodecSitesFromValue(sites.get("statements").optUnwrap()),
                compileProductCodecSitesFromValue(sites.get("functions").optUnwrap()),
                compileProductCodecSitesFromValue(sites.get("bodies").optUnwrap()),
                compileProductCodecSitesFromValue(sites.get("interface_methods").optUnwrap()),
                compileProductCodecSitesFromValue(sites.get("root_calls").optUnwrap()),
                compileProductCodecCallsFromValue(sites.get("calls").optUnwrap()),
                compileProductCodecSitesFromValue(sites.get("interrupted").optUnwrap()));
        var trace = traceCodec.compileTraceCodecFromValue(obj.get("trace").optUnwrap());
        return new Compiles.CompileProduct(res, local, deps, fetches, localData, binds, records, trace);
    }

    public JsonValue compileProductCodecBindsToValue(TMap<BindSite, BindUse> binds) {
        var out = new TList<JsonValue>();
        for (var bind : binds.entrySet()) {
            var use = bind.getValue();
            out.add(new JsonValueArray(TList.of(
                    new JsonValueNumberInt(bind.getKey().source().value()),
                    new JsonValueNumberInt(bind.getKey().expr()),
                    new JsonValueNumberInt((use.evaluated() ? BIND_EVALUATED : 0)
                            | (use.read() ? BIND_READ : 0)
                            | (use.dropped() ? BIND_DROPPED : 0)))));
        }
        return new JsonValueArray(out);
    }

    public TMap<BindSite, BindUse> compileProductCodecBindsFromValue(JsonValue value) {
        var out = new TMap<BindSite, BindUse>();
        for (var element : ((JsonValueArray) value).elements()) {
            var fields = ((JsonValueArray) element).elements();
            var site = new BindSite(
                    new SourceId(((JsonValueNumberInt) fields.get(0)).value()),
                    ((JsonValueNumberInt) fields.get(1)).value());
            var flags = ((JsonValueNumberInt) fields.get(2)).value();
            out.put(
                    site,
                    new BindUse((flags & BIND_EVALUATED) != 0, (flags & BIND_READ) != 0, (flags & BIND_DROPPED) != 0));
        }
        return out;
    }

    public JsonValue compileProductCodecSitesToValue(TSet<StatementSite> sites) {
        var bySource = new TMap<SourceId, TList<Long>>();
        for (var site : sites) {
            bySource.computeIfAbsentT(site.source(), k -> new TList<>()).add(site.expr());
        }
        var out = new TList<JsonValue>();
        for (var group : bySource.entrySet()) {
            var exprs = group.getValue();
            exprs.sort(Long::compare);
            var fields = new TList<JsonValue>(exprs.size() + 1);
            fields.add(new JsonValueNumberInt(group.getKey().value()));
            long previous = 0;
            for (var expr : exprs) {
                fields.add(new JsonValueNumberInt(expr - previous));
                previous = expr;
            }
            out.add(new JsonValueArray(fields));
        }
        return new JsonValueArray(out);
    }

    public TSet<StatementSite> compileProductCodecSitesFromValue(JsonValue value) {
        var out = new TSet<StatementSite>();
        for (var element : ((JsonValueArray) value).elements()) {
            var fields = ((JsonValueArray) element).elements();
            var source = new SourceId(((JsonValueNumberInt) fields.get(0)).value());
            long expr = 0;
            for (int i = 1; i < fields.size(); i++) {
                expr += ((JsonValueNumberInt) fields.get(i)).value();
                out.add(new StatementSite(source, expr));
            }
        }
        return out;
    }

    public JsonValue compileProductCodecCallsToValue(TSet<CallEdge> calls) {
        var out = new TList<JsonValue>();
        for (var call : calls) {
            out.add(new JsonValueArray(TList.of(
                    new JsonValueNumberInt(call.from().source().value()),
                    new JsonValueNumberInt(call.from().expr()),
                    new JsonValueNumberInt(call.to().source().value()),
                    new JsonValueNumberInt(call.to().expr()))));
        }
        return new JsonValueArray(out);
    }

    public TSet<CallEdge> compileProductCodecCallsFromValue(JsonValue value) {
        var out = new TSet<CallEdge>();
        for (var element : ((JsonValueArray) value).elements()) {
            var fields = ((JsonValueArray) element).elements();
            out.add(new CallEdge(
                    new StatementSite(
                            new SourceId(((JsonValueNumberInt) fields.get(0)).value()),
                            ((JsonValueNumberInt) fields.get(1)).value()),
                    new StatementSite(
                            new SourceId(((JsonValueNumberInt) fields.get(2)).value()),
                            ((JsonValueNumberInt) fields.get(3)).value())));
        }
        return out;
    }
}
