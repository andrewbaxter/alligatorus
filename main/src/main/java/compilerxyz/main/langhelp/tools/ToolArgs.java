package compilerxyz.main.langhelp.tools;

import compilerxyz.main.eval.CompileConfigId;
import compilerxyz.main.eval.CompileId;
import compilerxyz.main.langhelp.cache.CacheReal;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.main.safejson.JsonValueArray;
import compilerxyz.main.safejson.JsonValueBoolean;
import compilerxyz.main.safejson.JsonValueNull;
import compilerxyz.main.safejson.JsonValueNumber;
import compilerxyz.main.safejson.JsonValueNumberFloat;
import compilerxyz.main.safejson.JsonValueNumberInt;
import compilerxyz.main.safejson.JsonValueObject;
import compilerxyz.main.safejson.JsonValueString;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TOrderedMap;

public final class ToolArgs {
    private ToolArgs() {}

    public static final String LOCATION_PROPERTIES = """
            "source": {"description": "the module, as the language server names it", "oneOf": [
              {"type": "object", "properties": {"local": {"type": "object", "properties": {"path": {"type": "string"}},
                "required": ["path"]}}, "required": ["local"]},
              {"type": "object", "properties": {"remote": {"type": "object", "properties": {"spec": {"type": "string"}},
                "required": ["spec"]}}, "required": ["remote"]}]},
            "import_state": {"type": "integer", "description": "the compile config id the module was compiled under"},
            "expr": {"type": "integer", "description": "the id of the expression at the cursor"}""";

    public record Location(SourceSpecAbsolute spec, CompileId unit, long expr) {}

    public static Result<Location, String> location(CacheReal cache, JsonValueObject args) {
        var sourceOpt = args.get("source");
        if (sourceOpt.optIsNone()) return Result.err("missing argument: source");
        SourceSpecAbsolute spec;
        switch (sourceOpt.optUnwrap()) {
            case JsonValueObject source -> {
                var local = source.get("local");
                var remote = source.get("remote");
                if (local.optIsSome()) {
                    var path = string(local.optUnwrap(), "path");
                    if (path.optIsNone()) return Result.err("source.local needs a string path");
                    spec = new SourceSpecAbsolute.Local(path.optUnwrap());
                } else if (remote.optIsSome()) {
                    var key = string(remote.optUnwrap(), "spec");
                    if (key.optIsNone()) return Result.err("source.remote needs a string spec");
                    spec = SourceSpecAbsolute.sourceSpecAbsoluteParseKey(key.optUnwrap());
                } else {
                    return Result.err("source must be {local: {path}} or {remote: {spec}}");
                }
            }
            case JsonValueArray source -> {
                return Result.err("source must be an object");
            }
            case JsonValueString source -> {
                return Result.err("source must be an object");
            }
            case JsonValueNumber source -> {
                return Result.err("source must be an object");
            }
            case JsonValueBoolean source -> {
                return Result.err("source must be an object");
            }
            case JsonValueNull source -> {
                return Result.err("source must be an object");
            }
        }
        var importState = integer(args, "import_state");
        if (importState.optIsNone()) return Result.err("missing integer argument: import_state");
        var expr = integer(args, "expr");
        if (expr.optIsNone()) return Result.err("missing integer argument: expr");
        var unit = new CompileId(new CompileConfigId(importState.optUnwrap()), cache.sourcesIdFor(spec));
        return Result.ok(new Location(spec, unit, expr.optUnwrap()));
    }

    public static Opt<String> string(JsonValue holder, String key) {
        return switch (holder) {
            case JsonValueObject object -> {
                var value = object.get(key);
                if (value.optIsNone()) yield Opt.none();
                yield switch (value.optUnwrap()) {
                    case JsonValueString json -> Opt.some(json.value());
                    case JsonValueObject json -> Opt.none();
                    case JsonValueArray json -> Opt.none();
                    case JsonValueNumber json -> Opt.none();
                    case JsonValueBoolean json -> Opt.none();
                    case JsonValueNull json -> Opt.none();
                };
            }
            case JsonValueArray object -> Opt.none();
            case JsonValueString object -> Opt.none();
            case JsonValueNumber object -> Opt.none();
            case JsonValueBoolean object -> Opt.none();
            case JsonValueNull object -> Opt.none();
        };
    }

    public static Opt<Long> integer(JsonValueObject object, String key) {
        var value = object.get(key);
        if (value.optIsNone()) return Opt.none();
        return switch (value.optUnwrap()) {
            case JsonValueNumberInt json -> Opt.some(json.value());
            case JsonValueNumberFloat json -> Opt.none();
            case JsonValueString json -> Opt.none();
            case JsonValueObject json -> Opt.none();
            case JsonValueArray json -> Opt.none();
            case JsonValueBoolean json -> Opt.none();
            case JsonValueNull json -> Opt.none();
        };
    }

    public static JsonValue locationJson(SourceSpecAbsolute spec, Opt<Long> expr) {
        var sourceInner = new TOrderedMap<String, JsonValue>();
        var source = new TOrderedMap<String, JsonValue>();
        switch (spec) {
            case SourceSpecAbsolute.Local sourceSpecAbsolute -> {
                sourceInner.put("path", new JsonValueString(sourceSpecAbsolute.path()));
                source.put("local", new JsonValueObject(sourceInner));
            }
            case SourceSpecAbsolute.Remote sourceSpecAbsolute -> {
                sourceInner.put("spec", new JsonValueString(spec.sourceSpecAbsoluteSpecKey()));
                source.put("remote", new JsonValueObject(sourceInner));
            }
            case SourceSpecAbsolute.Virtual sourceSpecAbsolute -> {
                sourceInner.put("spec", new JsonValueString(spec.sourceSpecAbsoluteSpecKey()));
                source.put("virtual", new JsonValueObject(sourceInner));
            }
        }
        var out = new TOrderedMap<String, JsonValue>();
        out.put("source", new JsonValueObject(source));
        out.put(
                "expr",
                switch (expr) {
                    case Opt.Some<Long> opt -> new JsonValueNumberInt(opt.value());
                    case Opt.None<Long> opt -> new JsonValueNull();
                });
        return new JsonValueObject(out);
    }
}
