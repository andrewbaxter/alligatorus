package compilerxyz.main.langhelp.serve;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.ArtifactBody;
import compilerxyz.main.artifact.ArtifactBodyExporter;
import compilerxyz.main.artifact.Artifacts;
import compilerxyz.main.artifact.ExporterRoot;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.eval.builtin.ArtifactApp;
import compilerxyz.main.eval.builtin.ArtifactDir;
import compilerxyz.main.eval.builtin.ArtifactDirHtml;
import compilerxyz.main.eval.value.array.ArtifactArrayValue;
import compilerxyz.main.eval.value.composite.ArtifactCompositeData;
import compilerxyz.main.eval.value.list.ArtifactListValue;
import compilerxyz.main.eval.value.list.TypeListConst;
import compilerxyz.main.eval.value.object.ArtifactValueObjectConst;
import compilerxyz.main.eval.value.option.ArtifactOptionValue;
import compilerxyz.main.eval.value.record.ArtifactRecordType;
import compilerxyz.main.eval.value.source_object.ArtifactDataDefSetObject;
import compilerxyz.main.eval.value.source_union.ArtifactDataSourceUnion;
import compilerxyz.main.eval.value.source_union.ArtifactSourceUnionValue;
import compilerxyz.main.eval.value.value_source_object.ValueSourceObjectConst.ArtifactValueSourceObject;
import compilerxyz.main.gen.codec.ArtifactAppCodec;
import compilerxyz.main.gen.codec.ArtifactArrayValueCodec;
import compilerxyz.main.gen.codec.ArtifactCompositeDataCodec;
import compilerxyz.main.gen.codec.ArtifactDataDefSetObjectCodec;
import compilerxyz.main.gen.codec.ArtifactDataSourceUnionCodec;
import compilerxyz.main.gen.codec.ArtifactDirCodec;
import compilerxyz.main.gen.codec.ArtifactDirHtmlCodec;
import compilerxyz.main.gen.codec.ArtifactOptionValueCodec;
import compilerxyz.main.gen.codec.ArtifactRecordTypeCodec;
import compilerxyz.main.gen.codec.ArtifactSourceUnionValueCodec;
import compilerxyz.main.gen.codec.ArtifactValueObjectConstCodec;
import compilerxyz.main.gen.codec.ValueSourceObjectConstArtifactValueSourceObjectCodec;
import compilerxyz.main.langhelp.ArtifactResolve;
import compilerxyz.main.langhelp.CacheView;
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

    private static Result<Resolved, String> resolve(Artifacts artifacts, Artifact artifact) {
        ArtifactBody body;
        switch (ArtifactResolve.artifactResolveBody(artifacts, artifact)) {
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

    public static Opt<Export> exportDescribe(CacheView cache, Artifact artifact) {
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
                    cache.cacheViewSourceSpec(unique.creation().compileId().source())
                            .optMap(ServeCompiler::source);
            };
            return Opt.some(new Export(
                    tag,
                    type.name().optIsSome() ? Optional.of(type.name().optUnwrap()) : Optional.empty(),
                    typeSource.optIsSome() ? Optional.of(typeSource.optUnwrap()) : Optional.empty()));
        }
    }

    private static String keyText(ConstKey key) {
        return switch (key) {
            case ConstKey.Str k -> k.value();
            case ConstKey.Int k -> k.value().toString();
            case ConstKey.Bool k -> Boolean.toString(k.value());
            case ConstKey.Uniq k -> k.value().toString();
            case ConstKey.Record k -> k.toString();
        };
    }

    private static Result<String, String> unionTag(Artifacts artifacts, ArtifactSourceUnionValue value) {
        Resolved union;
        switch (resolve(artifacts, value.union())) {
            case Result.Ok<Resolved, String> result -> union = result.value();
            case Result.Err<Resolved, String> result -> {
                return Result.err(result.error());
            }
        }
        if (!union.exporter().equals(ExporterRoot.SOURCE_UNION_DYNAMIC.exporterRootTag())) {
            return Result.err("the union value's type is " + union.exporter() + ", not a source union");
        }
        return switch (decode(
                "union",
                () -> ArtifactDataSourceUnionCodec.fromValue(union.body().data()))) {
            case Result.Ok<ArtifactDataSourceUnion, String> result -> {
                var variants = result.value().variants();
                if (value.variantIndex() >= variants.size()) {
                    yield Result.err("the union value's variant " + value.variantIndex() + " isn't in its type");
                }
                yield Result.ok(keyText(variants.get(value.variantIndex()).tag()));
            }
            case Result.Err<ArtifactDataSourceUnion, String> result -> Result.err(result.error());
        };
    }

    private sealed interface Walked {
        record Value(Resolved resolved, String at) implements Walked {}

        record Bytes(byte[] bytes) implements Walked {}
    }

    private static Result<Walked, String> walk(Artifacts artifacts, Artifact artifact, TList<String> path) {
        var current = artifact;
        var remaining = 0;
        while (true) {
            Resolved resolved;
            switch (resolve(artifacts, current)) {
                case Result.Ok<Resolved, String> result -> resolved = result.value();
                case Result.Err<Resolved, String> result -> {
                    return Result.err(result.error());
                }
            }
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
            if (remaining == path.size()) return Result.ok(new Walked.Value(resolved, at.toString()));
            var segment = path.get(remaining);
            remaining += 1;
            var fileBuilder = new StringBuilder(segment);
            for (int i = remaining; i < path.size(); i++)
                fileBuilder.append('/').append(path.get(i));
            var file = fileBuilder.toString();
            var tag = resolved.exporter();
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
                        () -> ArtifactRecordTypeCodec.fromValue(resolved.body().data()))) {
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
            if (tag.equals(ExporterRoot.LIST_CONST.exporterRootTag())) {
                ArtifactListValue list;
                switch (decode(
                        "list",
                        () -> TypeListConst.artifactListValueParse(
                                resolved.body().data()))) {
                    case Result.Ok<ArtifactListValue, String> result -> list = result.value();
                    case Result.Err<ArtifactListValue, String> result -> {
                        return Result.err(result.error());
                    }
                }
                if (!segment.matches("[0-9]+")) return Result.err("the list at " + at + " is indexed by " + segment);
                var index = Long.parseLong(segment);
                var count = list.datas().size() + list.refs().size();
                if (index >= count) {
                    return Result.err("the list at " + at + " has " + count + " elements, not " + segment);
                }
                int ri = 0;
                while (ri < list.refAt().size() && list.refAt().get(ri) < index) ri++;
                if (ri < list.refAt().size() && list.refAt().get(ri) == index) {
                    current = new Artifact.Ref(list.refs().get(ri));
                    continue;
                }
                if (list.exporter().optIsNone()) {
                    return Result.err("the list at " + at + " has inline elements without an exporter");
                }
                ArtifactBodyExporter exporter = switch (list.exporter().optUnwrap()) {
                    case Artifact.Ref listExporter -> new ArtifactBodyExporter.SourceRef(listExporter.id());
                    case Artifact.Inline listExporter ->
                        switch (listExporter.body().data()) {
                            case JsonValueString root
                            when root.value().equals(ExporterRoot.ROOT.tag()) -> new ArtifactBodyExporter.Root();
                            default -> new ArtifactBodyExporter.Body(listExporter.body());
                        };
                };
                current = new Artifact.Inline(new ArtifactBody(list.datas().get((int) index - ri), exporter));
                continue;
            }
            if (tag.equals(ExporterRoot.SOURCE_UNION_VALUE.exporterRootTag())) {
                ArtifactSourceUnionValue union;
                switch (decode(
                        "union value",
                        () -> ArtifactSourceUnionValueCodec.fromValue(
                                resolved.body().data()))) {
                    case Result.Ok<ArtifactSourceUnionValue, String> result -> union = result.value();
                    case Result.Err<ArtifactSourceUnionValue, String> result -> {
                        return Result.err(result.error());
                    }
                }
                switch (unionTag(artifacts, union)) {
                    case Result.Ok<String, String> result -> {
                        if (!segment.equals(result.value())) {
                            return Result.err(
                                    "the union at " + at + " is variant " + result.value() + ", not " + segment);
                        }
                    }
                    case Result.Err<String, String> result -> {
                        return Result.err(result.error());
                    }
                }
                current = union.payload();
                continue;
            }
            if (tag.equals(ExporterRoot.OPTION_CONST.exporterRootTag())) {
                ArtifactOptionValue option;
                switch (decode(
                        "option",
                        () -> ArtifactOptionValueCodec.fromValue(resolved.body().data()))) {
                    case Result.Ok<ArtifactOptionValue, String> result -> option = result.value();
                    case Result.Err<ArtifactOptionValue, String> result -> {
                        return Result.err(result.error());
                    }
                }
                if (!segment.equals("some")) return Result.err("the option at " + at + " has no part " + segment);
                if (option.payload().optIsNone()) return Result.err("the option at " + at + " is none");
                current = option.payload().optUnwrap();
                continue;
            }
            if (tag.equals(ExporterRoot.DIR.exporterRootTag())) {
                ArtifactDir dir;
                switch (decode(
                        "dir", () -> ArtifactDirCodec.fromValue(resolved.body().data()))) {
                    case Result.Ok<ArtifactDir, String> result -> dir = result.value();
                    case Result.Err<ArtifactDir, String> result -> {
                        return Result.err(result.error());
                    }
                }
                for (var entry : dir.entries()) {
                    if (entry.path().equals(file)) {
                        return Result.ok(new Walked.Bytes(Base64.getDecoder().decode(entry.bytesBase64())));
                    }
                }
                return Result.err("the dir at " + at + " has no entry " + file);
            }
            if (tag.equals(ExporterRoot.DIR_HTML.exporterRootTag())) {
                ArtifactDirHtml dir;
                switch (decode(
                        "html dir",
                        () -> ArtifactDirHtmlCodec.fromValue(resolved.body().data()))) {
                    case Result.Ok<ArtifactDirHtml, String> result -> dir = result.value();
                    case Result.Err<ArtifactDirHtml, String> result -> {
                        return Result.err(result.error());
                    }
                }
                for (var entry : dir.entries()) {
                    if (entry.path().equals(file)) {
                        return Result.ok(new Walked.Bytes(Base64.getDecoder().decode(entry.bytesBase64())));
                    }
                }
                return Result.err("the html dir at " + at + " has no entry " + file);
            }
            return Result.err("the export at " + at + " is " + tag + ", which has no " + segment);
        }
    }

    public static Result<TList<String>, String> exportList(CacheView cache, Artifact artifact, TList<String> path) {
        Resolved resolved;
        String at;
        switch (walk(cache, artifact, path)) {
            case Result.Ok<Walked, String> result -> {
                switch (result.value()) {
                    case Walked.Bytes walked -> {
                        var file = new StringBuilder("/");
                        for (int i = 0; i < path.size(); i++) {
                            if (i > 0) file.append("/");
                            file.append(path.get(i));
                        }
                        return Result.err("the file at " + file + " has no parts");
                    }
                    case Walked.Value walked -> {
                        resolved = walked.resolved();
                        at = walked.at();
                    }
                }
            }
            case Result.Err<Walked, String> result -> {
                return Result.err(result.error());
            }
        }
        var tag = resolved.exporter();
        var out = new TList<String>();
        if (tag.equals(ExporterRoot.COMPOSITE_DATA.exporterRootTag())) {
            return switch (decode(
                    "composite data",
                    () -> ArtifactCompositeDataCodec.fromValue(resolved.body().data()))) {
                case Result.Ok<ArtifactCompositeData, String> result -> {
                    for (var key : result.value().slots().keySet()) out.add(keyText(key));
                    yield Result.ok(out);
                }
                case Result.Err<ArtifactCompositeData, String> result -> Result.err(result.error());
            };
        }
        if (tag.equals(ExporterRoot.RECORD.exporterRootTag())) {
            return switch (decode(
                    "record",
                    () -> ArtifactRecordTypeCodec.fromValue(resolved.body().data()))) {
                case Result.Ok<ArtifactRecordType, String> result -> {
                    for (var key : result.value().fields().keySet()) out.add(keyText(key));
                    yield Result.ok(out);
                }
                case Result.Err<ArtifactRecordType, String> result -> Result.err(result.error());
            };
        }
        if (tag.equals(ExporterRoot.LIST_CONST.exporterRootTag())) {
            return switch (decode(
                    "list",
                    () -> TypeListConst.artifactListValueParse(resolved.body().data()))) {
                case Result.Ok<ArtifactListValue, String> result -> {
                    var count = result.value().datas().size()
                            + result.value().refs().size();
                    for (int i = 0; i < count; i++) out.add(Integer.toString(i));
                    yield Result.ok(out);
                }
                case Result.Err<ArtifactListValue, String> result -> Result.err(result.error());
            };
        }
        if (tag.equals(ExporterRoot.SOURCE_UNION_VALUE.exporterRootTag())) {
            return switch (decode(
                    "union value",
                    () -> ArtifactSourceUnionValueCodec.fromValue(
                            resolved.body().data()))) {
                case Result.Ok<ArtifactSourceUnionValue, String> result ->
                    switch (unionTag(cache, result.value())) {
                        case Result.Ok<String, String> tagResult -> {
                            out.add(tagResult.value());
                            yield Result.ok(out);
                        }
                        case Result.Err<String, String> tagResult -> Result.err(tagResult.error());
                    };
                case Result.Err<ArtifactSourceUnionValue, String> result -> Result.err(result.error());
            };
        }
        if (tag.equals(ExporterRoot.OPTION_CONST.exporterRootTag())) {
            return switch (decode(
                    "option",
                    () -> ArtifactOptionValueCodec.fromValue(resolved.body().data()))) {
                case Result.Ok<ArtifactOptionValue, String> result -> {
                    if (result.value().payload().optIsSome()) out.add("some");
                    yield Result.ok(out);
                }
                case Result.Err<ArtifactOptionValue, String> result -> Result.err(result.error());
            };
        }
        if (tag.equals(ExporterRoot.DIR.exporterRootTag())) {
            return switch (decode(
                    "dir", () -> ArtifactDirCodec.fromValue(resolved.body().data()))) {
                case Result.Ok<ArtifactDir, String> result -> {
                    for (var entry : result.value().entries()) out.add(entry.path());
                    yield Result.ok(out);
                }
                case Result.Err<ArtifactDir, String> result -> Result.err(result.error());
            };
        }
        if (tag.equals(ExporterRoot.DIR_HTML.exporterRootTag())) {
            return switch (decode(
                    "html dir",
                    () -> ArtifactDirHtmlCodec.fromValue(resolved.body().data()))) {
                case Result.Ok<ArtifactDirHtml, String> result -> {
                    for (var entry : result.value().entries()) out.add(entry.path());
                    yield Result.ok(out);
                }
                case Result.Err<ArtifactDirHtml, String> result -> Result.err(result.error());
            };
        }
        return Result.err("the export at " + at + " is " + tag + ", which has no parts");
    }

    public static Result<byte[], String> exportRead(Artifacts artifacts, Artifact artifact, TList<String> path) {
        Resolved resolved;
        String at;
        switch (walk(artifacts, artifact, path)) {
            case Result.Ok<Walked, String> result -> {
                switch (result.value()) {
                    case Walked.Bytes walked -> {
                        return Result.ok(walked.bytes());
                    }
                    case Walked.Value walked -> {
                        resolved = walked.resolved();
                        at = walked.at();
                    }
                }
            }
            case Result.Err<Walked, String> result -> {
                return Result.err(result.error());
            }
        }
        var tag = resolved.exporter();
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
                switch (resolve(artifacts, array.elements().get(i))) {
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
