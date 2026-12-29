package compilerxyz.main.langhelp.tools;

import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.TraceEntry;
import compilerxyz.main.eval.TraceFlow;
import compilerxyz.main.gen.GenSourceFuncResult;
import compilerxyz.main.langhelp.CacheView;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.main.safejson.JsonValueArray;
import compilerxyz.main.safejson.JsonValueNull;
import compilerxyz.main.safejson.JsonValueObject;
import compilerxyz.main.safejson.JsonValueString;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;

public final class ToolExtractFunction implements Tool {
    public static final String KEY_ARG = "arg";
    public static final String KEY_RET = "ret";
    public static final String KEY_IMPL_BODY = "impl_body";
    public static final String KEY_EXCEPTION_TYPE = "exception_type";
    public static final String KEY_FUNC = "func";
    public static final String KEY_IMPL = "impl";
    public static final String KEY_DESCRIPTION = "description";

    @Override
    public String toolName() {
        return "extract_function";
    }

    @Override
    public String toolDescription() {
        return "Move a range of statements of a definition set function's body into a new function of the same"
                + " set, declared before the enclosing function, and call it in their place. Names the range reads"
                + " from the enclosing body become a record parameter; one binding the rest of the body still reads"
                + " becomes the return value. Refused when the range returns from the enclosing function, assigns"
                + " to a captured name, yields more than one value, or reads a value whose type has no name in"
                + " scope.";
    }

    @Override
    public String toolArgsSchemaJson() {
        return "{\"type\": \"object\", \"properties\": {" + ToolArgs.LOCATION_PROPERTIES
                + ", \"count\": {\"type\": \"integer\", \"description\": \"how many statements, starting at expr\"}"
                + ", \"name\": {\"type\": \"string\", \"description\": \"the new function's name\"}},"
                + " \"required\": [\"source\", \"import_state\", \"expr\", \"name\"]}";
    }

    static SourceExpr optionType(Opt<SourceExpr> type) {
        var option = ToolModule.fresh(
                new SourceExpr.Call(ToolModule.builtinPath("types.option"), ToolModule.builtinPath("eval.type")));
        return switch (type) {
            case Opt.Some<SourceExpr> opt ->
                ToolModule.fresh(new SourceExpr.Call(
                        ToolModule.fresh(new SourceExpr.Field(option, ToolModule.freshStr("some"))), opt.value()));
            case Opt.None<SourceExpr> opt ->
                ToolModule.fresh(new SourceExpr.Call(
                        ToolModule.fresh(new SourceExpr.Field(option, ToolModule.freshStr("none"))),
                        ToolModule.fresh(new SourceExpr.Tuple(new TList<>()))));
        };
    }

    static Opt<SourceExpr> entryValue(SourceExpr record, String key) {
        return switch (ToolModule.unannotated(record).variant()) {
            case SourceExpr.Record variant -> {
                for (var entry : variant.entries()) {
                    if (ToolModule.literalKey(entry.key()).equals(Opt.some(new ConstKey.Str(key)))) {
                        yield Opt.some(entry.value());
                    }
                }
                yield Opt.none();
            }
            default -> Opt.none();
        };
    }

    static Opt<TraceEntry.Variant.Bind> bindEntry(TList<TraceEntry> trace, long source, long expr) {
        for (var entry : trace) {
            if (entry.loc().source() != source || !entry.loc().expr().equals(Opt.some(expr))) continue;
            switch (entry.variant()) {
                case TraceEntry.Variant.Bind variant -> {
                    return Opt.some(variant);
                }
                default -> {}
            }
        }
        return Opt.none();
    }

    static Result<SourceExpr, String> typeExpr(
            TList<TraceEntry> trace,
            long source,
            TList<SourceExpr> roots,
            TList<SourceExpr> scope,
            Opt<TraceEntry.Variant.Bind> entry,
            String what) {
        if (entry.optIsNone()) return Result.err("the binding of " + what + " was not evaluated in the last compile");
        var bind = entry.optUnwrap();
        if (bind.path().optIsSome())
            return Result.ok(ToolModule.builtinPath(bind.path().optUnwrap()));
        if (bind.identity().optIsSome()) {
            var visibleBinds = new TList<SourceExpr>();
            var lowered = 0;
            var reachesRoot = true;
            for (int level = scope.size() - 1; level >= 0; level--) {
                var expr = scope.get(level);
                var child = level + 1 < scope.size() ? Opt.some(scope.get(level + 1)) : Opt.<SourceExpr>none();
                switch (expr.variant()) {
                    case SourceExpr.Lower variant -> lowered++;
                    case SourceExpr.Stage variant -> {
                        if (lowered == 0) reachesRoot = false;
                        lowered--;
                    }
                    case SourceExpr.Seq variant -> {
                        if (lowered > 0 || child.optIsNone()) break;
                        bindsBefore(variant.exprs(), child.optUnwrap(), visibleBinds);
                    }
                    default -> {}
                }
                if (!reachesRoot) break;
            }
            if (reachesRoot && lowered == 0 && !scope.isEmpty()) bindsBefore(roots, scope.get(0), visibleBinds);
            for (var visible : visibleBinds) {
                var visibleEntry = bindEntry(trace, source, visible.id().value());
                if (visibleEntry.optIsNone()
                        || visibleEntry.optUnwrap().valueIdentity().optIsNone()) continue;
                if (!ToolTarget.sameDefinition(
                        visibleEntry.optUnwrap().valueIdentity().optUnwrap(),
                        bind.identity().optUnwrap())) {
                    continue;
                }
                var name = switch (visible.variant()) {
                    case SourceExpr.Bind variant ->
                        ToolModule.literalKey(variant.name()).optUnwrap();
                    default -> throw new IllegalStateException("bindsBefore yielded a non-bind");
                };
                return Result.ok(
                        ToolModule.fresh(new SourceExpr.ScopeUse(ToolModule.freshStr(((ConstKey.Str) name).value()))));
            }
        }
        return Result.err("no name in scope denotes the type of " + what + " (" + bind.display() + ")");
    }

    private static void bindsBefore(TList<SourceExpr> siblings, SourceExpr before, TList<SourceExpr> out) {
        for (var sibling : siblings) {
            if (sibling.id().equals(before.id())) break;
            var bare = ToolModule.unannotated(sibling);
            switch (bare.variant()) {
                case SourceExpr.Bind variant -> {
                    if (ToolModule.literalKey(variant.name()).optIsSome()) out.add(bare);
                }
                default -> {}
            }
        }
    }

    private static void collect(
            SourceExpr expr, TList<SourceExpr> returns, TList<String> labels, TList<SourceExpr> sets) {
        switch (expr.variant()) {
            case SourceExpr.Return variant -> returns.add(expr);
            case SourceExpr.Labeled variant -> labels.add(variant.label());
            case SourceExpr.Set variant -> sets.add(expr);
            default -> {}
        }
        for (var child : ToolModule.children(expr)) collect(child, returns, labels, sets);
    }

    @Override
    public Result<ToolResult, String> toolRun(CacheView cache, JsonValueObject args) {
        var nameOpt = ToolArgs.string(args, "name");
        if (nameOpt.optIsNone()) return Result.err("missing string argument: name");
        var name = nameOpt.optUnwrap();
        var count = (int) (long) ToolArgs.integer(args, "count").optUnwrapOr(1L);
        if (count < 1) return Result.err("count must be at least 1");
        ToolArgs.Location location;
        switch (ToolArgs.location(cache, args)) {
            case Result.Err<ToolArgs.Location, String> result -> {
                return Result.err(result.error());
            }
            case Result.Ok<ToolArgs.Location, String> result -> location = result.value();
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
        var container = ToolModule.containerOf(roots, path);
        if (container.optIsNone() || container.optUnwrap().expr().optIsNone()) {
            return Result.err("the range must be statements of a sequence inside a function body");
        }
        var seq = ToolModule.pathParent(path).optUnwrap();
        var statements = switch (seq.variant()) {
            case SourceExpr.Seq variant -> variant.exprs();
            default -> throw new IllegalStateException("containerOf yielded a non-sequence");
        };
        var index = container.optUnwrap().index();
        if (index + count > statements.size()) {
            return Result.err("the range runs past the end of the sequence");
        }
        var range = new TList<SourceExpr>();
        for (int i = index; i < index + count; i++) range.add(statements.get(i));
        var bare = ToolModule.pathUnannotated(path);
        var stageIndex = -1;
        for (int i = bare.size() - 1; i >= 0; i--) {
            switch (bare.get(i).variant()) {
                case SourceExpr.Stage variant -> stageIndex = i;
                default -> {}
            }
            if (stageIndex >= 0) break;
        }
        var shape = "the range is not inside the impl_body of a definition set function";
        if (stageIndex < 2) return Result.err(shape);
        var stage = bare.get(stageIndex);
        var implRecord = bare.get(stageIndex - 1);
        var implCall = bare.get(stageIndex - 2);
        if (!entryValue(implRecord, KEY_IMPL_BODY)
                .optMap(value -> ToolModule.unannotated(value).id().equals(stage.id()))
                .optUnwrapOr(false)) {
            return Result.err(shape);
        }
        Opt<SourceExpr> implField = switch (implCall.variant()) {
            case SourceExpr.Call variant ->
                ToolModule.unannotated(variant.arg()).id().equals(implRecord.id())
                        ? Opt.some(ToolModule.unannotated(variant.func()))
                        : Opt.none();
            default -> Opt.none();
        };
        if (implField.optIsNone()) return Result.err(shape);
        Opt<ConstKey> builderName = switch (implField.optUnwrap().variant()) {
            case SourceExpr.Field variant ->
                ToolModule.literalKey(variant.key()).equals(Opt.some(new ConstKey.Str(KEY_IMPL)))
                        ? switch (ToolModule.unannotated(variant.base()).variant()) {
                            case SourceExpr.ScopeUse base -> ToolModule.literalKey(base.key());
                            default -> Opt.<ConstKey>none();
                        }
                        : Opt.<ConstKey>none();
            default -> Opt.none();
        };
        if (builderName.optIsNone()) return Result.err(shape);
        var builderIdentity = GenSourceFuncResult.dynamicType().identity();
        var implOnBuilder = false;
        for (var entry : trace) {
            if (entry.loc().source() != source
                    || !entry.loc()
                            .expr()
                            .equals(Opt.some(implField.optUnwrap().id().value()))) continue;
            switch (entry.variant()) {
                case TraceEntry.Variant.FieldUse variant -> {
                    if (variant.identity().optIsSome()
                            && ToolTarget.sameDefinition(variant.identity().optUnwrap(), builderIdentity)) {
                        implOnBuilder = true;
                    }
                }
                default -> {}
            }
        }
        if (!implOnBuilder) return Result.err(shape);
        var implPath = ToolModule.pathThrough(path, implCall);
        var implContainer = ToolModule.containerOf(roots, implPath);
        if (implContainer.optIsNone()) return Result.err("the enclosing function's impl is not a statement");
        var builderBind = ToolModule.resolve(roots, implPath, builderName.optUnwrap());
        if (builderBind.optIsNone()) return Result.err("the function builder is not bound in the module");
        var builderPath = ToolModule.pathTo(roots, builderBind.optUnwrap());
        Opt<ConstKey> setName = switch (builderPath.get(builderPath.size() - 1).variant()) {
            case SourceExpr.Bind variant ->
                switch (ToolModule.unannotated(variant.value()).variant()) {
                    case SourceExpr.Call call ->
                        switch (ToolModule.unannotated(call.func()).variant()) {
                            case SourceExpr.Field field ->
                                ToolModule.literalKey(field.key()).equals(Opt.some(new ConstKey.Str(KEY_FUNC)))
                                        ? switch (ToolModule.unannotated(field.base())
                                                .variant()) {
                                            case SourceExpr.ScopeUse base -> ToolModule.literalKey(base.key());
                                            default -> Opt.<ConstKey>none();
                                        }
                                        : Opt.<ConstKey>none();
                            default -> Opt.none();
                        };
                    default -> Opt.none();
                };
            default -> Opt.none();
        };
        if (setName.optIsNone()) return Result.err("the function builder is not bound to a definition set's func");
        var argType = entryValue(implRecord, KEY_ARG);
        var exceptionType = entryValue(implRecord, KEY_EXCEPTION_TYPE);
        if (argType.optIsNone() || exceptionType.optIsNone()) {
            return Result.err("the enclosing impl record has no literal arg or exception_type entry");
        }
        var rangeIds = new TList<Long>();
        var returns = new TList<SourceExpr>();
        var labels = new TList<String>();
        var sets = new TList<SourceExpr>();
        for (var statement : range) {
            ToolModule.ids(statement, rangeIds);
            collect(statement, returns, labels, sets);
        }
        for (var ret : returns) {
            var label = switch (ret.variant()) {
                case SourceExpr.Return variant -> variant.label();
                default -> throw new IllegalStateException("collected a non-return");
            };
            if (label.optIsNone() || !labels.contains(label.optUnwrap())) {
                return Result.err("the range returns from the enclosing function at expression "
                        + ret.id().value());
            }
        }
        var captures = new TOrderedMap<ConstKey, Opt<Long>>();
        var capturedUses = new TList<Long>();
        for (var statement : range) {
            var uses = new TList<SourceExpr>();
            ToolModule.scopeUses(statement, uses);
            for (var use : uses) {
                var key = switch (use.variant()) {
                    case SourceExpr.ScopeUse variant -> ToolModule.literalKey(variant.key());
                    default -> throw new IllegalStateException("scopeUses yielded a non-use");
                };
                if (key.optIsNone()) continue;
                var binder = ToolModule.resolve(
                        roots, ToolModule.pathTo(roots, use.id().value()), key.optUnwrap());
                if (binder.optIsSome() && rangeIds.contains(binder.optUnwrap())) continue;
                if (binder.optIsNone()) {
                    if (!key.optUnwrap().equals(new ConstKey.Str(KEY_ARG))) continue;
                } else {
                    var binderPath = ToolModule.pathTo(roots, binder.optUnwrap());
                    var insideStage = false;
                    for (var ancestor : binderPath) {
                        if (ancestor.id().equals(stage.id())) insideStage = true;
                    }
                    if (!insideStage) continue;
                    var isBind = switch (binderPath.get(binderPath.size() - 1).variant()) {
                        case SourceExpr.Bind variant -> true;
                        default -> false;
                    };
                    if (!isBind) {
                        return Result.err("the range reads " + key.optUnwrap().constKeyToCanonical()
                                + ", which is bound by a foreach, match or try rather than a binding");
                    }
                }
                switch (key.optUnwrap()) {
                    case ConstKey.Str str -> {}
                    default -> {
                        return Result.err("the range reads a name that is not a string: "
                                + key.optUnwrap().constKeyToCanonical());
                    }
                }
                captures.put(key.optUnwrap(), binder);
                capturedUses.add(use.id().value());
            }
        }
        for (var set : sets) {
            var base = switch (set.variant()) {
                case SourceExpr.Set variant -> variant.base();
                default -> throw new IllegalStateException("collected a non-set");
            };
            var assigned = switch (ToolModule.unannotated(base).variant()) {
                case SourceExpr.ScopeUse variant -> ToolModule.literalKey(variant.key());
                default -> Opt.<ConstKey>none();
            };
            if (assigned.optIsSome() && captures.getOpt(assigned.optUnwrap()).optIsSome()) {
                return Result.err("the range assigns to the captured name "
                        + assigned.optUnwrap().constKeyToCanonical());
            }
        }
        Opt<SourceExpr> output = Opt.none();
        for (var annotated : range) {
            var statement = ToolModule.unannotated(annotated);
            var bound = switch (statement.variant()) {
                case SourceExpr.Bind variant -> ToolModule.literalKey(variant.name());
                default -> Opt.<ConstKey>none();
            };
            if (bound.optIsNone()) continue;
            var usedAfter = false;
            for (int i = index + count; i < statements.size() && !usedAfter; i++) {
                var uses = new TList<SourceExpr>();
                ToolModule.scopeUses(statements.get(i), uses);
                for (var use : uses) {
                    var key = switch (use.variant()) {
                        case SourceExpr.ScopeUse variant -> ToolModule.literalKey(variant.key());
                        default -> throw new IllegalStateException("scopeUses yielded a non-use");
                    };
                    if (!key.equals(bound)) continue;
                    var binder = ToolModule.resolve(
                            roots, ToolModule.pathTo(roots, use.id().value()), bound.optUnwrap());
                    if (binder.equals(Opt.some(statement.id().value()))) usedAfter = true;
                }
            }
            if (!usedAfter) continue;
            if (output.optIsSome()) {
                return Result.err("the range yields more than one value the rest of the body reads: "
                        + output.optUnwrap().id().value() + " and "
                        + statement.id().value());
            }
            output = Opt.some(statement);
        }
        var paramEntries = new TList<SourceExpr.RecordEntry>();
        var argEntries = new TList<SourceExpr.RecordEntry>();
        var parameterNames = new TList<JsonValue>();
        for (var capture : captures.entrySet()) {
            var key = ((ConstKey.Str) capture.getKey()).value();
            SourceExpr type;
            if (capture.getValue().optIsNone()) {
                type = ToolModule.freshCopy(argType.optUnwrap());
            } else {
                switch (typeExpr(
                        trace,
                        source,
                        roots,
                        implPath,
                        bindEntry(trace, source, capture.getValue().optUnwrap()),
                        key)) {
                    case Result.Err<SourceExpr, String> result -> {
                        return Result.err(result.error());
                    }
                    case Result.Ok<SourceExpr, String> result -> type = result.value();
                }
            }
            paramEntries.add(new SourceExpr.RecordEntry(ToolModule.freshStr(key), type));
            argEntries.add(new SourceExpr.RecordEntry(
                    ToolModule.freshStr(key), ToolModule.fresh(new SourceExpr.ScopeUse(ToolModule.freshStr(key)))));
            parameterNames.add(new JsonValueString(key));
        }
        Opt<SourceExpr> returnType = Opt.none();
        Opt<String> outputName = Opt.none();
        if (output.optIsSome()) {
            var bound = switch (output.optUnwrap().variant()) {
                case SourceExpr.Bind variant ->
                    ((ConstKey.Str) ToolModule.literalKey(variant.name()).optUnwrap()).value();
                default -> throw new IllegalStateException("output is a bind");
            };
            switch (typeExpr(
                    trace,
                    source,
                    roots,
                    implPath,
                    bindEntry(trace, source, output.optUnwrap().id().value()),
                    bound)) {
                case Result.Err<SourceExpr, String> result -> {
                    return Result.err(result.error());
                }
                case Result.Ok<SourceExpr, String> result -> returnType = Opt.some(result.value());
            }
            outputName = Opt.some(bound);
        }
        var throwsOut = false;
        for (var entry : trace) {
            if (entry.loc().source() != source || entry.loc().expr().optIsNone()) continue;
            if (!rangeIds.contains(entry.loc().expr().optUnwrap())) continue;
            switch (entry.variant()) {
                case TraceEntry.Variant.Flow variant -> {
                    switch (variant.flow()) {
                        case TraceFlow.Throws flow -> {
                            if (flow.handler().optIsNone()
                                    || flow.handler().optUnwrap().expr().optIsNone()
                                    || !rangeIds.contains(
                                            flow.handler().optUnwrap().expr().optUnwrap())) {
                                throwsOut = true;
                            }
                        }
                        default -> {}
                    }
                }
                default -> {}
            }
        }
        var body = new TList<SourceExpr>();
        for (var statement : range) {
            body.add(ToolModule.rewrite(statement, expr -> {
                if (!capturedUses.contains(expr.id().value())) return Opt.none();
                var key = switch (expr.variant()) {
                    case SourceExpr.ScopeUse variant ->
                        ToolModule.literalKey(variant.key()).optUnwrap();
                    default -> throw new IllegalStateException("captured use is a scope use");
                };
                return Opt.some(new SourceExpr(
                        expr.id(),
                        new SourceExpr.Field(
                                ToolModule.fresh(new SourceExpr.ScopeUse(ToolModule.freshStr(KEY_ARG))),
                                ToolModule.freshStr(((ConstKey.Str) key).value()))));
            }));
        }
        if (outputName.optIsSome()) {
            body.add(ToolModule.fresh(new SourceExpr.Return(
                    Opt.none(),
                    Opt.some(ToolModule.fresh(new SourceExpr.ScopeUse(ToolModule.freshStr(outputName.optUnwrap())))))));
        }
        var newArgType = captures.isEmpty()
                ? ToolModule.fresh(new SourceExpr.Tuple(new TList<>()))
                : ToolModule.fresh(new SourceExpr.Record(paramEntries));
        var implEntries = new TList<SourceExpr.RecordEntry>();
        implEntries.add(new SourceExpr.RecordEntry(ToolModule.freshStr(KEY_ARG), newArgType));
        implEntries.add(new SourceExpr.RecordEntry(ToolModule.freshStr(KEY_RET), optionType(returnType)));
        implEntries.add(new SourceExpr.RecordEntry(
                ToolModule.freshStr(KEY_IMPL_BODY),
                ToolModule.fresh(new SourceExpr.Stage(ToolModule.fresh(new SourceExpr.Seq(body))))));
        implEntries.add(new SourceExpr.RecordEntry(
                ToolModule.freshStr(KEY_EXCEPTION_TYPE),
                throwsOut ? ToolModule.freshCopy(exceptionType.optUnwrap()) : optionType(Opt.none())));
        var description = ToolModule.fresh(
                new SourceExpr.Call(ToolModule.builtinPath("types.option"), ToolModule.builtinPath("types.string")));
        implEntries.add(new SourceExpr.RecordEntry(
                ToolModule.freshStr(KEY_DESCRIPTION),
                ToolModule.fresh(new SourceExpr.Call(
                        ToolModule.fresh(new SourceExpr.Field(description, ToolModule.freshStr("none"))),
                        ToolModule.fresh(new SourceExpr.Tuple(new TList<>()))))));
        var setUse = ToolModule.fresh(
                new SourceExpr.ScopeUse(ToolModule.freshStr(((ConstKey.Str) setName.optUnwrap()).value())));
        var declare = ToolModule.fresh(new SourceExpr.Bind(
                ToolModule.freshStr(name),
                ToolModule.fresh(new SourceExpr.Call(
                        ToolModule.fresh(new SourceExpr.Field(setUse, ToolModule.freshStr(KEY_FUNC))),
                        ToolModule.freshStr(name)))));
        var implement = ToolModule.fresh(new SourceExpr.Call(
                ToolModule.fresh(new SourceExpr.Field(
                        ToolModule.fresh(new SourceExpr.ScopeUse(ToolModule.freshStr(name))),
                        ToolModule.freshStr(KEY_IMPL))),
                ToolModule.fresh(new SourceExpr.Record(implEntries))));
        var callExpr = ToolModule.fresh(new SourceExpr.Call(
                ToolModule.fresh(new SourceExpr.Lower(ToolModule.fresh(new SourceExpr.Field(
                        ToolModule.fresh(new SourceExpr.ScopeUse(ToolModule.freshStr(name))),
                        ToolModule.freshStr(KEY_FUNC))))),
                captures.isEmpty()
                        ? ToolModule.fresh(new SourceExpr.Tuple(new TList<>()))
                        : ToolModule.fresh(new SourceExpr.Record(argEntries))));
        var callStatement = outputName.optIsSome()
                ? ToolModule.fresh(new SourceExpr.Bind(ToolModule.freshStr(outputName.optUnwrap()), callExpr))
                : callExpr;
        var edits = new TList<ToolEdit>();
        edits.add(container
                .optUnwrap()
                .splice(location.spec(), count, new JsonValueArray(TList.of(ToolModule.copy(callStatement, true)))));
        edits.add(implContainer
                .optUnwrap()
                .splice(
                        location.spec(),
                        0,
                        new JsonValueArray(
                                TList.of(ToolModule.copy(declare, true), ToolModule.copy(implement, true)))));
        var report = new TOrderedMap<String, JsonValue>();
        report.put("name", new JsonValueString(name));
        report.put("parameters", new JsonValueArray(parameterNames));
        report.put(
                "output",
                switch (outputName) {
                    case Opt.Some<String> opt -> new JsonValueString(opt.value());
                    case Opt.None<String> opt -> new JsonValueNull();
                });
        return Result.ok(new ToolResult(edits, new JsonValueObject(report)));
    }
}
