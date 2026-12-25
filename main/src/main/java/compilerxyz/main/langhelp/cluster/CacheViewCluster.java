package compilerxyz.main.langhelp.cluster;

import compilerxyz.main.artifact.ArtifactBody;
import compilerxyz.main.artifact.ArtifactIdSource;
import compilerxyz.main.cluster.Request;
import compilerxyz.main.cluster.RequestViewCollect;
import compilerxyz.main.cluster.RequestViewCompile;
import compilerxyz.main.cluster.RequestViewDependencies;
import compilerxyz.main.cluster.RequestViewInvalidate;
import compilerxyz.main.cluster.RequestViewInvalidateData;
import compilerxyz.main.cluster.RequestViewPrepare;
import compilerxyz.main.cluster.RequestViewRootForget;
import compilerxyz.main.cluster.RequestViewRootForgetData;
import compilerxyz.main.cluster.RequestViewSourceId;
import compilerxyz.main.cluster.RequestViewSourceIdData;
import compilerxyz.main.cluster.RequestViewSourceSpec;
import compilerxyz.main.cluster.RequestViewSourceSpecData;
import compilerxyz.main.cluster.RequestViewSourceText;
import compilerxyz.main.cluster.RequestViewSourceTextData;
import compilerxyz.main.cluster.RequestViewTrace;
import compilerxyz.main.cluster.RequestViewTraceUnits;
import compilerxyz.main.cluster.RequestViewUnitsOf;
import compilerxyz.main.cluster.RequestViewUnitsOfData;
import compilerxyz.main.cluster.RequestViewUniverseFacts;
import compilerxyz.main.cluster.RequestViewUniverseFactsData;
import compilerxyz.main.cluster.Response;
import compilerxyz.main.cluster.ResponseCollected;
import compilerxyz.main.cluster.ResponseCompileIds;
import compilerxyz.main.cluster.ResponseCompileRes;
import compilerxyz.main.cluster.ResponseFailed;
import compilerxyz.main.cluster.ResponseOk;
import compilerxyz.main.cluster.ResponseSourceId;
import compilerxyz.main.cluster.ResponseSourceIds;
import compilerxyz.main.cluster.ResponseSourceSpec;
import compilerxyz.main.cluster.ResponseSourceText;
import compilerxyz.main.cluster.ResponseTrace;
import compilerxyz.main.cluster.ResponseUniverseFacts;
import compilerxyz.main.eval.CompileId;
import compilerxyz.main.eval.CompileRes;
import compilerxyz.main.eval.CompileTraceCodec;
import compilerxyz.main.eval.SourceId;
import compilerxyz.main.eval.TraceEntry;
import compilerxyz.main.langhelp.CacheView;
import compilerxyz.main.langhelp.ImportCredentials;
import compilerxyz.main.langhelp.cache.CacheReal;
import compilerxyz.main.langhelp.cache.CompileProductCodec;
import compilerxyz.main.langhelp.cache.UniverseFactsCodec;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import java.util.ArrayList;

public final class CacheViewCluster implements CacheView {
    private final ClusterClient client;
    private final ImportCredentials importCredentials;
    private final CompileProductCodec product = new CompileProductCodec();
    private final CompileTraceCodec trace = new CompileTraceCodec();
    private final UniverseFactsCodec facts = new UniverseFactsCodec();

    public CacheViewCluster(ClusterClient client, ImportCredentials importCredentials) {
        this.client = client;
        this.importCredentials = importCredentials;
    }

    private Response ask(Request request) {
        var response = client.clientRequest(request);
        return switch (response) {
            case ResponseFailed responseVariant ->
                throw new IllegalStateException("the control node failed a request: "
                        + responseVariant.value().message());
            default -> response;
        };
    }

    private static IllegalStateException unexpected(String what, Response response) {
        return new IllegalStateException("unexpected answer to " + what + ": " + response);
    }

    private static TList<CompileId> compileIds(Response response, String what) {
        return switch (response) {
            case ResponseCompileIds responseVariant -> {
                var out = new TList<CompileId>();
                for (var id : responseVariant.value().compiles()) out.add(ClusterCodec.compileIdIn(id));
                yield out;
            }
            default -> throw unexpected(what, response);
        };
    }

    @Override
    public Opt<ArtifactBody> artifactsGet(ArtifactIdSource id) {
        return client.artifactsGet(id);
    }

    @Override
    public void artifactsSet(ArtifactIdSource id, ArtifactBody body) {
        client.artifactsSet(id, body);
    }

    @Override
    public TList<CompileId> cacheViewUnitsOf(SourceId source) {
        return compileIds(ask(new RequestViewUnitsOf(new RequestViewUnitsOfData(source.value()))), "view_units_of");
    }

    @Override
    public Opt<CompileRes> cacheViewCompile(CompileId id) {
        var response = ask(new RequestViewCompile(ClusterCodec.compileIdOut(id)));
        return switch (response) {
            case ResponseCompileRes responseVariant ->
                responseVariant.value().res().isPresent()
                        ? Opt.some(product.compileProductCodecResFromValue(ClusterJson.fromNode(
                                responseVariant.value().res().get())))
                        : Opt.none();
            default -> throw unexpected("view_compile", response);
        };
    }

    @Override
    public Opt<TList<TraceEntry>> cacheViewTrace(CompileId id) {
        var response = ask(new RequestViewTrace(ClusterCodec.compileIdOut(id)));
        return switch (response) {
            case ResponseTrace responseVariant ->
                responseVariant.value().entries().isPresent()
                        ? Opt.some(trace.compileTraceCodecFromValue(ClusterJson.fromNode(
                                responseVariant.value().entries().get())))
                        : Opt.none();
            default -> throw unexpected("view_trace", response);
        };
    }

    @Override
    public TList<CompileId> cacheViewTraceUnits() {
        return compileIds(ask(new RequestViewTraceUnits()), "view_trace_units");
    }

    @Override
    public TList<CompileId> cacheViewDependencies(CompileId id) {
        return compileIds(ask(new RequestViewDependencies(ClusterCodec.compileIdOut(id))), "view_dependencies");
    }

    @Override
    public SourceId cacheViewSourceId(SourceSpecAbsolute spec) {
        var response = ask(new RequestViewSourceId(new RequestViewSourceIdData(spec.sourceSpecAbsoluteSpecKey())));
        return switch (response) {
            case ResponseSourceId responseVariant ->
                new SourceId(responseVariant.value().id());
            default -> throw unexpected("view_source_id", response);
        };
    }

    @Override
    public Opt<SourceSpecAbsolute> cacheViewSourceSpec(SourceId id) {
        var response = ask(new RequestViewSourceSpec(new RequestViewSourceSpecData(id.value())));
        return switch (response) {
            case ResponseSourceSpec responseVariant ->
                responseVariant.value().specKey().isPresent()
                        ? Opt.some(SourceSpecAbsolute.sourceSpecAbsoluteParseKey(
                                responseVariant.value().specKey().get()))
                        : Opt.none();
            default -> throw unexpected("view_source_spec", response);
        };
    }

    @Override
    public Result<String, String> cacheViewSourceText(SourceSpecAbsolute spec) {
        var response = client.clientRequest(
                new RequestViewSourceText(new RequestViewSourceTextData(spec.sourceSpecAbsoluteSpecKey())));
        return switch (response) {
            case ResponseSourceText responseVariant ->
                Result.ok(responseVariant.value().text());
            case ResponseFailed responseVariant ->
                Result.err(responseVariant.value().message());
            default -> throw unexpected("view_source_text", response);
        };
    }

    @Override
    public TList<SourceId> cacheViewInvalidatePaths(TList<String> paths) {
        var list = new ArrayList<String>();
        for (var path : paths) list.add(path);
        var response = ask(new RequestViewInvalidate(new RequestViewInvalidateData(list)));
        return switch (response) {
            case ResponseSourceIds responseVariant -> {
                var out = new TList<SourceId>();
                for (var id : responseVariant.value().sources()) out.add(new SourceId(id));
                yield out;
            }
            default -> throw unexpected("view_invalidate", response);
        };
    }

    @Override
    public void cacheViewPrepare() {
        var response = ask(new RequestViewPrepare());
        switch (response) {
            case ResponseOk responseVariant -> {}
            default -> throw unexpected("view_prepare", response);
        }
    }

    @Override
    public Result<CompileId, String> cacheViewCompileRoot(String path) {
        return switch (client.clientBuildKept(path, importCredentials)) {
            case Result.Ok<ClusterClient.Built, String> result ->
                Result.ok(result.value().root());
            case Result.Err<ClusterClient.Built, String> result -> Result.err(result.error());
        };
    }

    @Override
    public void cacheViewRootForget(String path) {
        var response = ask(new RequestViewRootForget(new RequestViewRootForgetData(path)));
        switch (response) {
            case ResponseOk responseVariant -> {}
            default -> throw unexpected("view_root_forget", response);
        }
    }

    @Override
    public Result<CacheReal.UniverseFacts, String> cacheViewUniverseFacts(String universe) {
        var response = client.clientRequest(new RequestViewUniverseFacts(new RequestViewUniverseFactsData(universe)));
        return switch (response) {
            case ResponseUniverseFacts responseVariant ->
                Result.ok(facts.universeFactsCodecFromValue(
                        ClusterJson.fromNode(responseVariant.value().facts())));
            case ResponseFailed responseVariant ->
                Result.err(responseVariant.value().message());
            default -> throw unexpected("view_universe_facts", response);
        };
    }

    @Override
    public CacheReal.CacheCollected cacheViewCollect() {
        var response = ask(new RequestViewCollect());
        return switch (response) {
            case ResponseCollected responseVariant ->
                new CacheReal.CacheCollected(
                        responseVariant.value().compiles(),
                        responseVariant.value().fetches());
            default -> throw unexpected("view_collect", response);
        };
    }
}
