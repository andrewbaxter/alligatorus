package compilerxyz.main.eval;

import compilerxyz.main.artifact.ArtifactCodecs;
import compilerxyz.main.gen.codec.ConstKeyCodec;
import compilerxyz.main.gen.codec.UniqueCodec;
import compilerxyz.main.safejson.Json;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.main.safejson.JsonValueArray;
import compilerxyz.main.safejson.JsonValueNull;
import compilerxyz.main.safejson.JsonValueNumberInt;
import compilerxyz.main.safejson.JsonValueObject;
import compilerxyz.main.safejson.JsonValueString;
import compilerxyz.main.safejson.JsonValues;
import compilerxyz.prelude.util.IOrderedMap;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import compilerxyz.prelude.util.TOrderedMap;

public final class CompileTraceCodec {
    public CompileTraceCodec() {}

    private static final String LOCS = "locs";
    private static final String ENTRIES = "entries";

    private static final class Encoder {
        final TList<JsonValue> locs = new TList<>();
        final TMap<ArtifactExpr.ArtifactQExprId, Long> locIndex = new TMap<>();

        long loc(ArtifactExpr.ArtifactQExprId loc) {
            var found = locIndex.getOpt(loc);
            if (found.optIsSome()) return found.optUnwrap();
            var site = loc.site().optMap(this::loc);
            var index = (long) locs.size();
            locs.add(new JsonValueArray(TList.of(
                    new JsonValueNumberInt(loc.source()),
                    loc.expr().optIsSome() ? new JsonValueNumberInt(loc.expr().optUnwrap()) : new JsonValueNull(),
                    site.optIsSome() ? new JsonValueNumberInt(site.optUnwrap()) : new JsonValueNull())));
            locIndex.put(loc, index);
            return index;
        }

        JsonValue locValue(ArtifactExpr.ArtifactQExprId loc) {
            return new JsonValueNumberInt(loc(loc));
        }

        JsonValue locOpt(Opt<ArtifactExpr.ArtifactQExprId> loc) {
            return loc.optIsSome() ? locValue(loc.optUnwrap()) : new JsonValueNull();
        }

        JsonValue entry(TraceEntry entry) {
            var variant = new TOrderedMap<String, JsonValue>();
            switch (entry.variant()) {
                case TraceEntry.Variant.Bind v -> {
                    var o = new TOrderedMap<String, JsonValue>();
                    o.put("key_literal", locOpt(v.keyLiteral()));
                    o.put("identity", uniqueOpt(v.identity()));
                    o.put("state_id", uniqueOpt(v.stateId()));
                    o.put("value_identity", uniqueOpt(v.valueIdentity()));
                    o.put("display", new JsonValueString(v.display()));
                    o.put(
                            "path",
                            v.path().optIsSome() ? new JsonValueString(v.path().optUnwrap()) : new JsonValueNull());
                    o.put(
                            "metadata",
                            v.metadata().optIsSome()
                                    ? ArtifactCodecs.ArtifactCodec.toValue(
                                            v.metadata().optUnwrap())
                                    : new JsonValueNull());
                    var supplements = new TList<JsonValue>(v.supplements().size());
                    for (var supplement : v.supplements()) {
                        var s = new TOrderedMap<String, JsonValue>();
                        s.put("supplementer", new JsonValueString(supplement.supplementer()));
                        s.put("artifact", ArtifactCodecs.ArtifactCodec.toValue(supplement.artifact()));
                        supplements.add(new JsonValueObject(s));
                    }
                    o.put("supplements", new JsonValueArray(supplements));
                    variant.put("bind", new JsonValueObject(o));
                }
                case TraceEntry.Variant.ScopeUse v -> {
                    var o = new TOrderedMap<String, JsonValue>();
                    o.put("bind", locValue(v.bind()));
                    o.put("key_literal", locOpt(v.keyLiteral()));
                    variant.put("scope_use", new JsonValueObject(o));
                }
                case TraceEntry.Variant.Call v -> {
                    var o = new TOrderedMap<String, JsonValue>();
                    o.put("callee_identity", uniqueOpt(v.calleeIdentity()));
                    o.put("callee", ArtifactCodecs.ArtifactCodec.toValue(v.callee()));
                    o.put("self", locOpt(v.self()));
                    o.put("arg", locValue(v.arg()));
                    variant.put("call", new JsonValueObject(o));
                }
                case TraceEntry.Variant.FieldDef v -> {
                    var o = new TOrderedMap<String, JsonValue>();
                    o.put("identity", UniqueCodec.toValue(v.identity()));
                    o.put("key", ConstKeyCodec.toValue(v.key()));
                    o.put("key_literal", locOpt(v.keyLiteral()));
                    variant.put("field_def", new JsonValueObject(o));
                }
                case TraceEntry.Variant.FieldUse v -> {
                    var o = new TOrderedMap<String, JsonValue>();
                    o.put("identity", uniqueOpt(v.identity()));
                    o.put("key", ConstKeyCodec.toValue(v.key()));
                    o.put("definition", locOpt(v.definition()));
                    o.put("key_literal", locOpt(v.keyLiteral()));
                    variant.put("field_use", new JsonValueObject(o));
                }
                case TraceEntry.Variant.Flow v -> {
                    var o = new TOrderedMap<String, JsonValue>();
                    switch (v.flow()) {
                        case TraceFlow.Exit flow -> o.put("exit", locValue(flow.target()));
                        case TraceFlow.Throws flow -> o.put("throws", locOpt(flow.handler()));
                    }
                    variant.put("flow", new JsonValueObject(o));
                }
            }
            return new JsonValueArray(TList.of(locValue(entry.loc()), new JsonValueObject(variant)));
        }

        private static JsonValue uniqueOpt(Opt<Unique> unique) {
            return unique.optIsSome() ? UniqueCodec.toValue(unique.optUnwrap()) : new JsonValueNull();
        }
    }

    public JsonValue compileTraceCodecToValue(TList<TraceEntry> entries) {
        var encoder = new Encoder();
        var out = new TList<JsonValue>(entries.size());
        for (var entry : entries) out.add(encoder.entry(entry));
        var o = new TOrderedMap<String, JsonValue>();
        o.put(LOCS, new JsonValueArray(encoder.locs));
        o.put(ENTRIES, new JsonValueArray(out));
        return new JsonValueObject(o);
    }

    private static final class Decoder {
        final TList<ArtifactExpr.ArtifactQExprId> locs = new TList<>();

        void locsRead(JsonValue value, Json.FieldPath path) {
            var raw = JsonValues.array(value, path);
            for (int i = 0; i < raw.size(); i++) {
                var at = path.index(i);
                var parts = JsonValues.array(raw.get(i), at);
                if (parts.size() != 3) throw new Json.DeserializationException("a loc has three parts", at);
                var source = JsonValues.numberInt(parts.get(0), at.index(0));
                var expr = isNull(parts.get(1))
                        ? Opt.<Long>none()
                        : Opt.some(JsonValues.numberInt(parts.get(1), at.index(1)));
                Opt<ArtifactExpr.ArtifactQExprId> site = Opt.none();
                if (!isNull(parts.get(2))) {
                    var siteIndex = JsonValues.numberInt(parts.get(2), at.index(2));
                    if (siteIndex < 0 || siteIndex >= locs.size()) {
                        throw new Json.DeserializationException("a loc's site must precede it", at.index(2));
                    }
                    site = Opt.some(locs.get((int) siteIndex));
                }
                locs.add(new ArtifactExpr.ArtifactQExprId(source, expr, site));
            }
        }

        ArtifactExpr.ArtifactQExprId loc(JsonValue value, Json.FieldPath path) {
            var index = JsonValues.numberInt(value, path);
            if (index < 0 || index >= locs.size()) throw new Json.DeserializationException("loc index", path);
            return locs.get((int) index);
        }

        Opt<ArtifactExpr.ArtifactQExprId> locOpt(JsonValue value, Json.FieldPath path) {
            return isNull(value) ? Opt.none() : Opt.some(loc(value, path));
        }

        TraceEntry entry(JsonValue value, Json.FieldPath path) {
            var parts = JsonValues.array(value, path);
            if (parts.size() != 2) throw new Json.DeserializationException("an entry has two parts", path);
            var loc = loc(parts.get(0), path.index(0));
            var variantPath = path.index(1);
            var variantObject = JsonValues.object(parts.get(1), variantPath);
            if (variantObject.size() != 1) throw new Json.DeserializationException("one variant", variantPath);
            var kind = variantObject.keys().get(0);
            var p = variantPath.field(kind);
            var o = JsonValues.object(variantObject.getOpt(kind).optUnwrap(), p);
            TraceEntry.Variant variant = switch (kind) {
                case "bind" -> {
                    var supplements = new TList<TraceEntry.Supplement>();
                    var rawSupplements = JsonValues.array(field(o, "supplements", p), p.field("supplements"));
                    for (int i = 0; i < rawSupplements.size(); i++) {
                        var sp = p.field("supplements").index(i);
                        var s = JsonValues.object(rawSupplements.get(i), sp);
                        supplements.add(new TraceEntry.Supplement(
                                JsonValues.string(field(s, "supplementer", sp), sp.field("supplementer")),
                                ArtifactCodecs.ArtifactCodec.fromValue(
                                        field(s, "artifact", sp), sp.field("artifact"))));
                    }
                    var pathValue = field(o, "path", p);
                    var metadata = field(o, "metadata", p);
                    yield new TraceEntry.Variant.Bind(
                            locOpt(field(o, "key_literal", p), p.field("key_literal")),
                            uniqueOpt(field(o, "identity", p), p.field("identity")),
                            uniqueOpt(field(o, "state_id", p), p.field("state_id")),
                            uniqueOpt(field(o, "value_identity", p), p.field("value_identity")),
                            JsonValues.string(field(o, "display", p), p.field("display")),
                            isNull(pathValue) ? Opt.none() : Opt.some(JsonValues.string(pathValue, p.field("path"))),
                            isNull(metadata)
                                    ? Opt.none()
                                    : Opt.some(ArtifactCodecs.ArtifactCodec.fromValue(metadata, p.field("metadata"))),
                            supplements);
                }
                case "scope_use" ->
                    new TraceEntry.Variant.ScopeUse(
                            loc(field(o, "bind", p), p.field("bind")),
                            locOpt(field(o, "key_literal", p), p.field("key_literal")));
                case "call" ->
                    new TraceEntry.Variant.Call(
                            uniqueOpt(field(o, "callee_identity", p), p.field("callee_identity")),
                            ArtifactCodecs.ArtifactCodec.fromValue(field(o, "callee", p), p.field("callee")),
                            locOpt(field(o, "self", p), p.field("self")),
                            loc(field(o, "arg", p), p.field("arg")));
                case "field_def" ->
                    new TraceEntry.Variant.FieldDef(
                            UniqueCodec.fromValue(field(o, "identity", p), p.field("identity")),
                            ConstKeyCodec.fromValue(field(o, "key", p), p.field("key")),
                            locOpt(field(o, "key_literal", p), p.field("key_literal")));
                case "field_use" ->
                    new TraceEntry.Variant.FieldUse(
                            uniqueOpt(field(o, "identity", p), p.field("identity")),
                            ConstKeyCodec.fromValue(field(o, "key", p), p.field("key")),
                            locOpt(field(o, "definition", p), p.field("definition")),
                            locOpt(field(o, "key_literal", p), p.field("key_literal")));
                case "flow" -> {
                    if (o.size() != 1) throw new Json.DeserializationException("one flow kind", p);
                    var flowKind = o.keys().get(0);
                    var fp = p.field(flowKind);
                    var flowValue = o.getOpt(flowKind).optUnwrap();
                    TraceFlow flow = switch (flowKind) {
                        case "exit" -> new TraceFlow.Exit(loc(flowValue, fp));
                        case "throws" -> new TraceFlow.Throws(locOpt(flowValue, fp));
                        default -> throw new Json.DeserializationException("unknown flow kind '" + flowKind + "'", fp);
                    };
                    yield new TraceEntry.Variant.Flow(flow);
                }
                default -> throw new Json.DeserializationException("unknown trace entry kind '" + kind + "'", p);
            };
            return new TraceEntry(loc, variant);
        }

        private static JsonValue field(IOrderedMap<String, JsonValue> o, String name, Json.FieldPath path) {
            var found = o.getOpt(name);
            if (found.optIsNone()) throw new Json.DeserializationException("missing field '" + name + "'", path);
            return found.optUnwrap();
        }

        private static Opt<Unique> uniqueOpt(JsonValue value, Json.FieldPath path) {
            return isNull(value) ? Opt.none() : Opt.some(UniqueCodec.fromValue(value, path));
        }

        private static boolean isNull(JsonValue value) {
            return switch (value) {
                case JsonValueNull json -> true;
                default -> false;
            };
        }
    }

    public TList<TraceEntry> compileTraceCodecFromValue(JsonValue value) {
        var root = Json.FieldPath.root();
        var o = JsonValues.object(value, root);
        var decoder = new Decoder();
        decoder.locsRead(Decoder.field(o, LOCS, root), root.field(LOCS));
        var rawEntries = JsonValues.array(Decoder.field(o, ENTRIES, root), root.field(ENTRIES));
        var out = new TList<TraceEntry>(rawEntries.size());
        for (int i = 0; i < rawEntries.size(); i++)
            out.add(decoder.entry(rawEntries.get(i), root.field(ENTRIES).index(i)));
        return out;
    }
}
