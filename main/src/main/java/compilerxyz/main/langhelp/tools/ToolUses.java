package compilerxyz.main.langhelp.tools;

import compilerxyz.main.langhelp.cache.CacheReal;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.main.safejson.JsonValueArray;
import compilerxyz.main.safejson.JsonValueObject;
import compilerxyz.main.safejson.JsonValueString;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;

public final class ToolUses implements Tool {
    @Override
    public String toolName() {
        return "uses";
    }

    @Override
    public String toolDescription() {
        return "List every definition and use of the binding, field, method or union variant defined or used at an"
                + " expression, across every compiled module.";
    }

    @Override
    public String toolArgsSchemaJson() {
        return "{\"type\": \"object\", \"properties\": {" + ToolArgs.LOCATION_PROPERTIES
                + "}, \"required\": [\"source\", \"import_state\", \"expr\"]}";
    }

    @Override
    public Result<ToolResult, String> toolRun(CacheReal cache, JsonValueObject args) {
        return switch (ToolArgs.location(cache, args)) {
            case Result.Err<ToolArgs.Location, String> result -> Result.err(result.error());
            case Result.Ok<ToolArgs.Location, String> result ->
                switch (ToolTarget.at(
                        cache, result.value().unit(), result.value().expr())) {
                    case Result.Err<ToolTarget, String> target -> Result.err(target.error());
                    case Result.Ok<ToolTarget, String> target -> {
                        var uses = new TList<JsonValue>();
                        for (var use : ToolTarget.uses(cache, target.value())) {
                            var item = new TOrderedMap<String, JsonValue>();
                            item.put(
                                    "location",
                                    ToolArgs.locationJson(
                                            ToolTarget.specOf(cache, use.loc().source()),
                                            use.loc().expr()));
                            item.put("kind", new JsonValueString(use.kind()));
                            uses.add(new JsonValueObject(item));
                        }
                        var report = new TOrderedMap<String, JsonValue>();
                        report.put("uses", new JsonValueArray(uses));
                        yield Result.ok(new ToolResult(new TList<>(), new JsonValueObject(report)));
                    }
                };
        };
    }
}
