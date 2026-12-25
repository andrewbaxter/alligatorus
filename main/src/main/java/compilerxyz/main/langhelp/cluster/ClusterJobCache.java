package compilerxyz.main.langhelp.cluster;

import compilerxyz.main.artifact.ArtifactBody;
import compilerxyz.main.artifact.ArtifactIdSource;
import compilerxyz.main.artifact.ArtifactJson;
import compilerxyz.main.artifact.Artifacts;
import compilerxyz.main.cluster.CompileGotCached;
import compilerxyz.main.cluster.CompileGotCompute;
import compilerxyz.main.cluster.CompileGotWait;
import compilerxyz.main.cluster.Request;
import compilerxyz.main.cluster.RequestArtifactGet;
import compilerxyz.main.cluster.RequestArtifactGetData;
import compilerxyz.main.cluster.RequestArtifactSet;
import compilerxyz.main.cluster.RequestArtifactSetData;
import compilerxyz.main.cluster.RequestCompileErrors;
import compilerxyz.main.cluster.RequestCompileErrorsData;
import compilerxyz.main.cluster.RequestCompileGet;
import compilerxyz.main.cluster.RequestCompileGetData;
import compilerxyz.main.cluster.RequestCompilePut;
import compilerxyz.main.cluster.RequestCompilePutData;
import compilerxyz.main.cluster.RequestConfigIntern;
import compilerxyz.main.cluster.RequestConfigInternData;
import compilerxyz.main.cluster.RequestSourceData;
import compilerxyz.main.cluster.RequestSourceDataData;
import compilerxyz.main.cluster.RequestSourceGet;
import compilerxyz.main.cluster.RequestSourceGetData;
import compilerxyz.main.cluster.RequestSourceLocalMeta;
import compilerxyz.main.cluster.RequestSourceLocalMetaData;
import compilerxyz.main.cluster.Response;
import compilerxyz.main.cluster.ResponseArtifactGet;
import compilerxyz.main.cluster.ResponseCompileErrors;
import compilerxyz.main.cluster.ResponseCompileGet;
import compilerxyz.main.cluster.ResponseCompilePut;
import compilerxyz.main.cluster.ResponseConfigIntern;
import compilerxyz.main.cluster.ResponseFailed;
import compilerxyz.main.cluster.ResponseOk;
import compilerxyz.main.cluster.ResponseSourceData;
import compilerxyz.main.cluster.ResponseSourceGet;
import compilerxyz.main.cluster.ResponseSourceLocalMeta;
import compilerxyz.main.cluster.SourceDataGotFailed;
import compilerxyz.main.cluster.SourceDataGotOk;
import compilerxyz.main.cluster.SourceGotBundle;
import compilerxyz.main.cluster.SourceGotFailed;
import compilerxyz.main.cluster.SourceGotModule;
import compilerxyz.main.eval.CompileConfigId;
import compilerxyz.main.eval.CompileId;
import compilerxyz.main.eval.CompileRes;
import compilerxyz.main.eval.ExprErr;
import compilerxyz.main.eval.ImportRequest;
import compilerxyz.main.eval.SourceId;
import compilerxyz.main.gen.codec.SourceModuleCodec;
import compilerxyz.main.langhelp.CompileConfigs;
import compilerxyz.main.langhelp.Compiles;
import compilerxyz.main.langhelp.ParkRequested;
import compilerxyz.main.langhelp.Sources;
import compilerxyz.main.langhelp.cache.CompileProductCodec;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.main.safejson.JsonValueArray;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import java.util.Base64;
import java.util.function.Supplier;

public final class ClusterJobCache implements Sources, Artifacts, Compiles, CompileConfigs {
    private final ClusterConn conn;
    private final long job;
    private final CompileProductCodec codec = new CompileProductCodec();
    private final TMap<ArtifactIdSource, ArtifactBody> artifactMemo = new TMap<>();

    public ClusterJobCache(ClusterConn conn, long job) {
        this.conn = conn;
        this.job = job;
    }

    private Response ask(Request request) {
        var response = conn.connRequest(request);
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

    @Override
    public Result<SourceResolved, String> sourcesGet(ImportRequest request) {
        var response = ask(new RequestSourceGet(new RequestSourceGetData(
                ClusterCodec.headersOut(request.headers()), job, request.spec().sourceSpecAbsoluteSpecKey())));
        return switch (response) {
            case ResponseSourceGet responseVariant ->
                switch (responseVariant.value()) {
                    case SourceGotModule got ->
                        Result.ok(new SourceResolved.Module(
                                new SourceId(got.value().id()),
                                SourceModuleCodec.fromValue(
                                        ClusterJson.fromNode(got.value().module())),
                                got.value().local().isPresent()
                                        ? Opt.some(ClusterCodec.localMetaIn(
                                                got.value().local().get()))
                                        : Opt.none()));
                    case SourceGotBundle got -> Result.ok(new SourceResolved.Bundle(request.spec()));
                    case SourceGotFailed got -> Result.err(got.value().message());
                };
            default -> throw unexpected("source_get", response);
        };
    }

    @Override
    public Result<SourceData, String> sourcesGetData(ImportRequest request) {
        var response = ask(new RequestSourceData(new RequestSourceDataData(
                ClusterCodec.headersOut(request.headers()), job, request.spec().sourceSpecAbsoluteSpecKey())));
        return switch (response) {
            case ResponseSourceData responseVariant ->
                switch (responseVariant.value()) {
                    case SourceDataGotOk got ->
                        Result.ok(new SourceData(
                                Base64.getDecoder().decode(got.value().bytes()),
                                got.value().local().isPresent()
                                        ? Opt.some(ClusterCodec.localMetaIn(
                                                got.value().local().get()))
                                        : Opt.none()));
                    case SourceDataGotFailed got -> Result.err(got.value().message());
                };
            default -> throw unexpected("source_data", response);
        };
    }

    @Override
    public Compiles.LocalMeta sourcesLocalMeta(String path) {
        var response = ask(new RequestSourceLocalMeta(new RequestSourceLocalMetaData(job, path)));
        return switch (response) {
            case ResponseSourceLocalMeta responseVariant -> ClusterCodec.localMetaIn(responseVariant.value());
            default -> throw unexpected("source_local_meta", response);
        };
    }

    @Override
    public Opt<ArtifactBody> artifactsGet(ArtifactIdSource id) {
        synchronized (artifactMemo) {
            var memo = artifactMemo.getOpt(id);
            if (memo.optIsSome()) return memo;
        }
        var response = ask(new RequestArtifactGet(
                new RequestArtifactGetData(ClusterCodec.compileIdOut(id.compileId()), id.index())));
        Opt<ArtifactBody> body = switch (response) {
            case ResponseArtifactGet responseVariant ->
                responseVariant.value().body().isPresent()
                        ? Opt.some(ArtifactJson.decodeArtifactBody(ClusterJson.fromNode(
                                responseVariant.value().body().get())))
                        : Opt.none();
            default -> throw unexpected("artifact_get", response);
        };
        if (body.optIsSome()) {
            synchronized (artifactMemo) {
                artifactMemo.put(id, body.optUnwrap());
            }
        }
        return body;
    }

    @Override
    public void artifactsSet(ArtifactIdSource id, ArtifactBody body) {
        var response = ask(new RequestArtifactSet(new RequestArtifactSetData(
                ClusterJson.toNode(ArtifactJson.encodeArtifactBody(body)),
                ClusterCodec.compileIdOut(id.compileId()),
                id.index(),
                job)));
        switch (response) {
            case ResponseOk responseVariant -> {}
            default -> throw unexpected("artifact_set", response);
        }
        synchronized (artifactMemo) {
            artifactMemo.put(id, body);
        }
    }

    @Override
    public CompileConfigId compileConfigsIntern(CompileConfigId parent, String key, SourceId minting) {
        var response =
                ask(new RequestConfigIntern(new RequestConfigInternData(job, key, minting.value(), parent.value())));
        return switch (response) {
            case ResponseConfigIntern responseVariant ->
                new CompileConfigId(responseVariant.value().id());
            default -> throw unexpected("config_intern", response);
        };
    }

    @Override
    public void compilesPrepare() {}

    @Override
    public CompileRes compilesGetOrCompute(CompileId id, SourceSpecAbsolute spec, Supplier<CompileProduct> compute) {
        var specKey = spec.sourceSpecAbsoluteSpecKey();
        var response =
                ask(new RequestCompileGet(new RequestCompileGetData(ClusterCodec.compileIdOut(id), job, specKey)));
        return switch (response) {
            case ResponseCompileGet responseVariant ->
                switch (responseVariant.value()) {
                    case CompileGotCached got ->
                        codec.compileProductCodecResFromValue(
                                ClusterJson.fromNode(got.value().res()));
                    case CompileGotWait got -> throw new ParkRequested(id);
                    case CompileGotCompute got -> {
                        var product = compute.get();
                        var put = ask(new RequestCompilePut(new RequestCompilePutData(
                                ClusterCodec.compileIdOut(id),
                                job,
                                ClusterJson.toNode(codec.compileProductCodecToValue(product)),
                                specKey)));
                        yield switch (put) {
                            case ResponseCompilePut putVariant ->
                                codec.compileProductCodecResFromValue(
                                        ClusterJson.fromNode(putVariant.value().res()));
                            default -> throw unexpected("compile_put", put);
                        };
                    }
                };
            default -> throw unexpected("compile_get", response);
        };
    }

    @Override
    public TList<ExprErr> compilesErrors(CompileId root) {
        var response =
                ask(new RequestCompileErrors(new RequestCompileErrorsData(job, ClusterCodec.compileIdOut(root))));
        return switch (response) {
            case ResponseCompileErrors responseVariant -> {
                var values = new TList<JsonValue>();
                for (var node : responseVariant.value().errors()) values.add(ClusterJson.fromNode(node));
                yield codec.compileProductCodecErrorsFromValue(new JsonValueArray(values));
            }
            default -> throw unexpected("compile_errors", response);
        };
    }
}
