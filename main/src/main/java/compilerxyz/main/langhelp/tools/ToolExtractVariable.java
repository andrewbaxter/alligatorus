package compilerxyz.main.langhelp.tools;

import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.langhelp.CacheView;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.main.safejson.JsonValueArray;
import compilerxyz.main.safejson.JsonValueObject;
import compilerxyz.main.safejson.JsonValueString;
import compilerxyz.main.syntax.BinaryOperator;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;

public final class ToolExtractVariable implements Tool {
    @Override
    public String toolName() {
        return "extract_variable";
    }

    @Override
    public String toolDescription() {
        return "Bind the expression to a new name in the enclosing sequence, just before the statement containing"
                + " it, and replace the expression with a read of the name. Refused when the expression is a name or"
                + " key, when it is evaluated conditionally, repeatedly or in another stage than the statement, or"
                + " when the name is already bound there.";
    }

    @Override
    public String toolArgsSchemaJson() {
        return "{\"type\": \"object\", \"properties\": {" + ToolArgs.LOCATION_PROPERTIES
                + ", \"name\": {\"type\": \"string\", \"description\": \"the name to bind\"}},"
                + " \"required\": [\"source\", \"import_state\", \"expr\", \"name\"]}";
    }

    @Override
    public Result<ToolResult, String> toolRun(CacheView cache, JsonValueObject args) {
        var nameOpt = ToolArgs.string(args, "name");
        if (nameOpt.optIsNone()) return Result.err("missing string argument: name");
        var name = nameOpt.optUnwrap();
        ToolArgs.Location location;
        switch (ToolArgs.location(cache, args)) {
            case Result.Err<ToolArgs.Location, String> result -> {
                return Result.err(result.error());
            }
            case Result.Ok<ToolArgs.Location, String> result -> location = result.value();
        }
        TList<SourceExpr> roots;
        switch (ToolModule.roots(cache, location.spec())) {
            case Result.Err<TList<SourceExpr>, String> loaded -> {
                return Result.err(loaded.error());
            }
            case Result.Ok<TList<SourceExpr>, String> loaded -> roots = loaded.value();
        }
        var path = ToolModule.pathTo(roots, location.expr());
        if (path.isEmpty()) return Result.err("no expression " + location.expr() + " in the module");
        var target = path.get(path.size() - 1);
        var slot = ToolModule.pathAnnotated(path);
        var slotParent = ToolModule.pathParent(path);
        var isName = slotParent.optIsSome()
                && switch (slotParent.optUnwrap().variant()) {
                    case SourceExpr.Bind variant -> variant.name().id().equals(slot.id());
                    case SourceExpr.Field variant -> variant.key().id().equals(slot.id());
                    case SourceExpr.ScopeUse variant -> true;
                    case SourceExpr.Foreach variant -> variant.elementKey().id().equals(slot.id());
                    case SourceExpr.Match variant -> variant.elementKey().id().equals(slot.id());
                    case SourceExpr.Record variant -> {
                        var found = false;
                        for (var entry : variant.entries()) {
                            if (entry.key().id().equals(slot.id())) found = true;
                        }
                        yield found;
                    }
                    case SourceExpr.Try variant ->
                        variant.catchClause().optIsSome()
                                && variant.catchClause()
                                        .optUnwrap()
                                        .bindingName()
                                        .id()
                                        .equals(slot.id());
                    case SourceExpr.RegisterMetadataSupplementer variant ->
                        variant.key().id().equals(slot.id());
                    default -> false;
                };
        if (isName) return Result.err("the expression is a name or key, not a value");
        switch (ToolModule.unannotated(target).variant()) {
            case SourceExpr.Bind variant -> {
                return Result.err("a binding has no value to extract");
            }
            default -> {}
        }
        if (slotParent.optIsSome()) {
            var assigned = switch (slotParent.optUnwrap().variant()) {
                case SourceExpr.Set variant -> variant.base().id().equals(slot.id());
                default -> false;
            };
            if (assigned) return Result.err("the expression is assigned to, not read");
        }
        var statementPath = new TList<SourceExpr>();
        statementPath.addAll(path);
        while (true) {
            var container = ToolModule.containerOf(roots, statementPath);
            if (container.optIsSome()) break;
            var parent = statementPath.get(statementPath.size() - 2);
            var child = statementPath.get(statementPath.size() - 1);
            Opt<String> apart = switch (parent.variant()) {
                case SourceExpr.AnnotationAttached variant -> Opt.none();
                case SourceExpr.AnnotationStandalone variant ->
                    throw new IllegalStateException("a standalone annotation has no children");
                case SourceExpr.Bind variant -> Opt.none();
                case SourceExpr.Call variant -> Opt.none();
                case SourceExpr.Pipe variant -> Opt.none();
                case SourceExpr.Field variant -> Opt.none();
                case SourceExpr.Record variant -> Opt.none();
                case SourceExpr.Tuple variant -> Opt.none();
                case SourceExpr.As variant -> Opt.none();
                case SourceExpr.Return variant -> Opt.none();
                case SourceExpr.Set variant -> Opt.none();
                case SourceExpr.Import variant -> Opt.none();
                case SourceExpr.OperatorUnary variant -> Opt.none();
                case SourceExpr.OperatorBinary variant ->
                    (variant.op() == BinaryOperator.AND || variant.op() == BinaryOperator.OR)
                                    && variant.reference().id().equals(child.id())
                            ? Opt.some("short-circuit operator")
                            : Opt.none();
                case SourceExpr.If variant ->
                    variant.conditions().get(0).condition().id().equals(child.id()) ? Opt.none() : Opt.some("if");
                case SourceExpr.Match variant ->
                    variant.base().id().equals(child.id()) ? Opt.none() : Opt.some("match");
                case SourceExpr.Foreach variant ->
                    variant.base().id().equals(child.id()) ? Opt.none() : Opt.some("foreach");
                case SourceExpr.Seq variant -> throw new IllegalStateException("a sequence is a container");
                case SourceExpr.Loop variant -> Opt.some("loop");
                case SourceExpr.Labeled variant -> Opt.some("labeled block");
                case SourceExpr.Try variant -> Opt.some("try");
                case SourceExpr.Stage variant -> Opt.some("stage");
                case SourceExpr.Lower variant -> Opt.some("lower");
                case SourceExpr.Graft variant -> Opt.some("graft");
                case SourceExpr.ImportOverride variant -> Opt.some("import override");
                case SourceExpr.RegisterMetadataSupplementer variant -> Opt.some("metadata supplementer");
                case SourceExpr.ScopeUse variant -> throw new IllegalStateException("a name was refused above");
                case SourceExpr.Literal variant -> throw new IllegalStateException("a literal has no children");
            };
            if (apart.optIsSome()) {
                return Result.err("the expression is evaluated conditionally, repeatedly or in another stage than"
                        + " the nearest statement: it is inside a " + apart.optUnwrap() + " at expression "
                        + parent.id().value());
            }
            statementPath.removeLast();
        }
        var key = new ConstKey.Str(name);
        if (ToolModule.resolve(roots, statementPath, key).optIsSome()) {
            return Result.err("the name " + key.constKeyToCanonical() + " is already bound at the statement");
        }
        var container = ToolModule.containerOf(roots, statementPath).optUnwrap();
        var bind = ToolModule.fresh(new SourceExpr.Bind(ToolModule.freshStr(name), target));
        var use = ToolModule.fresh(new SourceExpr.ScopeUse(ToolModule.freshStr(name)));
        var edits = new TList<ToolEdit>();
        edits.add(new ToolEdit(location.spec(), Opt.some(target.id().value()), "", ToolModule.copy(use, true)));
        edits.add(container.splice(location.spec(), 0, new JsonValueArray(TList.of(ToolModule.copy(bind, true)))));
        var report = new TOrderedMap<String, JsonValue>();
        report.put("name", new JsonValueString(name));
        report.put(
                "statement",
                ToolArgs.locationJson(
                        location.spec(),
                        Opt.some(ToolModule.pathAnnotated(statementPath).id().value())));
        return Result.ok(new ToolResult(edits, new JsonValueObject(report)));
    }
}
