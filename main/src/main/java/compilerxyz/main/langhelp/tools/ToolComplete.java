package compilerxyz.main.langhelp.tools;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.eval.ArtifactExpr;
import compilerxyz.main.eval.ArtifactTypeMetadataField;
import compilerxyz.main.eval.ArtifactTypeMetadataTyped;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.TraceEntry;
import compilerxyz.main.eval.TypeMetadata;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.gen.GenSourceObjectBuilder;
import compilerxyz.main.gen.codec.ArtifactTypeMetadataFieldCodec;
import compilerxyz.main.gen.codec.ArtifactTypeMetadataTypedCodec;
import compilerxyz.main.gen.codec.ConstKeyCodec;
import compilerxyz.main.gen.codec.SourceModuleCodec;
import compilerxyz.main.langhelp.CacheDamaged;
import compilerxyz.main.langhelp.cache.CacheReal;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.main.safejson.JsonValueArray;
import compilerxyz.main.safejson.JsonValueBoolean;
import compilerxyz.main.safejson.JsonValueNull;
import compilerxyz.main.safejson.JsonValueNumber;
import compilerxyz.main.safejson.JsonValueObject;
import compilerxyz.main.safejson.JsonValueString;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceLiteral;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;
import java.io.IOException;
import java.math.BigDecimal;

public final class ToolComplete implements Tool {
    public static final String KIND_SCOPE = "scope";
    public static final String KIND_MEMBER = "member";
    public static final String KIND_RECORD_KEY = "record_key";

    @Override
    public String toolName() {
        return "complete";
    }

    @Override
    public String toolDescription() {
        return "Offer names at an expression: the bindings in scope, the members of the receiver when the expression"
                + " is a field access or its key, or the keys still missing from a record literal passed to a call"
                + " (nested record literals included; the method record of impl_interface completes through the"
                + " interface named by iface_ref), each with the display text of its type.";
    }

    @Override
    public String toolArgsSchemaJson() {
        return "{\"type\": \"object\", \"properties\": {" + ToolArgs.LOCATION_PROPERTIES
                + "}, \"required\": [\"source\", \"import_state\", \"expr\"]}";
    }

    private static final class Run {
        private final CacheReal cache;
        private final ToolArgs.Location location;
        private final TList<TraceEntry> trace;
        private Opt<TList<TraceEntry>> everyTrace = Opt.none();

        private Run(CacheReal cache, ToolArgs.Location location, TList<TraceEntry> trace) {
            this.cache = cache;
            this.location = location;
            this.trace = trace;
        }

        private boolean here(ArtifactExpr.ArtifactQExprId loc, SourceExpr expr) {
            return loc.source() == location.unit().source().value()
                    && loc.expr().equals(Opt.some(expr.id().value()));
        }

        private JsonValueObject body(Artifact artifact) {
            var data = switch (artifact) {
                case Artifact.Inline artifactVariant -> artifactVariant.body().data();
                case Artifact.Ref artifactVariant -> {
                    var stored = cache.artifactsGet(artifactVariant.id());
                    if (stored.optIsNone()) throw new CacheDamaged("the trace refers to a missing metadata artifact");
                    yield stored.optUnwrap().data();
                }
            };
            return switch (data) {
                case JsonValueObject json -> json;
                case JsonValueArray json -> throw new CacheDamaged("type metadata must be a JSON object");
                case JsonValueString json -> throw new CacheDamaged("type metadata must be a JSON object");
                case JsonValueNumber json -> throw new CacheDamaged("type metadata must be a JSON object");
                case JsonValueBoolean json -> throw new CacheDamaged("type metadata must be a JSON object");
                case JsonValueNull json -> throw new CacheDamaged("type metadata must be a JSON object");
            };
        }

        private Opt<JsonValueObject> typedBody(ArtifactTypeMetadataTyped typed) {
            if (typed.metadata().optIsSome())
                return Opt.some(body(typed.metadata().optUnwrap()));
            if (typed.identity().optIsNone()) return Opt.none();
            if (everyTrace.optIsNone()) {
                var all = new TList<TraceEntry>();
                for (var unit : cache.compilesTraceUnits()) {
                    var other = cache.compilesTraceGet(unit);
                    if (other.optIsSome()) all.addAll(other.optUnwrap());
                }
                everyTrace = Opt.some(all);
            }
            for (var entry : everyTrace.optUnwrap()) {
                Opt<Unique> identity = switch (entry.variant()) {
                    case TraceEntry.Variant.Bind variant ->
                        variant.metadata().optIsSome() ? variant.identity() : Opt.none();
                    case TraceEntry.Variant.Call variant -> variant.calleeIdentity();
                    case TraceEntry.Variant.ScopeUse variant -> Opt.none();
                    case TraceEntry.Variant.FieldDef variant -> Opt.none();
                    case TraceEntry.Variant.FieldUse variant -> Opt.none();
                    case TraceEntry.Variant.Flow variant -> Opt.none();
                };
                if (identity.optIsNone()
                        || !ToolTarget.sameDefinition(
                                identity.optUnwrap(), typed.identity().optUnwrap())) {
                    continue;
                }
                var artifact = switch (entry.variant()) {
                    case TraceEntry.Variant.Bind variant -> variant.metadata().optUnwrap();
                    case TraceEntry.Variant.Call variant -> variant.callee();
                    case TraceEntry.Variant.ScopeUse variant -> throw new IllegalStateException("no identity");
                    case TraceEntry.Variant.FieldDef variant -> throw new IllegalStateException("no identity");
                    case TraceEntry.Variant.FieldUse variant -> throw new IllegalStateException("no identity");
                    case TraceEntry.Variant.Flow variant -> throw new IllegalStateException("no identity");
                };
                return Opt.some(body(artifact));
            }
            return Opt.none();
        }

        private static TList<ArtifactTypeMetadataField> fieldsOf(JsonValueObject body, String... keys) {
            var out = new TList<ArtifactTypeMetadataField>();
            for (var key : keys) {
                var list = body.get(key);
                if (list.optIsNone()) continue;
                switch (list.optUnwrap()) {
                    case JsonValueArray json -> {
                        for (var element : json.elements()) out.add(ArtifactTypeMetadataFieldCodec.fromValue(element));
                    }
                    case JsonValueObject json -> throw new CacheDamaged(key + " must be a list");
                    case JsonValueString json -> throw new CacheDamaged(key + " must be a list");
                    case JsonValueNumber json -> throw new CacheDamaged(key + " must be a list");
                    case JsonValueBoolean json -> throw new CacheDamaged(key + " must be a list");
                    case JsonValueNull json -> throw new CacheDamaged(key + " must be a list");
                }
            }
            return out;
        }

        private Opt<ArtifactTypeMetadataTyped> typedAt(JsonValueObject body, String key) {
            var value = body.get(key);
            if (value.optIsNone()) return Opt.none();
            return Opt.some(ArtifactTypeMetadataTypedCodec.fromValue(value.optUnwrap()));
        }

        private Opt<TraceEntry.Variant.Call> callAt(SourceExpr call) {
            for (var entry : trace) {
                switch (entry.variant()) {
                    case TraceEntry.Variant.Call variant -> {
                        if (here(entry.loc(), call)) return Opt.some(variant);
                    }
                    case TraceEntry.Variant.Bind variant -> {}
                    case TraceEntry.Variant.ScopeUse variant -> {}
                    case TraceEntry.Variant.FieldDef variant -> {}
                    case TraceEntry.Variant.FieldUse variant -> {}
                    case TraceEntry.Variant.Flow variant -> {}
                }
            }
            return Opt.none();
        }

        private Opt<JsonValueObject> memberBody(JsonValueObject body, ConstKey key) {
            for (var field :
                    fieldsOf(body, TypeMetadata.KEY_FIELDS, TypeMetadata.KEY_METHODS, TypeMetadata.KEY_VARIANTS)) {
                if (field.key().equals(key)) return typedBody(field.type());
            }
            return Opt.none();
        }

        private Opt<JsonValueObject> typeBody(SourceExpr expr) {
            return switch (expr.variant()) {
                case SourceExpr.ScopeUse variant -> {
                    Opt<ArtifactExpr.ArtifactQExprId> bind = Opt.none();
                    for (var entry : trace) {
                        switch (entry.variant()) {
                            case TraceEntry.Variant.ScopeUse use -> {
                                if (here(entry.loc(), expr)) bind = Opt.some(use.bind());
                            }
                            case TraceEntry.Variant.Bind use -> {}
                            case TraceEntry.Variant.Call use -> {}
                            case TraceEntry.Variant.FieldDef use -> {}
                            case TraceEntry.Variant.FieldUse use -> {}
                            case TraceEntry.Variant.Flow use -> {}
                        }
                    }
                    if (bind.optIsNone()) yield Opt.none();
                    Opt<JsonValueObject> found = Opt.none();
                    for (var entry : trace) {
                        switch (entry.variant()) {
                            case TraceEntry.Variant.Bind bound -> {
                                if (entry.loc().equals(bind.optUnwrap())
                                        && bound.metadata().optIsSome()) {
                                    found = Opt.some(body(bound.metadata().optUnwrap()));
                                }
                            }
                            case TraceEntry.Variant.ScopeUse bound -> {}
                            case TraceEntry.Variant.Call bound -> {}
                            case TraceEntry.Variant.FieldDef bound -> {}
                            case TraceEntry.Variant.FieldUse bound -> {}
                            case TraceEntry.Variant.Flow bound -> {}
                        }
                    }
                    yield found;
                }
                case SourceExpr.Field variant -> {
                    var key = literalKey(variant.key());
                    if (key.optIsNone()) yield Opt.none();
                    var base = typeBody(variant.base());
                    if (base.optIsNone()) yield Opt.none();
                    yield memberBody(base.optUnwrap(), key.optUnwrap());
                }
                case SourceExpr.Call variant -> returnBody(expr);
                case SourceExpr.Pipe variant -> returnBody(expr);
                case SourceExpr.As variant -> Opt.none();
                case SourceExpr.Bind variant -> Opt.none();
                case SourceExpr.Foreach variant -> Opt.none();
                case SourceExpr.Graft variant -> Opt.none();
                case SourceExpr.If variant -> Opt.none();
                case SourceExpr.Import variant -> Opt.none();
                case SourceExpr.ImportOverride variant -> Opt.none();
                case SourceExpr.RegisterMetadataSupplementer variant -> Opt.none();
                case SourceExpr.Labeled variant -> Opt.none();
                case SourceExpr.Loop variant -> Opt.none();
                case SourceExpr.Literal variant -> Opt.none();
                case SourceExpr.Lower variant -> Opt.none();
                case SourceExpr.Match variant -> Opt.none();
                case SourceExpr.OperatorBinary variant -> Opt.none();
                case SourceExpr.OperatorUnary variant -> Opt.none();
                case SourceExpr.Record variant -> Opt.none();
                case SourceExpr.Return variant -> Opt.none();
                case SourceExpr.Seq variant -> Opt.none();
                case SourceExpr.Set variant -> Opt.none();
                case SourceExpr.Stage variant -> Opt.none();
                case SourceExpr.Try variant -> Opt.none();
                case SourceExpr.Tuple variant -> Opt.none();
            };
        }

        private Opt<JsonValueObject> returnBody(SourceExpr call) {
            var entry = callAt(call);
            if (entry.optIsNone()) return Opt.none();
            var ret = typedAt(body(entry.optUnwrap().callee()), TypeMetadata.KEY_RET);
            if (ret.optIsNone()) return Opt.none();
            return typedBody(ret.optUnwrap());
        }
    }

    private static Opt<ConstKey> literalKey(SourceExpr expr) {
        return switch (expr.variant()) {
            case SourceExpr.Literal variant ->
                switch (variant.value()) {
                    case SourceLiteral.Str literal -> Opt.some(new ConstKey.Str(literal.value()));
                    case SourceLiteral.Bool literal -> Opt.some(new ConstKey.Bool(literal.value()));
                    case SourceLiteral.Number literal -> {
                        var decimal = BigDecimal.valueOf(literal.value());
                        if (decimal.stripTrailingZeros().scale() > 0) yield Opt.none();
                        yield Opt.some(new ConstKey.Int(decimal.toBigIntegerExact()));
                    }
                };
            default -> Opt.none();
        };
    }

    private static boolean pathTo(SourceExpr expr, long id, TList<SourceExpr> path) {
        path.add(expr);
        if (expr.id().value() == id) return true;
        var children = new TList<SourceExpr>();
        switch (expr.variant()) {
            case SourceExpr.As variant -> {
                children.add(variant.base());
                children.add(variant.target());
            }
            case SourceExpr.Bind variant -> {
                children.add(variant.name());
                children.add(variant.value());
            }
            case SourceExpr.Call variant -> {
                children.add(variant.func());
                children.add(variant.arg());
            }
            case SourceExpr.Field variant -> {
                children.add(variant.base());
                children.add(variant.key());
            }
            case SourceExpr.Foreach variant -> {
                children.add(variant.base());
                children.add(variant.elementKey());
                children.add(variant.body());
            }
            case SourceExpr.Graft variant -> children.add(variant.expr());
            case SourceExpr.If variant -> {
                for (var branch : variant.conditions()) {
                    children.add(branch.condition());
                    children.add(branch.body());
                }
                if (variant.fallback().optIsSome())
                    children.add(variant.fallback().optUnwrap());
            }
            case SourceExpr.Import variant -> children.add(variant.arg());
            case SourceExpr.ImportOverride variant -> children.add(variant.body());
            case SourceExpr.RegisterMetadataSupplementer variant -> {
                children.add(variant.key());
                children.add(variant.body());
            }
            case SourceExpr.Labeled variant -> children.add(variant.inner());
            case SourceExpr.Loop variant -> children.add(variant.body());
            case SourceExpr.Literal variant -> {}
            case SourceExpr.Lower variant -> children.add(variant.expr());
            case SourceExpr.Match variant -> {
                children.add(variant.base());
                children.add(variant.elementKey());
                for (var branch : variant.cases()) {
                    children.add(branch.condition());
                    children.add(branch.body());
                }
                if (variant.fallback().optIsSome())
                    children.add(variant.fallback().optUnwrap());
            }
            case SourceExpr.OperatorBinary variant -> {
                children.add(variant.base());
                children.add(variant.reference());
            }
            case SourceExpr.OperatorUnary variant -> children.add(variant.base());
            case SourceExpr.Pipe variant -> {
                children.add(variant.self());
                children.add(variant.func());
                children.add(variant.arg());
            }
            case SourceExpr.Record variant -> {
                for (var entry : variant.entries()) {
                    children.add(entry.key());
                    children.add(entry.value());
                }
            }
            case SourceExpr.Return variant -> {
                if (variant.value().optIsSome()) children.add(variant.value().optUnwrap());
            }
            case SourceExpr.ScopeUse variant -> children.add(variant.key());
            case SourceExpr.Seq variant -> children.addAll(variant.exprs());
            case SourceExpr.Set variant -> {
                children.add(variant.base());
                children.add(variant.value());
            }
            case SourceExpr.Stage variant -> children.add(variant.expr());
            case SourceExpr.Try variant -> {
                children.add(variant.body());
                if (variant.catchClause().optIsSome()) {
                    children.add(variant.catchClause().optUnwrap().bindingName());
                    children.add(variant.catchClause().optUnwrap().exceptionType());
                    children.add(variant.catchClause().optUnwrap().body());
                }
                if (variant.finallyBlock().optIsSome())
                    children.add(variant.finallyBlock().optUnwrap());
            }
            case SourceExpr.Tuple variant -> children.addAll(variant.exprs());
        }
        for (var child : children) {
            if (pathTo(child, id, path)) return true;
        }
        path.removeLast();
        return false;
    }

    private static JsonValue completion(ConstKey key, String display, String kind) {
        var item = new TOrderedMap<String, JsonValue>();
        item.put("key", ConstKeyCodec.toValue(key));
        item.put("label", new JsonValueString(key.constKeyToCanonical()));
        item.put("display", new JsonValueString(display));
        item.put("kind", new JsonValueString(kind));
        return new JsonValueObject(item);
    }

    private static Result<ToolResult, String> report(
            ToolArgs.Location location, TList<JsonValue> completions, Opt<String> uncovered) {
        var uncoveredJson = new TList<JsonValue>();
        if (uncovered.optIsSome()) {
            var item = new TOrderedMap<String, JsonValue>();
            item.put("location", ToolArgs.locationJson(location.spec(), Opt.some(location.expr())));
            item.put("reason", new JsonValueString(uncovered.optUnwrap()));
            uncoveredJson.add(new JsonValueObject(item));
        }
        var report = new TOrderedMap<String, JsonValue>();
        report.put("completions", new JsonValueArray(completions));
        report.put("uncovered", new JsonValueArray(uncoveredJson));
        return Result.ok(new ToolResult(new TList<>(), new JsonValueObject(report)));
    }

    private static TList<JsonValue> members(JsonValueObject body, TList<ConstKey> except, String kind) {
        var out = new TList<JsonValue>();
        for (var field :
                Run.fieldsOf(body, TypeMetadata.KEY_FIELDS, TypeMetadata.KEY_METHODS, TypeMetadata.KEY_VARIANTS)) {
            if (except.contains(field.key())) continue;
            out.add(completion(field.key(), field.type().display(), kind));
        }
        return out;
    }

    @Override
    public Result<ToolResult, String> toolRun(CacheReal cache, JsonValueObject args) {
        ToolArgs.Location location;
        switch (ToolArgs.location(cache, args)) {
            case Result.Err<ToolArgs.Location, String> result -> {
                return Result.err(result.error());
            }
            case Result.Ok<ToolArgs.Location, String> result -> location = result.value();
        }
        var traceOpt = cache.compilesTraceGet(location.unit());
        if (traceOpt.optIsNone()) return Result.err("the source has no trace under that compile config");
        var run = new Run(cache, location, traceOpt.optUnwrap());
        TList<SourceExpr> roots;
        switch (cache.sourcesGetText(location.spec())) {
            case Result.Err<String, String> text -> {
                return Result.err("cannot read " + location.spec().sourceSpecAbsoluteSpecKey() + ": " + text.error());
            }
            case Result.Ok<String, String> text -> {
                try {
                    roots = switch (SourceModuleCodec.deserialize(text.value())) {
                        case SourceModule.V1 module -> module.exprs();
                    };
                } catch (IOException e) {
                    return Result.err(
                            location.spec().sourceSpecAbsoluteSpecKey() + " is not a module: " + e.getMessage());
                }
            }
        }
        var path = new TList<SourceExpr>();
        for (var root : roots) {
            if (pathTo(root, location.expr(), path)) break;
        }
        if (path.isEmpty()) return Result.err("no expression " + location.expr() + " in the module");
        var target = path.get(path.size() - 1);
        var parent = path.size() >= 2 ? Opt.some(path.get(path.size() - 2)) : Opt.<SourceExpr>none();
        Opt<SourceExpr> receiver = Opt.none();
        var recordIndex = -1;
        if (parent.optIsSome()) {
            switch (parent.optUnwrap().variant()) {
                case SourceExpr.Field variant -> {
                    if (variant.key().id().equals(target.id())) receiver = Opt.some(variant.base());
                }
                case SourceExpr.Record variant -> {
                    for (var entry : variant.entries()) {
                        if (entry.key().id().equals(target.id())) recordIndex = path.size() - 2;
                    }
                }
                default -> {}
            }
        }
        if (receiver.optIsNone() && recordIndex < 0) {
            switch (target.variant()) {
                case SourceExpr.Field variant -> receiver = Opt.some(variant.base());
                case SourceExpr.Record variant -> recordIndex = path.size() - 1;
                default -> {}
            }
        }
        if (receiver.optIsSome()) {
            var body = run.typeBody(receiver.optUnwrap());
            if (body.optIsNone()) {
                return report(location, new TList<>(), Opt.some("the receiver's type is not known from the trace"));
            }
            return report(location, members(body.optUnwrap(), new TList<>(), KIND_MEMBER), Opt.none());
        }
        if (recordIndex >= 0) {
            var record = path.get(recordIndex);
            var present = new TList<ConstKey>();
            switch (record.variant()) {
                case SourceExpr.Record variant -> {
                    for (var recordEntry : variant.entries()) {
                        var key = literalKey(recordEntry.key());
                        if (key.optIsSome()) present.add(key.optUnwrap());
                    }
                }
                default -> throw new IllegalStateException("record completion at a non-record expression");
            }
            Opt<SourceExpr> implementing = Opt.none();
            implRule:
            {
                if (recordIndex < 3) break implRule;
                var literal = path.get(recordIndex);
                var mapCall = path.get(recordIndex - 1);
                var argRecord = path.get(recordIndex - 2);
                var implCall = path.get(recordIndex - 3);
                var wrapsLiteral = switch (mapCall.variant()) {
                    case SourceExpr.Call variant -> variant.arg().id().equals(literal.id());
                    default -> false;
                };
                if (!wrapsLiteral) break implRule;
                Opt<SourceExpr> ifaceRef = Opt.none();
                var underRecordKey = false;
                switch (argRecord.variant()) {
                    case SourceExpr.Record variant -> {
                        for (var entry : variant.entries()) {
                            var key = literalKey(entry.key());
                            if (key.optIsNone()) continue;
                            if (key.optUnwrap().equals(new ConstKey.Str("record"))
                                    && entry.value().id().equals(mapCall.id())) {
                                underRecordKey = true;
                            }
                            if (key.optUnwrap().equals(new ConstKey.Str("iface_ref"))) {
                                ifaceRef = Opt.some(entry.value());
                            }
                        }
                    }
                    default -> {}
                }
                if (!underRecordKey || ifaceRef.optIsNone()) break implRule;
                Opt<SourceExpr> func = switch (implCall.variant()) {
                    case SourceExpr.Call variant ->
                        variant.arg().id().equals(argRecord.id()) ? Opt.some(variant.func()) : Opt.none();
                    default -> Opt.none();
                };
                if (func.optIsNone()) break implRule;
                var key = switch (func.optUnwrap().variant()) {
                    case SourceExpr.Field variant -> literalKey(variant.key());
                    default -> Opt.<ConstKey>none();
                };
                if (key.optIsNone() || !key.optUnwrap().equals(new ConstKey.Str("impl_interface"))) break implRule;
                var builder = GenSourceObjectBuilder.dynamicType().identity();
                for (var entry : run.trace) {
                    switch (entry.variant()) {
                        case TraceEntry.Variant.FieldUse variant -> {
                            if (run.here(entry.loc(), func.optUnwrap())
                                    && variant.identity().optIsSome()
                                    && ToolTarget.sameDefinition(
                                            variant.identity().optUnwrap(), builder)) {
                                implementing = ifaceRef;
                                break implRule;
                            }
                        }
                        case TraceEntry.Variant.Bind variant -> {}
                        case TraceEntry.Variant.ScopeUse variant -> {}
                        case TraceEntry.Variant.Call variant -> {}
                        case TraceEntry.Variant.FieldDef variant -> {}
                        case TraceEntry.Variant.Flow variant -> {}
                    }
                }
            }
            if (implementing.optIsSome()) {
                var iface = run.typeBody(implementing.optUnwrap());
                var denotes = iface.optIsNone()
                        ? Opt.<ArtifactTypeMetadataTyped>none()
                        : run.typedAt(iface.optUnwrap(), TypeMetadata.KEY_DENOTES);
                var ifaceBody = denotes.optIsNone() ? Opt.<JsonValueObject>none() : run.typedBody(denotes.optUnwrap());
                if (ifaceBody.optIsNone()) {
                    return report(
                            location,
                            new TList<>(),
                            Opt.some("the interface implemented here is not known from the trace"));
                }
                return report(location, members(ifaceBody.optUnwrap(), present, KIND_RECORD_KEY), Opt.none());
            }
            var descent = new TList<ConstKey>();
            var current = record;
            Opt<SourceExpr> call = Opt.none();
            var pipe = false;
            for (int i = recordIndex - 1; i >= 0; i--) {
                var ancestor = path.get(i);
                var next = Opt.<SourceExpr>none();
                switch (ancestor.variant()) {
                    case SourceExpr.Record variant -> {
                        for (var entry : variant.entries()) {
                            if (!entry.value().id().equals(current.id())) continue;
                            var key = literalKey(entry.key());
                            if (key.optIsNone()) {
                                return report(
                                        location,
                                        new TList<>(),
                                        Opt.some("a record key between this literal and the call is not a literal"));
                            }
                            descent.add(key.optUnwrap());
                            next = Opt.some(ancestor);
                        }
                    }
                    case SourceExpr.Call variant -> {
                        if (variant.arg().id().equals(current.id())) call = Opt.some(ancestor);
                    }
                    case SourceExpr.Pipe variant -> {
                        if (variant.arg().id().equals(current.id())) {
                            call = Opt.some(ancestor);
                            pipe = true;
                        }
                    }
                    default -> {}
                }
                if (call.optIsSome()) break;
                if (next.optIsNone()) {
                    return report(location, new TList<>(), Opt.some("the record literal is not an argument of a call"));
                }
                current = next.optUnwrap();
            }
            if (call.optIsNone()) {
                return report(location, new TList<>(), Opt.some("the record literal is not an argument of a call"));
            }
            var entry = run.callAt(call.optUnwrap());
            if (entry.optIsNone()) {
                return report(
                        location,
                        new TList<>(),
                        Opt.some("the call was not evaluated or its callee's type has no metadata"));
            }
            var param = run.typedAt(run.body(entry.optUnwrap().callee()), TypeMetadata.KEY_PARAM);
            if (param.optIsNone()) {
                return report(location, new TList<>(), Opt.some("the callee's metadata names no parameter"));
            }
            var body = run.typedBody(param.optUnwrap());
            for (int i = descent.size() - 1; i >= 0; i--) {
                if (body.optIsNone()) break;
                body = run.memberBody(body.optUnwrap(), descent.get(i));
            }
            if (body.optIsNone()) {
                return report(
                        location, new TList<>(), Opt.some("the parameter's type has no metadata for this literal"));
            }
            if (pipe && descent.isEmpty()) present.add(new ConstKey.Str("self"));
            return report(location, members(body.optUnwrap(), present, KIND_RECORD_KEY), Opt.none());
        }
        var displays = new TOrderedMap<Long, String>();
        for (var entry : run.trace) {
            switch (entry.variant()) {
                case TraceEntry.Variant.Bind variant -> {
                    if (entry.loc().source() == location.unit().source().value()
                            && entry.loc().expr().optIsSome()) {
                        displays.put(entry.loc().expr().optUnwrap(), variant.display());
                    }
                }
                case TraceEntry.Variant.ScopeUse variant -> {}
                case TraceEntry.Variant.Call variant -> {}
                case TraceEntry.Variant.FieldDef variant -> {}
                case TraceEntry.Variant.FieldUse variant -> {}
                case TraceEntry.Variant.Flow variant -> {}
            }
        }
        var names = new TOrderedMap<ConstKey, String>();
        for (int level = -1; level < path.size() - 1; level++) {
            var siblings = level < 0
                    ? roots
                    : switch (path.get(level).variant()) {
                        case SourceExpr.Seq variant -> variant.exprs();
                        default -> new TList<SourceExpr>();
                    };
            var child = path.get(level + 1);
            for (var sibling : siblings) {
                if (sibling.id().equals(child.id())) break;
                switch (sibling.variant()) {
                    case SourceExpr.Bind variant -> {
                        var key = literalKey(variant.name());
                        var display = displays.getOpt(sibling.id().value());
                        if (key.optIsSome() && display.optIsSome()) names.put(key.optUnwrap(), display.optUnwrap());
                    }
                    default -> {}
                }
            }
        }
        var completions = new TList<JsonValue>();
        for (var name : names.entrySet()) completions.add(completion(name.getKey(), name.getValue(), KIND_SCOPE));
        return report(location, completions, Opt.none());
    }
}
