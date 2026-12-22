package compilerxyz.main.tests;

import com.github.luben.zstd.ZstdInputStream;
import com.github.luben.zstd.ZstdOutputStream;
import compilerxyz.main.eval.ArtifactExpr;
import compilerxyz.main.eval.CompileId;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.SourceId;
import compilerxyz.main.eval.TraceEntry;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.gen.codec.SourceModuleCodec;
import compilerxyz.main.langhelp.cache.CacheReal;
import compilerxyz.main.safejson.Json;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.main.safejson.JsonValueArray;
import compilerxyz.main.safejson.JsonValueBoolean;
import compilerxyz.main.safejson.JsonValueNull;
import compilerxyz.main.safejson.JsonValueNumber;
import compilerxyz.main.safejson.JsonValueNumberFloat;
import compilerxyz.main.safejson.JsonValueNumberInt;
import compilerxyz.main.safejson.JsonValueObject;
import compilerxyz.main.safejson.JsonValueString;
import compilerxyz.main.safejson.JsonValues;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import compilerxyz.prelude.util.TOrderedMap;
import compilerxyz.prelude.util.TSet;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class TraceRename {
    private TraceRename() {}

    public record Edit(SourceSpecAbsolute source, long expr, String to) {}

    public record Uncovered(SourceSpecAbsolute source, Opt<Long> expr, String reason) {}

    public record Renamed(TList<Edit> edits, TList<Uncovered> uncovered) {}

    private record Site(long source, long expr) {
        static Site of(ArtifactExpr.ArtifactQExprId loc) {
            return new Site(loc.source(), loc.expr().optUnwrap());
        }

        static boolean at(Opt<ArtifactExpr.ArtifactQExprId> loc, Site site) {
            return loc.optIsSome()
                    && loc.optUnwrap().expr().optIsSome()
                    && of(loc.optUnwrap()).equals(site);
        }
    }

    private sealed interface Target {
        record Field(Unique typeId, ConstKey key) implements Target {}

        record Local(Site bind) implements Target {}
    }

    private record LiteralEdit(Opt<String> from, String to) {}

    private static final class Rewrite {
        final TOrderedMap<Long, LiteralEdit> edits;
        final TSet<Long> done = new TSet<>();
        final TList<String> problems = new TList<>();

        Rewrite(TOrderedMap<Long, LiteralEdit> edits) {
            this.edits = edits;
        }

        JsonValue rewrite(JsonValue value) {
            return switch (value) {
                case JsonValueObject json -> {
                    var out = new TOrderedMap<String, JsonValue>();
                    for (var key : json.keys())
                        out.put(key, rewrite(json.get(key).optUnwrap()));
                    var idOpt = json.get("id");
                    var variantOpt = json.get("variant");
                    if (idOpt.optIsNone() || variantOpt.optIsNone()) yield new JsonValueObject(out);
                    Opt<Long> id = switch (idOpt.optUnwrap()) {
                        case JsonValueNumberInt jsonValue -> Opt.some(jsonValue.value());
                        case JsonValueNumberFloat jsonValue -> Opt.none();
                        case JsonValueObject jsonValue -> Opt.none();
                        case JsonValueArray jsonValue -> Opt.none();
                        case JsonValueString jsonValue -> Opt.none();
                        case JsonValueBoolean jsonValue -> Opt.none();
                        case JsonValueNull jsonValue -> Opt.none();
                    };
                    if (id.optIsNone() || edits.getOpt(id.optUnwrap()).optIsNone()) yield new JsonValueObject(out);
                    var edit = edits.getOpt(id.optUnwrap()).optUnwrap();
                    Opt<String> current = switch (variantOpt.optUnwrap()) {
                        case JsonValueObject variantObject -> {
                            var literalOpt = variantObject.get("literal");
                            if (literalOpt.optIsNone()) yield Opt.none();
                            yield switch (literalOpt.optUnwrap()) {
                                case JsonValueObject literal -> {
                                    var strOpt = literal.get("str");
                                    if (strOpt.optIsNone()) yield Opt.none();
                                    yield switch (strOpt.optUnwrap()) {
                                        case JsonValueString str -> Opt.some(str.value());
                                        case JsonValueObject str -> Opt.none();
                                        case JsonValueArray str -> Opt.none();
                                        case JsonValueNumber str -> Opt.none();
                                        case JsonValueBoolean str -> Opt.none();
                                        case JsonValueNull str -> Opt.none();
                                    };
                                }
                                case JsonValueArray literal -> Opt.none();
                                case JsonValueString literal -> Opt.none();
                                case JsonValueNumber literal -> Opt.none();
                                case JsonValueBoolean literal -> Opt.none();
                                case JsonValueNull literal -> Opt.none();
                            };
                        }
                        case JsonValueArray variantObject -> Opt.none();
                        case JsonValueString variantObject -> Opt.none();
                        case JsonValueNumber variantObject -> Opt.none();
                        case JsonValueBoolean variantObject -> Opt.none();
                        case JsonValueNull variantObject -> Opt.none();
                    };
                    if (current.optIsNone()) {
                        problems.add("expression " + id.optUnwrap() + " is not a string literal");
                        yield new JsonValueObject(out);
                    }
                    if (edit.from.optIsSome() && !edit.from.optUnwrap().equals(current.optUnwrap())) {
                        problems.add("expression " + id.optUnwrap() + " reads '" + current.optUnwrap() + "', not '"
                                + edit.from.optUnwrap() + "': the module changed since it was compiled");
                        yield new JsonValueObject(out);
                    }
                    var literalOut = new TOrderedMap<String, JsonValue>();
                    literalOut.put("str", new JsonValueString(edit.to));
                    var variantOut = new TOrderedMap<String, JsonValue>();
                    variantOut.put("literal", new JsonValueObject(literalOut));
                    out.put("variant", new JsonValueObject(variantOut));
                    done.add(id.optUnwrap());
                    yield new JsonValueObject(out);
                }
                case JsonValueArray json -> {
                    var out = new TList<JsonValue>(json.len());
                    for (var element : json.elements()) out.add(rewrite(element));
                    yield new JsonValueArray(out);
                }
                case JsonValueString json -> json;
                case JsonValueNumber json -> json;
                case JsonValueBoolean json -> json;
                case JsonValueNull json -> json;
            };
        }
    }

    private static final class Collect {
        final TOrderedMap<Site, Boolean> literals = new TOrderedMap<>();
        final TList<Uncovered> uncovered = new TList<>();
        final TSet<Site> uncoveredSeen = new TSet<>();
        final CacheReal cache;

        Collect(CacheReal cache) {
            this.cache = cache;
        }

        void site(ArtifactExpr.ArtifactQExprId use, Opt<ArtifactExpr.ArtifactQExprId> literal, String reason) {
            if (literal.optIsSome() && literal.optUnwrap().expr().optIsSome()) {
                literals.put(Site.of(literal.optUnwrap()), true);
                return;
            }
            var at = new Site(use.source(), use.expr().optUnwrapOr(-1L));
            if (!uncoveredSeen.add(at)) return;
            uncovered.add(new Uncovered(specOf(at.source()), use.expr(), reason));
        }

        SourceSpecAbsolute specOf(long source) {
            var spec = cache.sourcesSpecOf(new SourceId(source));
            if (spec.optIsNone()) throw new IllegalStateException("trace names an unknown source id: " + source);
            return spec.optUnwrap();
        }
    }

    public static Result<Renamed, String> rename(CacheReal cache, CompileId unit, long expr, String name) {
        var traceOpt = cache.compilesTraceGet(unit);
        if (traceOpt.optIsNone()) return Result.err("the source has no trace under that compile config");
        var site = new Site(unit.source().value(), expr);
        Opt<Target> targetOpt = Opt.none();
        for (var entry : traceOpt.optUnwrap()) {
            if (targetOpt.optIsSome()) break;
            targetOpt = switch (entry.variant()) {
                case TraceEntry.Variant.FieldDef variant ->
                    Site.at(variant.keyLiteral(), site)
                            ? Opt.<Target>some(new Target.Field(variant.typeId(), variant.key()))
                            : Opt.<Target>none();
                case TraceEntry.Variant.FieldUse variant ->
                    Site.at(variant.keyLiteral(), site)
                                    && variant.typeId().optIsSome()
                                    && variant.definition().optIsSome()
                            ? Opt.<Target>some(new Target.Field(variant.typeId().optUnwrap(), variant.key()))
                            : Opt.<Target>none();
                case TraceEntry.Variant.Bind variant ->
                    Site.at(variant.keyLiteral(), site) || Site.at(Opt.some(entry.loc()), site)
                            ? Opt.<Target>some(new Target.Local(Site.of(entry.loc())))
                            : Opt.<Target>none();
                case TraceEntry.Variant.ScopeUse variant ->
                    Site.at(variant.keyLiteral(), site)
                            ? Opt.<Target>some(new Target.Local(Site.of(variant.bind())))
                            : Opt.<Target>none();
                case TraceEntry.Variant.Flow variant -> Opt.<Target>none();
                case TraceEntry.Variant.Call variant -> Opt.<Target>none();
            };
        }
        if (targetOpt.optIsNone()) return Result.err("no renameable definition or use at this expression");
        var target = targetOpt.optUnwrap();
        Opt<String> from = switch (target) {
            case Target.Field targetVariant ->
                switch (targetVariant.key()) {
                    case ConstKey.Str key -> Opt.some(key.value());
                    case ConstKey.Int key -> Opt.none();
                    case ConstKey.Bool key -> Opt.none();
                    case ConstKey.Uniq key -> Opt.none();
                    case ConstKey.Record key -> Opt.none();
                };
            case Target.Local targetVariant -> Opt.none();
        };
        var stringKey = switch (target) {
            case Target.Field targetVariant -> from.optIsSome();
            case Target.Local targetVariant -> true;
        };
        if (!stringKey) return Result.err("only string keys can be renamed");
        var collect = new Collect(cache);
        var traces = new TMap<CompileId, TList<TraceEntry>>();
        for (var other : cache.compilesTraceUnits()) {
            var otherTrace = cache.compilesTraceGet(other);
            if (otherTrace.optIsSome()) traces.put(other, otherTrace.optUnwrap());
        }
        for (var trace : traces.entrySet()) {
            for (var entry : trace.getValue()) {
                switch (target) {
                    case Target.Field targetVariant -> {
                        switch (entry.variant()) {
                            case TraceEntry.Variant.FieldDef variant -> {
                                if (variant.typeId().equals(targetVariant.typeId())
                                        && variant.key().equals(targetVariant.key())) {
                                    collect.site(entry.loc(), variant.keyLiteral(), "the key is not a source literal");
                                }
                            }
                            case TraceEntry.Variant.FieldUse variant -> {
                                if (variant.typeId().equals(Opt.some(targetVariant.typeId()))
                                        && variant.key().equals(targetVariant.key())) {
                                    collect.site(entry.loc(), variant.keyLiteral(), "the key is not a source literal");
                                } else if (variant.typeId().optIsNone()
                                        && variant.key().equals(targetVariant.key())) {
                                    collect.site(
                                            entry.loc(),
                                            Opt.none(),
                                            "the receiver type has no metadata, so the use cannot be tied to"
                                                    + " a definition");
                                }
                            }
                            case TraceEntry.Variant.Bind variant -> {}
                            case TraceEntry.Variant.ScopeUse variant -> {}
                            case TraceEntry.Variant.Flow variant -> {}
                            case TraceEntry.Variant.Call variant -> {}
                        }
                    }
                    case Target.Local targetVariant -> {
                        switch (entry.variant()) {
                            case TraceEntry.Variant.Bind variant -> {
                                if (Site.of(entry.loc()).equals(targetVariant.bind())) {
                                    collect.site(
                                            entry.loc(),
                                            variant.keyLiteral(),
                                            "the binding name is not a source literal");
                                }
                            }
                            case TraceEntry.Variant.ScopeUse variant -> {
                                if (Site.of(variant.bind()).equals(targetVariant.bind())) {
                                    collect.site(entry.loc(), variant.keyLiteral(), "the name is not a source literal");
                                }
                            }
                            case TraceEntry.Variant.FieldDef variant -> {}
                            case TraceEntry.Variant.FieldUse variant -> {}
                            case TraceEntry.Variant.Flow variant -> {}
                            case TraceEntry.Variant.Call variant -> {}
                        }
                    }
                }
            }
        }
        var edits = new TList<Edit>();
        var byFile = new TOrderedMap<Path, TOrderedMap<Long, LiteralEdit>>();
        for (var literal : collect.literals.keySet()) {
            var spec = collect.specOf(literal.source());
            switch (spec) {
                case SourceSpecAbsolute.Local sourceSpecAbsolute -> {
                    edits.add(new Edit(spec, literal.expr(), name));
                    var file = Path.of(sourceSpecAbsolute.path());
                    if (byFile.getOpt(file).optIsNone()) byFile.put(file, new TOrderedMap<>());
                    byFile.getOpt(file).optUnwrap().put(literal.expr(), new LiteralEdit(from, name));
                }
                case SourceSpecAbsolute.Remote sourceSpecAbsolute ->
                    collect.uncovered.add(
                            new Uncovered(spec, Opt.some(literal.expr()), "the literal is in a remote source"));
                case SourceSpecAbsolute.Virtual sourceSpecAbsolute ->
                    collect.uncovered.add(
                            new Uncovered(spec, Opt.some(literal.expr()), "the literal is in a virtual source"));
            }
        }
        var prepared = new TOrderedMap<Path, byte[]>();
        for (var entry : byFile.entrySet()) {
            var file = entry.getKey();
            byte[] bytes;
            try {
                bytes = Files.readAllBytes(file);
            } catch (IOException e) {
                return Result.err("cannot read " + file + ": " + e.getMessage());
            }
            var zstd = bytes.length >= 4
                    && bytes[0] == (byte) 0x28
                    && bytes[1] == (byte) 0xB5
                    && bytes[2] == (byte) 0x2F
                    && bytes[3] == (byte) 0xFD;
            String text;
            try {
                if (zstd) {
                    try (var in = new ZstdInputStream(new ByteArrayInputStream(bytes))) {
                        text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                    }
                } else {
                    text = new String(bytes, StandardCharsets.UTF_8);
                }
            } catch (IOException e) {
                return Result.err("cannot decompress " + file + ": " + e.getMessage());
            }
            JsonValue parsed;
            try {
                parsed = JsonValues.parse(text);
            } catch (IOException e) {
                return Result.err(file + " is not a module: " + e.getMessage());
            }
            var rewrite = new Rewrite(entry.getValue());
            var rewritten = rewrite.rewrite(parsed);
            for (var id : entry.getValue().keySet()) {
                if (!rewrite.done.contains(id)) rewrite.problems.add("expression " + id + " is not in " + file);
            }
            if (!rewrite.problems.isEmpty()) return Result.err(String.join("; ", rewrite.problems));
            try {
                SourceModuleCodec.fromValue(rewritten);
            } catch (Json.DeserializationException e) {
                return Result.err("rewriting " + file + " produced an invalid module: " + e.getMessage());
            }
            var out = JsonValues.serialize(rewritten).getBytes(StandardCharsets.UTF_8);
            if (zstd) {
                var buffer = new ByteArrayOutputStream();
                try (var zout = new ZstdOutputStream(buffer)) {
                    zout.write(out);
                } catch (IOException e) {
                    return Result.err("cannot compress " + file + ": " + e.getMessage());
                }
                out = buffer.toByteArray();
            }
            prepared.put(file, out);
        }
        for (var entry : prepared.entrySet()) {
            try {
                Files.write(entry.getKey(), entry.getValue());
            } catch (IOException e) {
                throw new RuntimeException("TraceRename: writing " + entry.getKey(), e);
            }
        }
        return Result.ok(new Renamed(edits, collect.uncovered));
    }
}
