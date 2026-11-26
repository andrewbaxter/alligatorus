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
import compilerxyz.main.eval.value.list.ArtifactListValue;
import compilerxyz.main.eval.value.list.TypeListConst;
import compilerxyz.main.eval.value.object.ArtifactValueObjectConst;
import compilerxyz.main.eval.value.option.ArtifactOptionValue;
import compilerxyz.main.eval.value.record.ArtifactRecordType;
import compilerxyz.main.eval.value.source_object.ArtifactDataDefSetObject;
import compilerxyz.main.eval.value.value_source_object.ValueSourceObjectConst.ArtifactValueSourceObject;
import compilerxyz.main.gen.codec.ArtifactAppCodec;
import compilerxyz.main.gen.codec.ArtifactArrayValueCodec;
import compilerxyz.main.gen.codec.ArtifactCompositeDataCodec;
import compilerxyz.main.gen.codec.ArtifactDataDefSetObjectCodec;
import compilerxyz.main.gen.codec.ArtifactDirCodec;
import compilerxyz.main.gen.codec.ArtifactOptionValueCodec;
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
import java.util.function.Supplier;

public final class ServeExport {
    private ServeExport() {}

    private record Resolved(ArtifactBody body, String exporter) {}

    private static Result<Resolved, String> resolve(CacheReal cache, Artifact artifact) {
        ArtifactBody body;
        switch (ArtifactResolve.artifactResolveBody(cache, artifact)) {
            case Result.Ok<ArtifactBody, String> ok -> body = ok.value();
            case Result.Err<ArtifactBody, String> err -> {
                return Result.err(err.error());
            }
        }
        return switch (body.exporter()) {
            case ArtifactBodyExporter.SourceRef ignored -> Result.ok(new Resolved(body, "source_ref"));
            case ArtifactBodyExporter.Root ignored ->
                Result.ok(new Resolved(body, ExporterRoot.ROOT.exporterRootTag()));
            case ArtifactBodyExporter.Body ignored ->
                switch (ArtifactResolve.artifactResolveExporter(body)) {
                    case Result.Ok<ExporterRoot, String> ok ->
                        Result.ok(new Resolved(body, ok.value().exporterRootTag()));
                    case Result.Err<ExporterRoot, String> err -> Result.err(err.error());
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
                case Result.Ok<ArtifactValueObjectConst, String> ok ->
                    Opt.some(ok.value().data());
                case Result.Err<ArtifactValueObjectConst, String> err -> Opt.none();
            };
        }
        if (tag.equals(ExporterRoot.SOURCE_OBJECT_VALUE_CONST.exporterRootTag())) {
            return switch (decode(
                    "source object instance",
                    () -> ValueSourceObjectConstArtifactValueSourceObjectCodec.fromValue(
                            resolved.body().data()))) {
                case Result.Ok<ArtifactValueSourceObject, String> ok ->
                    Opt.some(ok.value().underlying());
                case Result.Err<ArtifactValueSourceObject, String> err -> Opt.none();
            };
        }
        return Opt.none();
    }

    public static Opt<Export> exportDescribe(CacheReal cache, Artifact artifact) {
        var current = artifact;
        while (true) {
            Resolved resolved;
            switch (resolve(cache, current)) {
                case Result.Ok<Resolved, String> ok -> resolved = ok.value();
                case Result.Err<Resolved, String> err -> {
                    return Opt.none();
                }
            }
            var tag = resolved.exporter();
            if (tag.equals(ExporterRoot.OBJECT_CONST.exporterRootTag())) {
                var inner = unwrap(resolved);
                if (inner.optIsNone()) return Opt.some(new Export(tag, Opt.none(), Opt.none()));
                current = inner.optUnwrap();
                continue;
            }
            if (!tag.equals(ExporterRoot.SOURCE_OBJECT_VALUE_CONST.exporterRootTag())) {
                return Opt.some(new Export(tag, Opt.none(), Opt.none()));
            }
            ArtifactValueSourceObject instance;
            switch (decode(
                    "source object instance",
                    () -> ValueSourceObjectConstArtifactValueSourceObjectCodec.fromValue(
                            resolved.body().data()))) {
                case Result.Ok<ArtifactValueSourceObject, String> ok -> instance = ok.value();
                case Result.Err<ArtifactValueSourceObject, String> err -> {
                    return Opt.some(new Export(tag, Opt.none(), Opt.none()));
                }
            }
            ArtifactBody typeBody;
            switch (ArtifactResolve.artifactResolveBody(cache, instance.typeArtifact())) {
                case Result.Ok<ArtifactBody, String> ok -> typeBody = ok.value();
                case Result.Err<ArtifactBody, String> err -> {
                    return Opt.some(new Export(tag, Opt.none(), Opt.none()));
                }
            }
            ArtifactDataDefSetObject type;
            switch (decode("source object type", () -> ArtifactDataDefSetObjectCodec.fromValue(typeBody.data()))) {
                case Result.Ok<ArtifactDataDefSetObject, String> ok -> type = ok.value();
                case Result.Err<ArtifactDataDefSetObject, String> err -> {
                    return Opt.some(new Export(tag, Opt.none(), Opt.none()));
                }
            }
            Opt<Source> typeSource =
                    switch (type.identity()) {
                        case Unique.Builtin b -> Opt.none();
                        case Unique.Source s ->
                            cache.sourcesSpecOf(s.compileId().source()).optMap(ServeCompiler::source);
                    };
            return Opt.some(new Export(tag, type.name(), typeSource));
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

    private sealed interface Walked {
        record Value(Resolved resolved, String at) implements Walked {}

        record Bytes(byte[] bytes) implements Walked {}
    }

    private static Result<Walked, String> walk(CacheReal cache, Artifact artifact, TList<String> path) {
        var current = artifact;
        var remaining = 0;
        while (true) {
            Resolved resolved;
            switch (resolve(cache, current)) {
                case Result.Ok<Resolved, String> ok -> resolved = ok.value();
                case Result.Err<Resolved, String> err -> {
                    return Result.err(err.error());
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
            var tag = resolved.exporter();
            if (tag.equals(ExporterRoot.COMPOSITE_DATA.exporterRootTag())) {
                ArtifactCompositeData composite;
                switch (decode(
                        "composite data",
                        () -> ArtifactCompositeDataCodec.fromValue(
                                resolved.body().data()))) {
                    case Result.Ok<ArtifactCompositeData, String> ok -> composite = ok.value();
                    case Result.Err<ArtifactCompositeData, String> err -> {
                        return Result.err(err.error());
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
                    case Result.Ok<ArtifactRecordType, String> ok -> record = ok.value();
                    case Result.Err<ArtifactRecordType, String> err -> {
                        return Result.err(err.error());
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
                    case Result.Ok<ArtifactListValue, String> ok -> list = ok.value();
                    case Result.Err<ArtifactListValue, String> err -> {
                        return Result.err(err.error());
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
                ArtifactBodyExporter exporter =
                        switch (list.exporter().optUnwrap()) {
                            case Artifact.Ref r -> new ArtifactBodyExporter.SourceRef(r.id());
                            case Artifact.Inline b ->
                                switch (b.body().data()) {
                                    case JsonValueString root
                                    when root.value().equals(ExporterRoot.ROOT.tag()) ->
                                        new ArtifactBodyExporter.Root();
                                    default -> new ArtifactBodyExporter.Body(b.body());
                                };
                        };
                current = new Artifact.Inline(new ArtifactBody(list.datas().get((int) index - ri), exporter));
                continue;
            }
            if (tag.equals(ExporterRoot.OPTION_CONST.exporterRootTag())) {
                ArtifactOptionValue option;
                switch (decode(
                        "option",
                        () -> ArtifactOptionValueCodec.fromValue(resolved.body().data()))) {
                    case Result.Ok<ArtifactOptionValue, String> ok -> option = ok.value();
                    case Result.Err<ArtifactOptionValue, String> err -> {
                        return Result.err(err.error());
                    }
                }
                if (!segment.equals("some")) return Result.err("the option at " + at + " has no part " + segment);
                if (option.payload().optIsNone()) return Result.err("the option at " + at + " is none");
                current = option.payload().optUnwrap();
                continue;
            }
            if (tag.equals(ExporterRoot.DIR.exporterRootTag())) {
                if (remaining != path.size()) {
                    return Result.err("the dir at " + at + " is reached by " + segment + ", which cannot be a dir");
                }
                ArtifactDir dir;
                switch (decode(
                        "dir", () -> ArtifactDirCodec.fromValue(resolved.body().data()))) {
                    case Result.Ok<ArtifactDir, String> ok -> dir = ok.value();
                    case Result.Err<ArtifactDir, String> err -> {
                        return Result.err(err.error());
                    }
                }
                for (var entry : dir.entries()) {
                    if (entry.path().equals(segment)) {
                        return Result.ok(new Walked.Bytes(Base64.getDecoder().decode(entry.bytesBase64())));
                    }
                }
                return Result.err("the dir at " + at + " has no entry " + segment);
            }
            return Result.err("the export at " + at + " is " + tag + ", which has no " + segment);
        }
    }

    public static Result<TList<String>, String> exportList(CacheReal cache, Artifact artifact, TList<String> path) {
        Resolved resolved;
        String at;
        switch (walk(cache, artifact, path)) {
            case Result.Ok<Walked, String> ok -> {
                switch (ok.value()) {
                    case Walked.Bytes b -> {
                        var file = new StringBuilder("/");
                        for (int i = 0; i < path.size(); i++) {
                            if (i > 0) file.append("/");
                            file.append(path.get(i));
                        }
                        return Result.err("the file at " + file + " has no parts");
                    }
                    case Walked.Value v -> {
                        resolved = v.resolved();
                        at = v.at();
                    }
                }
            }
            case Result.Err<Walked, String> err -> {
                return Result.err(err.error());
            }
        }
        var tag = resolved.exporter();
        var out = new TList<String>();
        if (tag.equals(ExporterRoot.COMPOSITE_DATA.exporterRootTag())) {
            return switch (decode(
                    "composite data",
                    () -> ArtifactCompositeDataCodec.fromValue(resolved.body().data()))) {
                case Result.Ok<ArtifactCompositeData, String> ok -> {
                    for (var key : ok.value().slots().keySet()) out.add(keyText(key));
                    yield Result.ok(out);
                }
                case Result.Err<ArtifactCompositeData, String> err -> Result.err(err.error());
            };
        }
        if (tag.equals(ExporterRoot.RECORD.exporterRootTag())) {
            return switch (decode(
                    "record",
                    () -> ArtifactRecordTypeCodec.fromValue(resolved.body().data()))) {
                case Result.Ok<ArtifactRecordType, String> ok -> {
                    for (var key : ok.value().fields().keySet()) out.add(keyText(key));
                    yield Result.ok(out);
                }
                case Result.Err<ArtifactRecordType, String> err -> Result.err(err.error());
            };
        }
        if (tag.equals(ExporterRoot.LIST_CONST.exporterRootTag())) {
            return switch (decode(
                    "list",
                    () -> TypeListConst.artifactListValueParse(resolved.body().data()))) {
                case Result.Ok<ArtifactListValue, String> ok -> {
                    var count = ok.value().datas().size() + ok.value().refs().size();
                    for (int i = 0; i < count; i++) out.add(Integer.toString(i));
                    yield Result.ok(out);
                }
                case Result.Err<ArtifactListValue, String> err -> Result.err(err.error());
            };
        }
        if (tag.equals(ExporterRoot.OPTION_CONST.exporterRootTag())) {
            return switch (decode(
                    "option",
                    () -> ArtifactOptionValueCodec.fromValue(resolved.body().data()))) {
                case Result.Ok<ArtifactOptionValue, String> ok -> {
                    if (ok.value().payload().optIsSome()) out.add("some");
                    yield Result.ok(out);
                }
                case Result.Err<ArtifactOptionValue, String> err -> Result.err(err.error());
            };
        }
        if (tag.equals(ExporterRoot.DIR.exporterRootTag())) {
            return switch (decode(
                    "dir", () -> ArtifactDirCodec.fromValue(resolved.body().data()))) {
                case Result.Ok<ArtifactDir, String> ok -> {
                    for (var entry : ok.value().entries()) out.add(entry.path());
                    yield Result.ok(out);
                }
                case Result.Err<ArtifactDir, String> err -> Result.err(err.error());
            };
        }
        return Result.err("the export at " + at + " is " + tag + ", which has no parts");
    }

    public static Result<byte[], String> exportRead(CacheReal cache, Artifact artifact, TList<String> path) {
        Resolved resolved;
        String at;
        switch (walk(cache, artifact, path)) {
            case Result.Ok<Walked, String> ok -> {
                switch (ok.value()) {
                    case Walked.Bytes b -> {
                        return Result.ok(b.bytes());
                    }
                    case Walked.Value v -> {
                        resolved = v.resolved();
                        at = v.at();
                    }
                }
            }
            case Result.Err<Walked, String> err -> {
                return Result.err(err.error());
            }
        }
        var tag = resolved.exporter();
        if (tag.equals(ExporterRoot.APP.exporterRootTag())) {
            return switch (decode(
                    "app", () -> ArtifactAppCodec.fromValue(resolved.body().data()))) {
                case Result.Ok<ArtifactApp, String> ok ->
                    Result.ok(Base64.getDecoder().decode(ok.value().bytesBase64()));
                case Result.Err<ArtifactApp, String> err -> Result.err(err.error());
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
                case Result.Ok<ArtifactArrayValue, String> ok -> array = ok.value();
                case Result.Err<ArtifactArrayValue, String> err -> {
                    return Result.err(err.error());
                }
            }
            var out = new byte[array.elements().size()];
            for (int i = 0; i < out.length; i++) {
                Resolved element;
                switch (resolve(cache, array.elements().get(i))) {
                    case Result.Ok<Resolved, String> ok -> element = ok.value();
                    case Result.Err<Resolved, String> err -> {
                        return Result.err(err.error());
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
