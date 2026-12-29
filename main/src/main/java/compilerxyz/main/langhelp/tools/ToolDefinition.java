package compilerxyz.main.langhelp.tools;

import compilerxyz.main.eval.ArtifactExpr;
import compilerxyz.main.eval.TraceEntry;
import compilerxyz.main.langhelp.CacheView;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.main.safejson.JsonValueArray;
import compilerxyz.main.safejson.JsonValueObject;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;

public final class ToolDefinition implements Tool {
    @Override
    public String toolName() {
        return "definition";
    }

    @Override
    public String toolDescription() {
        return "Find where the name or field used at an expression was defined: the binding for a scope use, the"
                + " key literal of the member for a field use.";
    }

    @Override
    public String toolArgsSchemaJson() {
        return "{\"type\": \"object\", \"properties\": {" + ToolArgs.LOCATION_PROPERTIES
                + "}, \"required\": [\"source\", \"import_state\", \"expr\"]}";
    }

    @Override
    public Result<ToolResult, String> toolRun(CacheView cache, JsonValueObject args) {
        return switch (ToolArgs.location(cache, args)) {
            case Result.Err<ToolArgs.Location, String> result -> Result.err(result.error());
            case Result.Ok<ToolArgs.Location, String> result -> {
                var traceOpt = cache.cacheViewTrace(result.value().unit());
                if (traceOpt.optIsNone()) yield Result.err("the source has no trace under that compile config");
                ToolTarget.Site site;
                switch (ToolTarget.siteAt(
                        cache, result.value().unit(), result.value().expr())) {
                    case Result.Err<ToolTarget.Site, String> found -> {
                        yield Result.err(found.error());
                    }
                    case Result.Ok<ToolTarget.Site, String> found -> site = found.value();
                }
                var definitions = new TList<JsonValue>();
                for (var entry : traceOpt.optUnwrap()) {
                    Opt<ArtifactExpr.ArtifactQExprId> definition = switch (entry.variant()) {
                        case TraceEntry.Variant.ScopeUse variant ->
                            ToolTarget.Site.at(variant.keyLiteral(), site)
                                            || ToolTarget.Site.at(Opt.some(entry.loc()), site)
                                    ? Opt.some(variant.bind())
                                    : Opt.none();
                        case TraceEntry.Variant.FieldUse variant ->
                            ToolTarget.Site.at(variant.keyLiteral(), site)
                                            || ToolTarget.Site.at(Opt.some(entry.loc()), site)
                                    ? variant.definition()
                                    : Opt.none();
                        case TraceEntry.Variant.Bind variant -> Opt.none();
                        case TraceEntry.Variant.FieldDef variant -> Opt.none();
                        case TraceEntry.Variant.Flow variant -> Opt.none();
                        case TraceEntry.Variant.Call variant -> Opt.none();
                    };
                    if (definition.optIsNone()) continue;
                    var loc = definition.optUnwrap();
                    definitions.add(ToolArgs.locationJson(ToolTarget.specOf(cache, loc.source()), loc.expr()));
                }
                var report = new TOrderedMap<String, JsonValue>();
                report.put("definitions", new JsonValueArray(definitions));
                yield Result.ok(new ToolResult(new TList<>(), new JsonValueObject(report)));
            }
        };
    }
}
