package compilerxyz.main.langhelp.serve;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.ArtifactBody;
import compilerxyz.main.artifact.ArtifactBodyExporter;
import compilerxyz.main.artifact.ExporterRoot;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.eval.builtin.ArtifactApp;
import compilerxyz.main.eval.builtin.ArtifactDir;
import compilerxyz.main.eval.value.array.ArtifactArrayValue;
import compilerxyz.main.eval.value.composite.ArtifactCompositeData;
import compilerxyz.main.eval.value.object.ArtifactValueObjectConst;
import compilerxyz.main.eval.value.record.ArtifactRecordType;
import compilerxyz.main.eval.value.source_object.ArtifactDataDefSetObject;
import compilerxyz.main.eval.value.value_source_object.ValueSourceObjectConst.ArtifactValueSourceObject;
import compilerxyz.main.gen.codec.ArtifactAppCodec;
import compilerxyz.main.gen.codec.ArtifactArrayValueCodec;
import compilerxyz.main.gen.codec.ArtifactCompositeDataCodec;
import compilerxyz.main.gen.codec.ArtifactDataDefSetObjectCodec;
import compilerxyz.main.gen.codec.ArtifactDirCodec;
import compilerxyz.main.gen.codec.ArtifactRecordTypeCodec;
import compilerxyz.main.gen.codec.ArtifactValueObjectConstCodec;
import compilerxyz.main.gen.codec.ValueSourceObjectConstArtifactValueSourceObjectCodec;
import compilerxyz.main.langhelp.ArtifactResolve;
import compilerxyz.main.langhelp.cache.CacheReal;
import compilerxyz.main.langserver.Export;
import compilerxyz.main.langserver.Source;
import compilerxyz.main.safejson.JsonValueNumberFloat;
import compilerxyz.main.safejson.JsonValueNumberInt;
import compilerxyz.main.safejson.JsonValueString;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Optional;
import java.util.function.Supplier;

public final class ServeExport {
    private ServeExport() {}

    private record Resolved(ArtifactBody body, String exporter) {}

    private static Result<Resolved, String> resolve(CacheReal cache, Artifact artifact) {
        ArtifactBody body;
        switch (ArtifactResolve.artifactResolveBody(cache, artifact)) {
            case Result.Ok<ArtifactBody, String> result -> body = result.value();
            case Result.Err<ArtifactBody, String> result -> {
                return Result.err(result.error());
            }
        }
        return switch (body.exporter()) {
            case ArtifactBodyExporter.SourceRef ignored -> Result.ok(new Resolved(body, "source_ref"));
            case ArtifactBodyExporter.Root ignored ->
                Result.ok(new Resolved(body, ExporterRoot.ROOT.exporterRootTag()));
            case ArtifactBodyExporter.Body ignored ->
                switch (ArtifactResolve.artifactResolveExporter(body)) {
                    case Result.Ok<ExporterRoot, String> result ->
                        Result.ok(new Resolved(body, result.value().exporterRootTag()));
                    case Result.Err<ExporterRoot, String> result -> Result.err(result.error());
                };
        };
    }

    private static <T> Result<T, String> decode(String what, Supplier<T> decode) {
        try {
            return Result.ok(decode.get());
        } catch (RuntimeException e) {
            return Result.err(what + " is malformed: " + e.getMessage());
        }
    }

    private static Opt<Artifact> unwrap(Resolved resolved) {
        var tag = resolved.exporter();
        if (tag.equals(ExporterRoot.OBJECT_CONST.exporterRootTag())) {
            return switch (decode(
                    "const value",
                    () -> ArtifactValueObjectConstCodec.fromValue(
                            resolved.body().data()))) {
                case Result.Ok<ArtifactValueObjectConst, String> result ->
                    Opt.some(result.value().data());
                case Result.Err<ArtifactValueObjectConst, String> result -> Opt.none();
            };
        }
        if (tag.equals(ExporterRoot.SOURCE_OBJECT_VALUE_CONST.exporterRootTag())) {
            return switch (decode(
                    "source object instance",
                    () -> ValueSourceObjectConstArtifactValueSourceObjectCodec.fromValue(
                            resolved.body().data()))) {
                case Result.Ok<ArtifactValueSourceObject, String> result ->
                    Opt.some(result.value().underlying());
                case Result.Err<ArtifactValueSourceObject, String> result -> Opt.none();
            };
        }
        return Opt.none();
    }

    public static Opt<Export> exportDescribe(CacheReal cache, Artifact artifact) {
        var current = artifact;
        while (true) {
            Resolved resolved;
            switch (resolve(cache, current)) {
                case Result.Ok<Resolved, String> result -> resolved = result.value();
                case Result.Err<Resolved, String> result -> {
                    return Opt.none();
                }
            }
            var tag = resolved.exporter();
            if (tag.equals(ExporterRoot.OBJECT_CONST.exporterRootTag())) {
                var inner = unwrap(resolved);
                if (inner.optIsNone()) return Opt.some(new Export(tag, Optional.empty(), Optional.empty()));
                current = inner.optUnwrap();
                continue;
            }
            if (!tag.equals(ExporterRoot.SOURCE_OBJECT_VALUE_CONST.exporterRootTag())) {
                return Opt.some(new Export(tag, Optional.empty(), Optional.empty()));
            }
            ArtifactValueSourceObject instance;
            switch (decode(
                    "source object instance",
                    () -> ValueSourceObjectConstArtifactValueSourceObjectCodec.fromValue(
                            resolved.body().data()))) {
                case Result.Ok<ArtifactValueSourceObject, String> result -> instance = result.value();
                case Result.Err<ArtifactValueSourceObject, String> result -> {
                    return Opt.some(new Export(tag, Optional.empty(), Optional.empty()));
                }
            }
            ArtifactBody typeBody;
            switch (ArtifactResolve.artifactResolveBody(cache, instance.typeArtifact())) {
                case Result.Ok<ArtifactBody, String> result -> typeBody = result.value();
                case Result.Err<ArtifactBody, String> result -> {
                    return Opt.some(new Export(tag, Optional.empty(), Optional.empty()));
                }
            }
            ArtifactDataDefSetObject type;
            switch (decode("source object type", () -> ArtifactDataDefSetObjectCodec.fromValue(typeBody.data()))) {
                case Result.Ok<ArtifactDataDefSetObject, String> result -> type = result.value();
                case Result.Err<ArtifactDataDefSetObject, String> result -> {
                    return Opt.some(new Export(tag, Optional.empty(), Optional.empty()));
                }
            }
            Opt<Source> typeSource = switch (type.identity()) {
                case Unique.Builtin unique -> Opt.none();
                case Unique.Source unique ->
                    cache.sourcesSpecOf(unique.compileId().source()).optMap(ServeCompiler::source);
            };
            var typeName = type.name();
            return Opt.some(new Export(
                    tag,
                    typeName.optIsSome() ? Optional.of(typeName.optUnwrap()) : Optional.empty(),
                    typeSource.optIsSome() ? Optional.of(typeSource.optUnwrap()) : Optional.empty()));
        }
    }

    public static Result<byte[], String> exportRead(CacheReal cache, Artifact artifact, TList<String> path) {
        var current = artifact;
        var remaining = 0;
        while (true) {
            Resolved resolved;
            switch (resolve(cache, current)) {
                case Result.Ok<Resolved, String> result -> resolved = result.value();
                case Result.Err<Resolved, String> result -> {
                    return Result.err(result.error());
                }
            }
            var tag = resolved.exporter();
            var inner = unwrap(resolved);
            if (inner.optIsSome()) {
                current = inner.optUnwrap();
                continue;
            }
            var at = new StringBuilder("/");
            for (int i = 0; i < remaining; i++) {
                if (i > 0) at.append("/");
                at.append(path.get(i));
            }
            if (remaining < path.size()) {
                var segment = path.get(remaining);
                remaining += 1;
                if (tag.equals(ExporterRoot.COMPOSITE_DATA.exporterRootTag())) {
                    ArtifactCompositeData composite;
                    switch (decode(
                            "composite data",
                            () -> ArtifactCompositeDataCodec.fromValue(
                                    resolved.body().data()))) {
                        case Result.Ok<ArtifactCompositeData, String> result -> composite = result.value();
                        case Result.Err<ArtifactCompositeData, String> result -> {
                            return Result.err(result.error());
                        }
                    }
                    ConstKey key = segment.matches("[0-9]+")
                            ? new ConstKey.Int(new BigInteger(segment))
                            : new ConstKey.Str(segment);
                    var slot = composite.slots().getOpt(key);
                    if (slot.optIsNone()) return Result.err("the value at " + at + " has no part " + segment);
                    current = slot.optUnwrap();
                    continue;
                }
                if (tag.equals(ExporterRoot.RECORD.exporterRootTag())) {
                    ArtifactRecordType record;
                    switch (decode(
                            "record",
                            () -> ArtifactRecordTypeCodec.fromValue(
                                    resolved.body().data()))) {
                        case Result.Ok<ArtifactRecordType, String> result -> record = result.value();
                        case Result.Err<ArtifactRecordType, String> result -> {
                            return Result.err(result.error());
                        }
                    }
                    var field = record.fields().getOpt(new ConstKey.Str(segment));
                    if (field.optIsNone()) return Result.err("the record at " + at + " has no field " + segment);
                    current = field.optUnwrap().artifact();
                    continue;
                }
                if (tag.equals(ExporterRoot.DIR.exporterRootTag())) {
                    if (remaining != path.size()) {
                        return Result.err("the dir at " + at + " is reached by " + segment + ", which cannot be a dir");
                    }
                    ArtifactDir dir;
                    switch (decode(
                            "dir",
                            () -> ArtifactDirCodec.fromValue(resolved.body().data()))) {
                        case Result.Ok<ArtifactDir, String> result -> dir = result.value();
                        case Result.Err<ArtifactDir, String> result -> {
                            return Result.err(result.error());
                        }
                    }
                    for (var entry : dir.entries()) {
                        if (entry.path().equals(segment)) {
                            return Result.ok(Base64.getDecoder().decode(entry.bytesBase64()));
                        }
                    }
                    return Result.err("the dir at " + at + " has no entry " + segment);
                }
                return Result.err("the export at " + at + " is " + tag + ", which has no " + segment);
            }
            if (tag.equals(ExporterRoot.APP.exporterRootTag())) {
                return switch (decode(
                        "app", () -> ArtifactAppCodec.fromValue(resolved.body().data()))) {
                    case Result.Ok<ArtifactApp, String> result ->
                        Result.ok(Base64.getDecoder().decode(result.value().bytesBase64()));
                    case Result.Err<ArtifactApp, String> result -> Result.err(result.error());
                };
            }
            if (tag.equals(ExporterRoot.STRING_CONST.exporterRootTag())) {
                return switch (resolved.body().data()) {
                    case JsonValueString s -> Result.ok(s.value().getBytes(StandardCharsets.UTF_8));
                    default -> Result.err("the string at " + at + " is malformed");
                };
            }
            if (tag.equals(ExporterRoot.ARRAY_CONST.exporterRootTag())) {
                ArtifactArrayValue array;
                switch (decode(
                        "array",
                        () -> ArtifactArrayValueCodec.fromValue(resolved.body().data()))) {
                    case Result.Ok<ArtifactArrayValue, String> result -> array = result.value();
                    case Result.Err<ArtifactArrayValue, String> result -> {
                        return Result.err(result.error());
                    }
                }
                var out = new byte[array.elements().size()];
                for (int i = 0; i < out.length; i++) {
                    Resolved element;
                    switch (resolve(cache, array.elements().get(i))) {
                        case Result.Ok<Resolved, String> result -> element = result.value();
                        case Result.Err<Resolved, String> result -> {
                            return Result.err(result.error());
                        }
                    }
                    var elementTag = element.exporter();
                    if (!elementTag.equals(ExporterRoot.BYTE_CONST.exporterRootTag())
                            && !elementTag.equals(ExporterRoot.UBYTE_CONST.exporterRootTag())) {
                        return Result.err("the array at " + at + " holds " + elementTag + ", not bytes");
                    }
                    switch (element.body().data()) {
                        case JsonValueNumberInt n -> out[i] = (byte) n.value();
                        case JsonValueNumberFloat n -> out[i] = (byte) (long) n.value();
                        default -> {
                            return Result.err("the byte array at " + at + " is malformed");
                        }
                    }
                }
                return Result.ok(out);
            }
            return Result.err("the export at " + at + " is " + tag + ", which has no bytes");
        }
    }
}
