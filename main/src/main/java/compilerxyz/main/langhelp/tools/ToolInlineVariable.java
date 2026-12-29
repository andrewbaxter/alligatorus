package compilerxyz.main.langhelp.tools;

import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.langhelp.CacheView;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.main.safejson.JsonValueArray;
import compilerxyz.main.safejson.JsonValueObject;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;

public final class ToolInlineVariable implements Tool {
    @Override
    public String toolName() {
        return "inline_variable";
    }

    @Override
    public String toolDescription() {
        return "Replace every read of the local binding defined or used at an expression with the bound expression"
                + " and remove the binding. Refused when the binding is assigned to, when a name the bound expression"
                + " reads would resolve differently at a use, or when the binding is not a statement of a sequence.";
    }

    @Override
    public String toolArgsSchemaJson() {
        return "{\"type\": \"object\", \"properties\": {" + ToolArgs.LOCATION_PROPERTIES
                + "}, \"required\": [\"source\", \"import_state\", \"expr\"]}";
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
        ToolTarget.Site bind;
        switch (ToolTarget.at(cache, location.unit(), location.expr())) {
            case Result.Err<ToolTarget, String> found -> {
                return Result.err(found.error());
            }
            case Result.Ok<ToolTarget, String> found -> {
                switch (found.value()) {
                    case ToolTarget.Local target -> bind = target.bind();
                    case ToolTarget.Field target -> {
                        return Result.err("the expression names a field, not a local binding");
                    }
                }
            }
        }
        var spec = ToolTarget.specOf(cache, bind.source());
        switch (spec) {
            case SourceSpecAbsolute.Local sourceSpecAbsolute -> {}
            case SourceSpecAbsolute.Remote sourceSpecAbsolute -> {
                return Result.err("the binding is in a remote source");
            }
            case SourceSpecAbsolute.Virtual sourceSpecAbsolute -> {
                return Result.err("the binding is in a virtual source");
            }
        }
        TList<SourceExpr> roots;
        switch (ToolModule.roots(cache, spec)) {
            case Result.Err<TList<SourceExpr>, String> loaded -> {
                return Result.err(loaded.error());
            }
            case Result.Ok<TList<SourceExpr>, String> loaded -> roots = loaded.value();
        }
        var bindPath = ToolModule.pathTo(roots, bind.expr());
        if (bindPath.isEmpty()) {
            return Result.err("expression " + bind.expr() + " is no longer in the module");
        }
        var bindExpr = bindPath.get(bindPath.size() - 1);
        SourceExpr value;
        switch (bindExpr.variant()) {
            case SourceExpr.Bind variant -> value = variant.value();
            default -> {
                return Result.err("expression " + bind.expr() + " is no longer a binding");
            }
        }
        var container = ToolModule.containerOf(roots, bindPath);
        if (container.optIsNone()) {
            return Result.err("the binding is not a statement of a sequence");
        }
        var useSites = new TList<Long>();
        for (var use : ToolTarget.uses(cache, new ToolTarget.Local(bind))) {
            if (!use.kind().equals("scope_use") || use.loc().expr().optIsNone()) continue;
            if (use.loc().source() != bind.source()) {
                return Result.err("the binding is used from another source");
            }
            var id = use.loc().expr().optUnwrap();
            if (!useSites.contains(id)) useSites.add(id);
        }
        var usePaths = new TList<TList<SourceExpr>>();
        for (var id : useSites) {
            var usePath = ToolModule.pathTo(roots, id);
            if (usePath.isEmpty()) return Result.err("use " + id + " is no longer in the module");
            var parent = ToolModule.pathParent(usePath);
            if (parent.optIsSome()) {
                var assigned = switch (parent.optUnwrap().variant()) {
                    case SourceExpr.Set variant ->
                        ToolModule.unannotated(variant.base()).id().value() == id;
                    default -> false;
                };
                if (assigned) return Result.err("the binding is assigned to at expression " + id);
            }
            usePaths.add(usePath);
        }
        var reads = new TList<SourceExpr>();
        ToolModule.scopeUses(value, reads);
        for (var read : reads) {
            ConstKey name;
            switch (read.variant()) {
                case SourceExpr.ScopeUse variant -> {
                    var key = ToolModule.literalKey(variant.key());
                    if (key.optIsNone()) {
                        return Result.err("the bound expression reads a name that is not a literal at expression "
                                + read.id().value());
                    }
                    name = key.optUnwrap();
                }
                default -> throw new IllegalStateException("scopeUses yielded a non-use");
            }
            var within = ToolModule.pathTo(TList.of(value), read.id().value());
            var atDefinition = new TList<SourceExpr>();
            atDefinition.addAll(bindPath);
            atDefinition.addAll(within);
            var definitionSees = ToolModule.resolve(roots, atDefinition, name);
            for (var usePath : usePaths) {
                var atUse = new TList<SourceExpr>();
                for (int i = 0; i < usePath.size() - 1; i++) atUse.add(usePath.get(i));
                atUse.addAll(within);
                if (!ToolModule.resolve(roots, atUse, name).equals(definitionSees)) {
                    return Result.err("the name " + name.constKeyToCanonical()
                            + " read by the bound expression resolves differently at expression "
                            + usePath.get(usePath.size() - 1).id().value());
                }
            }
        }
        var edits = new TList<ToolEdit>();
        edits.add(container.optUnwrap().splice(spec, 1, new JsonValueArray(new TList<>())));
        var uses = new TList<JsonValue>();
        var first = true;
        for (var usePath : usePaths) {
            var use = usePath.get(usePath.size() - 1);
            edits.add(new ToolEdit(spec, Opt.some(use.id().value()), "", ToolModule.copy(value, first)));
            first = false;
            uses.add(ToolArgs.locationJson(spec, Opt.some(use.id().value())));
        }
        var report = new TOrderedMap<String, JsonValue>();
        report.put("uses", new JsonValueArray(uses));
        return Result.ok(new ToolResult(edits, new JsonValueObject(report)));
    }
}
