package compilerxyz.main.langhelp;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.ArtifactBody;
import compilerxyz.main.artifact.ArtifactBodyExporter;
import compilerxyz.main.artifact.Artifacts;
import compilerxyz.main.artifact.ExporterRoot;
import compilerxyz.main.eval.builtin.App;
import compilerxyz.main.eval.builtin.Dir;
import compilerxyz.main.eval.value.object.ArtifactValueObjectConst;
import compilerxyz.main.gen.codec.ArtifactAppCodec;
import compilerxyz.main.gen.codec.ArtifactDirCodec;
import compilerxyz.main.gen.codec.ArtifactValueObjectConstCodec;
import compilerxyz.main.safejson.JsonValueString;
import compilerxyz.prelude.util.Result;

public final class ArtifactResolve {
    private ArtifactResolve() {}

    public static Result<ArtifactBody, String> artifactResolveBody(Artifacts artifacts, Artifact artifact) {
        return switch (artifact) {
            case Artifact.Inline artifactVariant -> Result.ok(artifactVariant.body());
            case Artifact.Ref artifactVariant -> {
                var got = artifacts.artifactsGet(artifactVariant.id());
                yield got.optIsSome()
                        ? Result.ok(got.optUnwrap())
                        : Result.err("Unknown artifact: " + artifactVariant.id());
            }
        };
    }

    public static Result<ExporterRoot, String> artifactResolveExporter(ArtifactBody body) {
        return switch (body.exporter()) {
            case ArtifactBodyExporter.Root artifactBodyExporter -> Result.ok(ExporterRoot.ROOT);
            case ArtifactBodyExporter.SourceRef artifactBodyExporter ->
                Result.err("artifact exported by a source exporter");
            case ArtifactBodyExporter.Body artifactBodyExporter -> {
                String tagValue;
                switch (artifactBodyExporter.inner().data()) {
                    case JsonValueString tag -> tagValue = tag.value();
                    default -> {
                        yield Result.err("artifact exporter tag is not a string");
                    }
                }
                var found = ExporterRoot.fromTag(tagValue);
                if (found.optIsNone()) yield Result.err("unknown artifact exporter tag " + tagValue);
                yield Result.ok(found.optUnwrap());
            }
        };
    }

    private static Result<ArtifactBody, String> artifactResolveMarker(
            Artifacts artifacts, Artifact artifact, ExporterRoot marker, String what) {
        ArtifactBody outer;
        switch (artifactResolveBody(artifacts, artifact)) {
            case Result.Ok<ArtifactBody, String> result -> outer = result.value();
            case Result.Err<ArtifactBody, String> result -> {
                return Result.err(result.error());
            }
        }
        ExporterRoot outerExporter;
        switch (artifactResolveExporter(outer)) {
            case Result.Ok<ExporterRoot, String> result -> outerExporter = result.value();
            case Result.Err<ExporterRoot, String> result -> {
                return Result.err(result.error());
            }
        }
        if (outerExporter != ExporterRoot.OBJECT_CONST) {
            return Result.err("root export is not " + what + " (exporter " + outerExporter + ")");
        }
        ArtifactValueObjectConst object;
        try {
            object = ArtifactValueObjectConstCodec.fromValue(outer.data());
        } catch (RuntimeException e) {
            return Result.err("root export object is malformed: " + e.getMessage());
        }
        ArtifactBody data;
        switch (artifactResolveBody(artifacts, object.data())) {
            case Result.Ok<ArtifactBody, String> result -> data = result.value();
            case Result.Err<ArtifactBody, String> result -> {
                return Result.err(result.error());
            }
        }
        ExporterRoot dataExporter;
        switch (artifactResolveExporter(data)) {
            case Result.Ok<ExporterRoot, String> result -> dataExporter = result.value();
            case Result.Err<ExporterRoot, String> result -> {
                return Result.err(result.error());
            }
        }
        if (dataExporter != marker) {
            return Result.err("root export is not " + what + " (object exporter " + dataExporter + ")");
        }
        return Result.ok(data);
    }

    public static Result<App, String> artifactResolveApp(Artifacts artifacts, Artifact artifact) {
        ArtifactBody data;
        switch (artifactResolveMarker(artifacts, artifact, ExporterRoot.APP, "an app")) {
            case Result.Ok<ArtifactBody, String> result -> data = result.value();
            case Result.Err<ArtifactBody, String> result -> {
                return Result.err(result.error());
            }
        }
        try {
            return Result.ok(App.fromArtifactApp(ArtifactAppCodec.fromValue(data.data())));
        } catch (RuntimeException e) {
            return Result.err("root export app is malformed: " + e.getMessage());
        }
    }

    public static Result<Dir, String> artifactResolveDir(Artifacts artifacts, Artifact artifact) {
        ArtifactBody data;
        switch (artifactResolveMarker(artifacts, artifact, ExporterRoot.DIR, "a dir")) {
            case Result.Ok<ArtifactBody, String> result -> data = result.value();
            case Result.Err<ArtifactBody, String> result -> {
                return Result.err(result.error());
            }
        }
        try {
            return Result.ok(Dir.fromArtifactDir(ArtifactDirCodec.fromValue(data.data())));
        } catch (RuntimeException e) {
            return Result.err("root export dir is malformed: " + e.getMessage());
        }
    }
}
