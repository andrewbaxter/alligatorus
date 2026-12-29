package compilerxyz.main.langhelp.tools;

import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.TraceEntry;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.gen.GenSourceFuncResult;
import compilerxyz.main.langhelp.CacheView;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.main.safejson.JsonValueArray;
import compilerxyz.main.safejson.JsonValueNumberInt;
import compilerxyz.main.safejson.JsonValueObject;
import compilerxyz.main.safejson.JsonValueString;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;

public final class ToolInlineFunction implements Tool {
    @Override
    public String toolName() {
        return "inline_function";
    }

    @Override
    public String toolDescription() {
        return "Replace a call of a definition set function defined in the same module with the function's body:"
                + " the argument is bound under the function's name, the body's statements follow, and the final"
                + " return becomes the binding the call was bound to. The definition stays. Refused when the body"
                + " returns elsewhere than its last statement, when the call is neither a statement nor the value"
                + " of a binding, or when a name the body uses would resolve differently at the call site.";
    }

    @Override
    public String toolArgsSchemaJson() {
        return "{\"type\": \"object\", \"properties\": {" + ToolArgs.LOCATION_PROPERTIES
                + "}, \"required\": [\"source\", \"import_state\", \"expr\"]}";
    }

    private record Use(SourceExpr expr, ConstKey key, boolean lowered) {}

    private static void uses(SourceExpr expr, int lowered, boolean nestedStage, TList<Use> out) {
        switch (expr.variant()) {
            case SourceExpr.ScopeUse variant -> {
                var key = ToolModule.literalKey(variant.key());
                if (key.optIsSome() && !nestedStage) out.add(new Use(expr, key.optUnwrap(), lowered > 0));
            }
            case SourceExpr.Lower variant -> {
                uses(variant.expr(), lowered + 1, false, out);
                return;
            }
            case SourceExpr.Stage variant -> {
                if (lowered > 0) uses(variant.expr(), lowered - 1, false, out);
                else uses(variant.expr(), 0, true, out);
                return;
            }
            default -> {}
        }
        for (var child : ToolModule.children(expr)) uses(child, lowered, nestedStage, out);
    }

    private static void returns(SourceExpr expr, TList<SourceExpr> out, TList<String> labels) {
        switch (expr.variant()) {
            case SourceExpr.Return variant -> out.add(expr);
            case SourceExpr.Labeled variant -> labels.add(variant.label());
            case SourceExpr.Stage variant -> {
                return;
            }
            default -> {}
        }
        for (var child : ToolModule.children(expr)) returns(child, out, labels);
    }

    static Opt<SourceExpr> implStatement(
            TList<TraceEntry> trace, long source, TList<SourceExpr> siblings, int after, ConstKey builder) {
        for (int i = after + 1; i < siblings.size(); i++) {
            var statement = ToolModule.unannotated(siblings.get(i));
            Opt<SourceExpr> field = switch (statement.variant()) {
                case SourceExpr.Call variant ->
                    switch (ToolModule.unannotated(variant.func()).variant()) {
                        case SourceExpr.Field func ->
                            ToolModule.literalKey(func.key())
                                                    .equals(Opt.some(new ConstKey.Str(ToolExtractFunction.KEY_IMPL)))
                                            && switch (ToolModule.unannotated(func.base())
                                                    .variant()) {
                                                case SourceExpr.ScopeUse base ->
                                                    ToolModule.literalKey(base.key())
                                                            .equals(Opt.some(builder));
                                                default -> false;
                                            }
                                    ? Opt.some(ToolModule.unannotated(variant.func()))
                                    : Opt.none();
                        default -> Opt.none();
                    };
                default -> Opt.none();
            };
            if (field.optIsNone()) continue;
            var builderIdentity = GenSourceFuncResult.dynamicType().identity();
            for (var entry : trace) {
                if (entry.loc().source() != source
                        || !entry.loc()
                                .expr()
                                .equals(Opt.some(field.optUnwrap().id().value()))) continue;
                switch (entry.variant()) {
                    case TraceEntry.Variant.FieldUse variant -> {
                        if (variant.identity().optIsSome()
                                && ToolTarget.sameDefinition(variant.identity().optUnwrap(), builderIdentity)) {
                            return Opt.some(statement);
                        }
                    }
                    default -> {}
                }
            }
        }
        return Opt.none();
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
        var callIndex = -1;
        Opt<Unique.Source> callee = Opt.none();
        for (int i = path.size() - 1; i >= 0 && callIndex < 0; i--) {
            for (var entry : trace) {
                if (entry.loc().source() != source
                        || !entry.loc().expr().equals(Opt.some(path.get(i).id().value()))) continue;
                switch (entry.variant()) {
                    case TraceEntry.Variant.Call variant -> {
                        if (variant.calleeIdentity().optIsSome()) {
                            switch (variant.calleeIdentity().optUnwrap()) {
                                case Unique.Source identity -> {
                                    callIndex = i;
                                    callee = Opt.some(identity);
                                }
                                case Unique.Builtin identity -> {}
                            }
                        }
                    }
                    default -> {}
                }
            }
        }
        if (callIndex < 0) return Result.err("the expression is not inside a call of a definition set function");
        var call = path.get(callIndex);
        var callArg = switch (call.variant()) {
            case SourceExpr.Call variant -> variant.arg();
            case SourceExpr.Pipe variant -> variant.arg();
            default -> throw new IllegalStateException("a call entry at a non-call");
        };
        var creation = callee.optUnwrap().creation().loc();
        if (creation.source().value() != source || creation.expr().optIsNone()) {
            return Result.err("the function is defined in another module");
        }
        var creationPath = ToolModule.pathTo(roots, creation.expr().optUnwrap());
        if (creationPath.size() < 2) return Result.err("the function's declaration is no longer in the module");
        var builderBind = ToolModule.pathParent(creationPath).optUnwrap();
        Opt<ConstKey> builderName = switch (builderBind.variant()) {
            case SourceExpr.Bind variant ->
                ToolModule.unannotated(variant.value())
                                .id()
                                .equals(creationPath
                                        .get(creationPath.size() - 1)
                                        .id())
                        ? ToolModule.literalKey(variant.name())
                        : Opt.none();
            default -> Opt.none();
        };
        if (builderName.optIsNone()) return Result.err("the function builder is not bound to a name");
        var functionName = switch (creationPath.get(creationPath.size() - 1).variant()) {
            case SourceExpr.Call variant -> ToolModule.literalKey(variant.arg());
            default -> Opt.<ConstKey>none();
        };
        if (functionName.optIsNone()) return Result.err("the function's name is not a literal");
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
        var implOpt = implStatement(
                trace, source, declarationSiblings, builderContainer.optUnwrap().index(), builderName.optUnwrap());
        if (implOpt.optIsNone()) return Result.err("the function has no impl statement after its declaration");
        var impl = implOpt.optUnwrap();
        var implRecord = switch (impl.variant()) {
            case SourceExpr.Call variant -> ToolModule.unannotated(variant.arg());
            default -> throw new IllegalStateException("implStatement yielded a non-call");
        };
        var implBody = ToolExtractFunction.entryValue(implRecord, ToolExtractFunction.KEY_IMPL_BODY);
        TList<SourceExpr> body;
        switch (implBody.optMap(value -> ToolModule.unannotated(value).variant())) {
            case Opt.Some<SourceExpr.Variant> opt -> {
                switch (opt.value()) {
                    case SourceExpr.Stage stage -> {
                        switch (ToolModule.unannotated(stage.expr()).variant()) {
                            case SourceExpr.Seq seq -> body = seq.exprs();
                            default -> {
                                return Result.err("the function body is not a staged sequence");
                            }
                        }
                    }
                    default -> {
                        return Result.err("the function body is not a staged sequence");
                    }
                }
            }
            case Opt.None<SourceExpr.Variant> opt -> {
                return Result.err("the impl record has no impl_body entry");
            }
        }
        var allReturns = new TList<SourceExpr>();
        var labels = new TList<String>();
        for (var statement : body) returns(statement, allReturns, labels);
        Opt<SourceExpr> returned = Opt.none();
        var returnIndex = -1;
        for (int i = body.size() - 1; i >= 0 && returnIndex < 0; i--) {
            switch (body.get(i).variant()) {
                case SourceExpr.AnnotationStandalone variant -> {}
                default -> returnIndex = i;
            }
        }
        if (returnIndex >= 0) {
            switch (ToolModule.unannotated(body.get(returnIndex)).variant()) {
                case SourceExpr.Return variant -> {
                    if (variant.label().optIsNone() && variant.value().optIsSome()) returned = variant.value();
                }
                default -> {}
            }
        }
        for (var ret : allReturns) {
            if (returned.optIsSome()
                    && ret.id()
                            .equals(ToolModule.unannotated(body.get(returnIndex))
                                    .id())) continue;
            var label = switch (ret.variant()) {
                case SourceExpr.Return variant -> variant.label();
                default -> throw new IllegalStateException("collected a non-return");
            };
            if (label.optIsNone() || !labels.contains(label.optUnwrap())) {
                return Result.err("the function body returns at expression "
                        + ret.id().value() + ", not only in its last statement");
            }
        }
        var statementPath = new TList<SourceExpr>();
        for (int i = 0; i <= callIndex; i++) statementPath.add(path.get(i));
        Opt<SourceExpr> boundTo = Opt.none();
        if (ToolModule.containerOf(roots, statementPath).optIsNone()) {
            var parentOpt = ToolModule.pathParent(statementPath);
            if (parentOpt.optIsNone()) {
                return Result.err("the call is neither a statement nor the value of a binding");
            }
            var parent = parentOpt.optUnwrap();
            var isBindValue = switch (parent.variant()) {
                case SourceExpr.Bind variant ->
                    ToolModule.unannotated(variant.value()).id().equals(call.id());
                default -> false;
            };
            statementPath = ToolModule.pathThrough(statementPath, parent);
            if (!isBindValue || ToolModule.containerOf(roots, statementPath).optIsNone()) {
                return Result.err("the call is neither a statement nor the value of a binding");
            }
            boundTo = Opt.some(parent);
        }
        if (boundTo.optIsSome() && returned.optIsNone()) {
            return Result.err("the call is bound to a name but the function body does not end with a return");
        }
        if (boundTo.optIsNone() && returned.optIsSome()) {
            return Result.err("the function returns a value but the call's value is not bound");
        }
        var container = ToolModule.containerOf(roots, statementPath).optUnwrap();
        var callStage = -1;
        for (int i = statementPath.size() - 1; i >= 0 && callStage < 0; i--) {
            switch (statementPath.get(i).variant()) {
                case SourceExpr.Stage variant -> callStage = i;
                default -> {}
            }
        }
        var bodyUses = new TList<Use>();
        for (var statement : body) uses(statement, 0, false, bodyUses);
        var argName = new ConstKey.Str(((ConstKey.Str) functionName.optUnwrap()).value() + "_arg");
        var argUses = new TList<Long>();
        var implPath = ToolModule.pathTo(roots, impl.id().value());
        for (var use : bodyUses) {
            var binder = ToolModule.resolve(
                    roots, ToolModule.pathTo(roots, use.expr().id().value()), use.key());
            if (use.lowered()) {
                if (callStage < 0) {
                    return Result.err(
                            "the function body lowers a value, so it can only be inlined inside a staged" + " body");
                }
                var callSitePath = new TList<SourceExpr>();
                for (int i = 0; i < callStage - 1; i++) callSitePath.add(statementPath.get(i));
                var definitionSees = ToolModule.resolve(roots, implPath, use.key());
                var callSees = ToolModule.resolve(roots, callSitePath, use.key());
                if (!definitionSees.equals(callSees)) {
                    return Result.err("the lowered name " + use.key().constKeyToCanonical()
                            + " resolves differently at the call site");
                }
                continue;
            }
            if (binder.optIsSome()) continue;
            if (use.key().equals(new ConstKey.Str(ToolExtractFunction.KEY_ARG))) {
                argUses.add(use.expr().id().value());
                continue;
            }
            if (ToolModule.resolve(roots, statementPath, use.key()).optIsSome()) {
                return Result.err("the name " + use.key().constKeyToCanonical()
                        + " read by the function body is bound at the call site");
            }
        }
        if (ToolModule.resolve(roots, statementPath, argName).optIsSome()) {
            return Result.err("the name " + argName.constKeyToCanonical() + " is already bound at the call site");
        }
        var siblings = container.expr().optIsNone()
                ? roots
                : switch (ToolModule.pathParent(statementPath).optUnwrap().variant()) {
                    case SourceExpr.Seq variant -> variant.exprs();
                    default -> throw new IllegalStateException("containerOf yielded a non-sequence");
                };
        for (var statement : body) {
            var bound = switch (ToolModule.unannotated(statement).variant()) {
                case SourceExpr.Bind variant -> ToolModule.literalKey(variant.name());
                default -> Opt.<ConstKey>none();
            };
            if (bound.optIsNone()) continue;
            if (bound.optUnwrap().equals(argName)
                    || ToolModule.resolve(roots, statementPath, bound.optUnwrap())
                            .optIsSome()) {
                return Result.err("the body binds " + bound.optUnwrap().constKeyToCanonical()
                        + ", which is already bound at the call site");
            }
            for (int i = container.index() + 1; i < siblings.size(); i++) {
                var later = new TList<SourceExpr>();
                ToolModule.scopeUses(siblings.get(i), later);
                for (var use : later) {
                    var key = switch (use.variant()) {
                        case SourceExpr.ScopeUse variant -> ToolModule.literalKey(variant.key());
                        default -> throw new IllegalStateException("scopeUses yielded a non-use");
                    };
                    if (key.equals(bound)) {
                        return Result.err("the body binds " + bound.optUnwrap().constKeyToCanonical()
                                + ", which is read after the call");
                    }
                }
            }
        }
        var inlined = new TList<SourceExpr>();
        if (!argUses.isEmpty()) {
            inlined.add(ToolModule.fresh(new SourceExpr.Bind(ToolModule.freshStr(argName.value()), callArg)));
        }
        for (int i = 0; i < body.size(); i++) {
            if (returned.optIsSome() && i == returnIndex) continue;
            inlined.add(ToolModule.freshCopy(ToolModule.rewrite(
                    body.get(i),
                    expr -> argUses.contains(expr.id().value())
                            ? Opt.some(ToolModule.fresh(new SourceExpr.ScopeUse(ToolModule.freshStr(argName.value()))))
                            : Opt.none())));
        }
        if (returned.optIsSome()) {
            var value = ToolModule.freshCopy(ToolModule.rewrite(
                    returned.optUnwrap(),
                    expr -> argUses.contains(expr.id().value())
                            ? Opt.some(ToolModule.fresh(new SourceExpr.ScopeUse(ToolModule.freshStr(argName.value()))))
                            : Opt.none()));
            var bind = boundTo.optUnwrap();
            var bindName = switch (bind.variant()) {
                case SourceExpr.Bind variant -> variant.name();
                default -> throw new IllegalStateException("boundTo is a bind");
            };
            inlined.add(new SourceExpr(bind.id(), new SourceExpr.Bind(bindName, value)));
        }
        var statementAnnotated = ToolModule.pathAnnotated(statementPath);
        if (!inlined.isEmpty()) {
            var last = inlined.size() - 1;
            if (boundTo.optIsSome()) {
                inlined.set(last, ToolModule.annotationsAttach(statementAnnotated, inlined.get(last)));
            } else {
                inlined.set(0, ToolModule.annotationsAttach(statementAnnotated, inlined.get(0)));
            }
        }
        var elements = new TList<JsonValue>();
        for (var statement : inlined) elements.add(ToolModule.copy(statement, true));
        var edits = new TList<ToolEdit>();
        edits.add(container.splice(location.spec(), 1, new JsonValueArray(elements)));
        var report = new TOrderedMap<String, JsonValue>();
        report.put("function", new JsonValueString(((ConstKey.Str) functionName.optUnwrap()).value()));
        report.put("statements", new JsonValueNumberInt(inlined.size()));
        return Result.ok(new ToolResult(edits, new JsonValueObject(report)));
    }
}
