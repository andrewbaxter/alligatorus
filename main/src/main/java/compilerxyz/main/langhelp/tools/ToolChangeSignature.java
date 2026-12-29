package compilerxyz.main.langhelp.tools;

import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.TraceEntry;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.gen.GenDefinitionSetBuilder;
import compilerxyz.main.gen.codec.SourceExprCodec;
import compilerxyz.main.langhelp.CacheView;
import compilerxyz.main.safejson.Json;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.main.safejson.JsonValueArray;
import compilerxyz.main.safejson.JsonValueBoolean;
import compilerxyz.main.safejson.JsonValueNull;
import compilerxyz.main.safejson.JsonValueNumber;
import compilerxyz.main.safejson.JsonValueNumberInt;
import compilerxyz.main.safejson.JsonValueObject;
import compilerxyz.main.safejson.JsonValueString;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceLiteral;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;

public final class ToolChangeSignature implements Tool {
    @Override
    public String toolName() {
        return "change_signature";
    }

    @Override
    public String toolDescription() {
        return "Rewrite the parameter record of a definition set function: the new parameter list, in order, names"
                + " each parameter and either carries it over from an existing one (`from`, renaming it when the"
                + " names differ) or adds it with a type expression and the argument expression every call site"
                + " passes. Parameters left out are removed; refused when the body still reads one. The"
                + " declaration, the body's reads and every compiled call site passing a record literal are"
                + " rewritten; other call sites are reported.";
    }

    @Override
    public String toolArgsSchemaJson() {
        return "{\"type\": \"object\", \"properties\": {" + ToolArgs.LOCATION_PROPERTIES
                + ", \"parameters\": {\"type\": \"array\", \"description\": \"the new parameters, in order\","
                + " \"items\": {\"type\": \"object\", \"properties\": {"
                + "\"name\": {\"type\": \"string\"},"
                + " \"from\": {\"type\": \"string\", \"description\": \"the existing parameter this one carries over\"},"
                + " \"type\": {\"description\": \"expression JSON of the parameter type (new parameters)\"},"
                + " \"argument\": {\"description\": \"expression JSON every call site passes (new parameters)\"}},"
                + " \"required\": [\"name\"]}}},"
                + " \"required\": [\"source\", \"import_state\", \"expr\", \"parameters\"]}";
    }

    private record Param(String name, Opt<String> from, Opt<SourceExpr> type, Opt<SourceExpr> argument) {}

    private static JsonValue withIds(JsonValue value) {
        return switch (value) {
            case JsonValueObject json -> {
                var out = new TOrderedMap<String, JsonValue>();
                if (json.get("variant").optIsSome() && json.get("id").optIsNone()) {
                    out.put("id", new JsonValueNumberInt(ToolModule.FRESH_ID));
                }
                for (var key : json.keys()) {
                    out.put(
                            key,
                            ToolModule.jsonExprField(key, json.get(key).optUnwrap(), ToolChangeSignature::withIds));
                }
                yield new JsonValueObject(out);
            }
            case JsonValueArray json -> {
                var out = new TList<JsonValue>(json.len());
                for (var element : json.elements()) out.add(withIds(element));
                yield new JsonValueArray(out);
            }
            case JsonValueString json -> value;
            case JsonValueNumber json -> value;
            case JsonValueBoolean json -> value;
            case JsonValueNull json -> value;
        };
    }

    private static Result<Opt<SourceExpr>, String> expression(JsonValueObject holder, String key, String what) {
        var value = holder.get(key);
        if (value.optIsNone()) return Result.ok(Opt.none());
        try {
            return Result.ok(Opt.some(SourceExprCodec.fromValue(withIds(value.optUnwrap()))));
        } catch (Json.DeserializationException e) {
            return Result.err(what + " is not an expression: " + e.getMessage());
        }
    }

    private static void argFields(SourceExpr expr, TList<SourceExpr> roots, TList<SourceExpr> out) {
        switch (expr.variant()) {
            case SourceExpr.Field variant -> {
                var isArg = switch (ToolModule.unannotated(variant.base()).variant()) {
                    case SourceExpr.ScopeUse base ->
                        ToolModule.literalKey(base.key())
                                        .equals(Opt.some(new ConstKey.Str(ToolExtractFunction.KEY_ARG)))
                                && ToolModule.literalKey(variant.key()).optIsSome()
                                && ToolModule.resolve(
                                                roots,
                                                ToolModule.pathTo(
                                                        roots,
                                                        ToolModule.unannotated(variant.base())
                                                                .id()
                                                                .value()),
                                                new ConstKey.Str(ToolExtractFunction.KEY_ARG))
                                        .optIsNone();
                    default -> false;
                };
                if (isArg) out.add(expr);
            }
            default -> {}
        }
        for (var child : ToolModule.children(expr)) argFields(child, roots, out);
    }

    private static Opt<SourceExpr> builderCall(TList<TraceEntry> trace, long source, SourceExpr annotated) {
        var candidate = ToolModule.unannotated(annotated);
        return switch (candidate.variant()) {
            case SourceExpr.Call variant ->
                switch (ToolModule.unannotated(variant.func()).variant()) {
                    case SourceExpr.Field func -> {
                        if (!ToolModule.literalKey(func.key())
                                .equals(Opt.some(new ConstKey.Str(ToolExtractFunction.KEY_FUNC)))) yield Opt.none();
                        var setIdentity = GenDefinitionSetBuilder.dynamicType().identity();
                        for (var entry : trace) {
                            if (entry.loc().source() != source
                                    || !entry.loc()
                                            .expr()
                                            .equals(Opt.some(ToolModule.unannotated(variant.func())
                                                    .id()
                                                    .value()))) continue;
                            switch (entry.variant()) {
                                case TraceEntry.Variant.FieldUse use -> {
                                    if (use.identity().optIsSome()
                                            && ToolTarget.sameDefinition(
                                                    use.identity().optUnwrap(), setIdentity)) {
                                        yield Opt.some(candidate);
                                    }
                                }
                                default -> {}
                            }
                        }
                        yield Opt.none();
                    }
                    default -> Opt.none();
                };
            default -> Opt.none();
        };
    }

    @Override
    public Result<ToolResult, String> toolRun(CacheView cache, JsonValueObject args) {
        ToolArgs.Location location;
        switch (ToolArgs.location(cache, args)) {
            case Result.Err<ToolArgs.Location, String> result -> {
                return Result.err(result.error());
            }
            case Result.Ok<ToolArgs.Location, String> result -> location = result.value();
        }
        var parametersOpt = args.get("parameters");
        if (parametersOpt.optIsNone()) return Result.err("missing argument: parameters");
        var params = new TList<Param>();
        switch (parametersOpt.optUnwrap()) {
            case JsonValueArray list -> {
                for (var element : list.elements()) {
                    switch (element) {
                        case JsonValueObject item -> {
                            var name = ToolArgs.string(item, "name");
                            if (name.optIsNone()) return Result.err("every parameter needs a string name");
                            Opt<SourceExpr> type;
                            Opt<SourceExpr> argument;
                            switch (expression(item, "type", "the type of " + name.optUnwrap())) {
                                case Result.Err<Opt<SourceExpr>, String> result -> {
                                    return Result.err(result.error());
                                }
                                case Result.Ok<Opt<SourceExpr>, String> result -> type = result.value();
                            }
                            switch (expression(item, "argument", "the argument of " + name.optUnwrap())) {
                                case Result.Err<Opt<SourceExpr>, String> result -> {
                                    return Result.err(result.error());
                                }
                                case Result.Ok<Opt<SourceExpr>, String> result -> argument = result.value();
                            }
                            var from = ToolArgs.string(item, "from");
                            if (from.optIsNone() && (type.optIsNone() || argument.optIsNone())) {
                                return Result.err("the new parameter " + name.optUnwrap()
                                        + " needs a type and an argument expression");
                            }
                            params.add(new Param(name.optUnwrap(), from, type, argument));
                        }
                        default -> {
                            return Result.err("parameters must be objects");
                        }
                    }
                }
            }
            default -> {
                return Result.err("parameters must be an array");
            }
        }
        for (int i = 0; i < params.size(); i++) {
            for (int j = 0; j < i; j++) {
                if (params.get(i).name().equals(params.get(j).name())) {
                    return Result.err("the parameter name " + params.get(i).name() + " is given twice");
                }
                if (params.get(i).from().optIsSome()
                        && params.get(i).from().equals(params.get(j).from())) {
                    return Result.err("the parameter " + params.get(i).from().optUnwrap() + " is carried over twice");
                }
            }
        }
        var traceOpt = cache.cacheViewTrace(location.unit());
        if (traceOpt.optIsNone()) return Result.err("the source has no trace under that compile config");
        var trace = traceOpt.optUnwrap();
        var source = location.unit().source().value();
        TList<SourceExpr> roots;
        switch (ToolModule.roots(cache, location.spec())) {
            case Result.Err<TList<SourceExpr>, String> loaded -> {
                return Result.err(loaded.error());
            }
            case Result.Ok<TList<SourceExpr>, String> loaded -> roots = loaded.value();
        }
        var path = ToolModule.pathTo(roots, location.expr());
        if (path.isEmpty()) return Result.err("no expression " + location.expr() + " in the module");
        Opt<SourceExpr> creation = Opt.none();
        for (int i = path.size() - 1; i >= 0 && creation.optIsNone(); i--) {
            var ancestor = path.get(i);
            for (var entry : trace) {
                if (entry.loc().source() != source
                        || !entry.loc().expr().equals(Opt.some(ancestor.id().value()))) continue;
                switch (entry.variant()) {
                    case TraceEntry.Variant.Call variant -> {
                        if (variant.calleeIdentity().optIsNone()) continue;
                        switch (variant.calleeIdentity().optUnwrap()) {
                            case Unique.Source identity -> {
                                var loc = identity.creation().loc();
                                if (loc.source().value() != source || loc.expr().optIsNone()) {
                                    return Result.err("the function is defined in another module");
                                }
                                var creationPath =
                                        ToolModule.pathTo(roots, loc.expr().optUnwrap());
                                if (creationPath.isEmpty()) {
                                    return Result.err("the function's declaration is no longer in the module");
                                }
                                creation = Opt.some(creationPath.get(creationPath.size() - 1));
                            }
                            case Unique.Builtin identity -> {}
                        }
                    }
                    default -> {}
                }
            }
            if (creation.optIsSome()) break;
            creation = builderCall(trace, source, ancestor);
            if (creation.optIsSome()) break;
            switch (ancestor.variant()) {
                case SourceExpr.Bind variant -> creation = builderCall(trace, source, variant.value());
                case SourceExpr.Call variant -> {
                    var ancestorPath = new TList<SourceExpr>();
                    for (int j = 0; j <= i; j++) ancestorPath.add(path.get(j));
                    Opt<ConstKey> builder =
                            switch (ToolModule.unannotated(variant.func()).variant()) {
                                case SourceExpr.Field func ->
                                    ToolModule.literalKey(func.key())
                                                    .equals(Opt.some(new ConstKey.Str(ToolExtractFunction.KEY_IMPL)))
                                            ? switch (ToolModule.unannotated(func.base())
                                                    .variant()) {
                                                case SourceExpr.ScopeUse base -> ToolModule.literalKey(base.key());
                                                default -> Opt.<ConstKey>none();
                                            }
                                            : Opt.<ConstKey>none();
                                default -> Opt.none();
                            };
                    if (builder.optIsNone()) continue;
                    var bind = ToolModule.resolve(roots, ancestorPath, builder.optUnwrap());
                    if (bind.optIsNone()) continue;
                    var bindPath = ToolModule.pathTo(roots, bind.optUnwrap());
                    switch (bindPath.get(bindPath.size() - 1).variant()) {
                        case SourceExpr.Bind bound -> creation = builderCall(trace, source, bound.value());
                        default -> {}
                    }
                }
                default -> {}
            }
        }
        if (creation.optIsNone()) {
            return Result.err("the expression is not a definition set function's declaration, impl or call");
        }
        var creationPath = ToolModule.pathTo(roots, creation.optUnwrap().id().value());
        if (creationPath.size() < 2) return Result.err("the function builder is not bound to a name");
        var builderBind = ToolModule.pathParent(creationPath).optUnwrap();
        Opt<ConstKey> builderName = switch (builderBind.variant()) {
            case SourceExpr.Bind variant ->
                ToolModule.unannotated(variant.value())
                                .id()
                                .equals(creation.optUnwrap().id())
                        ? ToolModule.literalKey(variant.name())
                        : Opt.none();
            default -> Opt.none();
        };
        if (builderName.optIsNone()) return Result.err("the function builder is not bound to a name");
        var builderPath = ToolModule.pathThrough(creationPath, builderBind);
        var builderContainer = ToolModule.containerOf(roots, builderPath);
        if (builderContainer.optIsNone()) return Result.err("the function builder is not a statement");
        var builderParent = ToolModule.pathParent(builderPath);
        var declarationSiblings = builderParent.optIsNone()
                ? roots
                : switch (builderParent.optUnwrap().variant()) {
                    case SourceExpr.Seq variant -> variant.exprs();
                    default -> throw new IllegalStateException("containerOf yielded a non-sequence");
                };
        var implOpt = ToolInlineFunction.implStatement(
                trace, source, declarationSiblings, builderContainer.optUnwrap().index(), builderName.optUnwrap());
        if (implOpt.optIsNone()) return Result.err("the function has no impl statement after its declaration");
        var implRecord = switch (implOpt.optUnwrap().variant()) {
            case SourceExpr.Call variant -> ToolModule.unannotated(variant.arg());
            default -> throw new IllegalStateException("implStatement yielded a non-call");
        };
        var argTypeOpt = ToolExtractFunction.entryValue(implRecord, ToolExtractFunction.KEY_ARG);
        if (argTypeOpt.optIsNone()) return Result.err("the impl record has no arg entry");
        var argType = ToolModule.unannotated(argTypeOpt.optUnwrap());
        var oldParams = new TOrderedMap<String, SourceExpr.RecordEntry>();
        switch (argType.variant()) {
            case SourceExpr.Record variant -> {
                for (var entry : variant.entries()) {
                    var key = ToolModule.literalKey(entry.key());
                    if (key.optIsNone()) return Result.err("a parameter key is not a literal");
                    switch (key.optUnwrap()) {
                        case ConstKey.Str str -> oldParams.put(str.value(), entry);
                        default -> {
                            return Result.err("a parameter key is not a string");
                        }
                    }
                }
            }
            default -> {
                return Result.err("the function's parameters are not a record literal");
            }
        }
        for (var param : params) {
            if (param.from().optIsSome()
                    && oldParams.getOpt(param.from().optUnwrap()).optIsNone()) {
                return Result.err("there is no parameter " + param.from().optUnwrap() + " to carry over");
            }
        }
        var bodyOpt = ToolExtractFunction.entryValue(implRecord, ToolExtractFunction.KEY_IMPL_BODY);
        if (bodyOpt.optIsNone()) return Result.err("the impl record has no impl_body entry");
        var fields = new TList<SourceExpr>();
        argFields(bodyOpt.optUnwrap(), roots, fields);
        var edits = new TList<ToolEdit>();
        for (var old : oldParams.keySet()) {
            Opt<String> renamedTo = Opt.none();
            for (var param : params) {
                if (param.from().equals(Opt.some(old))) renamedTo = Opt.some(param.name());
            }
            for (var field : fields) {
                var key = switch (field.variant()) {
                    case SourceExpr.Field variant -> variant.key();
                    default -> throw new IllegalStateException("argFields yielded a non-field");
                };
                if (!ToolModule.literalKey(key).equals(Opt.some(new ConstKey.Str(old)))) continue;
                if (renamedTo.optIsNone()) {
                    return Result.err("the parameter " + old + " is removed but still read at expression "
                            + field.id().value());
                }
                if (!renamedTo.optUnwrap().equals(old)) {
                    edits.add(new ToolEdit(
                            location.spec(),
                            Opt.some(ToolModule.unannotated(key).id().value()),
                            ToolRename.LITERAL_PATH,
                            new JsonValueString(renamedTo.optUnwrap())));
                }
            }
        }
        var declarationEntries = new TList<SourceExpr.RecordEntry>();
        for (var param : params) {
            if (param.from().optIsSome()) {
                var old = oldParams.getOpt(param.from().optUnwrap()).optUnwrap();
                declarationEntries.add(new SourceExpr.RecordEntry(
                        ToolModule.annotatedMap(
                                old.key(),
                                key -> new SourceExpr(
                                        key.id(), new SourceExpr.Literal(new SourceLiteral.Str(param.name())))),
                        old.value()));
            } else {
                declarationEntries.add(new SourceExpr.RecordEntry(
                        ToolModule.freshStr(param.name()), param.type().optUnwrap()));
            }
        }
        edits.add(new ToolEdit(
                location.spec(),
                Opt.some(argType.id().value()),
                "",
                ToolModule.copy(new SourceExpr(argType.id(), new SourceExpr.Record(declarationEntries)), true)));
        var uncovered = new TList<JsonValue>();
        var callSites = 0;
        var modules = new TOrderedMap<Long, TList<SourceExpr>>();
        modules.put(source, roots);
        for (var unit : cache.cacheViewTraceUnits()) {
            var other = cache.cacheViewTrace(unit);
            if (other.optIsNone()) continue;
            for (var entry : other.optUnwrap()) {
                var isCall = switch (entry.variant()) {
                    case TraceEntry.Variant.Call variant ->
                        variant.calleeIdentity().optIsSome()
                                && switch (variant.calleeIdentity().optUnwrap()) {
                                    case Unique.Source identity ->
                                        identity.creation().loc().source().value() == source
                                                && identity.creation()
                                                        .loc()
                                                        .expr()
                                                        .equals(Opt.some(creation.optUnwrap()
                                                                .id()
                                                                .value()));
                                    case Unique.Builtin identity -> false;
                                };
                    default -> false;
                };
                if (!isCall || entry.loc().expr().optIsNone()) continue;
                var spec = ToolTarget.specOf(cache, entry.loc().source());
                var reason = Opt.<String>none();
                switch (spec) {
                    case SourceSpecAbsolute.Local sourceSpecAbsolute -> {}
                    case SourceSpecAbsolute.Remote sourceSpecAbsolute ->
                        reason = Opt.some("the call is in a remote source");
                    case SourceSpecAbsolute.Virtual sourceSpecAbsolute ->
                        reason = Opt.some("the call is in a virtual source");
                }
                if (reason.optIsNone() && modules.getOpt(entry.loc().source()).optIsNone()) {
                    switch (ToolModule.roots(cache, spec)) {
                        case Result.Err<TList<SourceExpr>, String> loaded -> reason = Opt.some(loaded.error());
                        case Result.Ok<TList<SourceExpr>, String> loaded ->
                            modules.put(entry.loc().source(), loaded.value());
                    }
                }
                Opt<SourceExpr> argument = Opt.none();
                if (reason.optIsNone()) {
                    var callPath = ToolModule.pathTo(
                            modules.getOpt(entry.loc().source()).optUnwrap(),
                            entry.loc().expr().optUnwrap());
                    if (callPath.isEmpty()) {
                        reason = Opt.some("the call is no longer in the module");
                    } else {
                        argument = switch (callPath.get(callPath.size() - 1).variant()) {
                            case SourceExpr.Call variant -> Opt.some(ToolModule.unannotated(variant.arg()));
                            default -> Opt.none();
                        };
                        if (argument.optIsNone()) reason = Opt.some("the call is a pipe, not a plain call");
                    }
                }
                var oldArguments = new TOrderedMap<String, SourceExpr.RecordEntry>();
                if (reason.optIsNone()) {
                    switch (argument.optUnwrap().variant()) {
                        case SourceExpr.Record variant -> {
                            for (var recordEntry : variant.entries()) {
                                var key = ToolModule.literalKey(recordEntry.key());
                                switch (key) {
                                    case Opt.Some<ConstKey> opt -> {
                                        switch (opt.value()) {
                                            case ConstKey.Str str -> oldArguments.put(str.value(), recordEntry);
                                            default -> reason = Opt.some("an argument key is not a string");
                                        }
                                    }
                                    case Opt.None<ConstKey> opt ->
                                        reason = Opt.some("an argument key is not a literal");
                                }
                            }
                        }
                        default -> reason = Opt.some("the argument is not a record literal");
                    }
                }
                if (reason.optIsSome()) {
                    var item = new TOrderedMap<String, JsonValue>();
                    item.put("location", ToolArgs.locationJson(spec, entry.loc().expr()));
                    item.put("reason", new JsonValueString(reason.optUnwrap()));
                    uncovered.add(new JsonValueObject(item));
                    continue;
                }
                var entries = new TList<SourceExpr.RecordEntry>();
                for (var param : params) {
                    if (param.from().optIsSome()) {
                        var old = oldArguments.getOpt(param.from().optUnwrap());
                        if (old.optIsNone()) continue;
                        entries.add(new SourceExpr.RecordEntry(
                                ToolModule.annotatedMap(
                                        old.optUnwrap().key(),
                                        key -> new SourceExpr(
                                                key.id(), new SourceExpr.Literal(new SourceLiteral.Str(param.name())))),
                                old.optUnwrap().value()));
                    } else {
                        entries.add(new SourceExpr.RecordEntry(
                                ToolModule.freshStr(param.name()),
                                ToolModule.freshCopy(param.argument().optUnwrap())));
                    }
                }
                edits.add(new ToolEdit(
                        spec,
                        Opt.some(argument.optUnwrap().id().value()),
                        "",
                        ToolModule.copy(
                                new SourceExpr(argument.optUnwrap().id(), new SourceExpr.Record(entries)), true)));
                callSites++;
            }
        }
        var names = new TList<JsonValue>();
        for (var param : params) names.add(new JsonValueString(param.name()));
        var report = new TOrderedMap<String, JsonValue>();
        report.put("parameters", new JsonValueArray(names));
        report.put("call_sites", new JsonValueNumberInt(callSites));
        report.put("uncovered", new JsonValueArray(uncovered));
        return Result.ok(new ToolResult(edits, new JsonValueObject(report)));
    }
}
