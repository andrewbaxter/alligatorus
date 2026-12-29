package compilerxyz.main.langhelp.tools;

import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.langhelp.CacheView;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.main.safejson.JsonValueArray;
import compilerxyz.main.safejson.JsonValueBoolean;
import compilerxyz.main.safejson.JsonValueNull;
import compilerxyz.main.safejson.JsonValueNumber;
import compilerxyz.main.safejson.JsonValueNumberFloat;
import compilerxyz.main.safejson.JsonValueNumberInt;
import compilerxyz.main.safejson.JsonValueObject;
import compilerxyz.main.safejson.JsonValueString;
import compilerxyz.main.safejson.JsonValues;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;
import compilerxyz.prelude.util.TSet;
import java.io.IOException;

public final class ToolRename implements Tool {
    public static final String LITERAL_PATH = ".variant.literal.str";

    @Override
    public String toolName() {
        return "rename";
    }

    @Override
    public String toolDescription() {
        return "Rename the binding, field, method or union variant defined or used at an expression, across every"
                + " compiled module; sites whose name is not a source string literal are reported, not edited. The"
                + " current text of every site is read from the modules, so renames can be applied one after"
                + " another without recompiling in between.";
    }

    @Override
    public String toolArgsSchemaJson() {
        return "{\"type\": \"object\", \"properties\": {" + ToolArgs.LOCATION_PROPERTIES
                + ", \"name\": {\"type\": \"string\", \"description\": \"the new name\"}},"
                + " \"required\": [\"source\", \"import_state\", \"expr\", \"name\"]}";
    }

    private static Opt<String> literalAt(JsonValue value, long id) {
        return switch (value) {
            case JsonValueObject json -> {
                var idOpt = json.get("id");
                var matches = idOpt.optIsSome()
                        && switch (idOpt.optUnwrap()) {
                            case JsonValueNumberInt jsonValue -> jsonValue.value() == id;
                            case JsonValueNumberFloat jsonValue -> false;
                            case JsonValueObject jsonValue -> false;
                            case JsonValueArray jsonValue -> false;
                            case JsonValueString jsonValue -> false;
                            case JsonValueBoolean jsonValue -> false;
                            case JsonValueNull jsonValue -> false;
                        };
                if (matches) {
                    var variant = json.get("variant");
                    if (variant.optIsNone()) yield Opt.none();
                    var literal = switch (variant.optUnwrap()) {
                        case JsonValueObject variantObject -> variantObject.get("literal");
                        case JsonValueArray variantObject -> Opt.<JsonValue>none();
                        case JsonValueString variantObject -> Opt.<JsonValue>none();
                        case JsonValueNumber variantObject -> Opt.<JsonValue>none();
                        case JsonValueBoolean variantObject -> Opt.<JsonValue>none();
                        case JsonValueNull variantObject -> Opt.<JsonValue>none();
                    };
                    if (literal.optIsNone()) yield Opt.none();
                    yield ToolArgs.string(literal.optUnwrap(), "str");
                }
                for (var key : json.keys()) {
                    for (var inner :
                            ToolModule.jsonExprFieldExprs(key, json.get(key).optUnwrap())) {
                        var found = literalAt(inner, id);
                        if (found.optIsSome()) yield found;
                    }
                }
                yield Opt.none();
            }
            case JsonValueArray json -> {
                for (var element : json.elements()) {
                    var found = literalAt(element, id);
                    if (found.optIsSome()) yield found;
                }
                yield Opt.none();
            }
            case JsonValueString json -> Opt.none();
            case JsonValueNumber json -> Opt.none();
            case JsonValueBoolean json -> Opt.none();
            case JsonValueNull json -> Opt.none();
        };
    }

    @Override
    public Result<ToolResult, String> toolRun(CacheView cache, JsonValueObject args) {
        var nameOpt = ToolArgs.string(args, "name");
        if (nameOpt.optIsNone()) return Result.err("missing string argument: name");
        var name = nameOpt.optUnwrap();
        ToolTarget target;
        switch (ToolArgs.location(cache, args)) {
            case Result.Err<ToolArgs.Location, String> result -> {
                return Result.err(result.error());
            }
            case Result.Ok<ToolArgs.Location, String> result -> {
                switch (ToolTarget.at(
                        cache, result.value().unit(), result.value().expr())) {
                    case Result.Err<ToolTarget, String> found -> {
                        return Result.err(found.error());
                    }
                    case Result.Ok<ToolTarget, String> found -> target = found.value();
                }
            }
        }
        Opt<String> from = switch (target) {
            case ToolTarget.Field targetVariant ->
                switch (targetVariant.key()) {
                    case ConstKey.Str key -> Opt.some(key.value());
                    case ConstKey.Int key -> Opt.none();
                    case ConstKey.Bool key -> Opt.none();
                    case ConstKey.Uniq key -> Opt.none();
                    case ConstKey.Record key -> Opt.none();
                };
            case ToolTarget.Local targetVariant -> Opt.none();
        };
        var stringKey = switch (target) {
            case ToolTarget.Field targetVariant -> from.optIsSome();
            case ToolTarget.Local targetVariant -> true;
        };
        if (!stringKey) return Result.err("only string keys can be renamed");
        var literals = new TOrderedMap<ToolTarget.Site, Boolean>();
        var uncovered = new TList<ToolUncovered>();
        var uncoveredSeen = new TSet<ToolTarget.Site>();
        for (var use : ToolTarget.uses(cache, target)) {
            if (use.literal().optIsSome() && use.literal().optUnwrap().expr().optIsSome()) {
                literals.put(ToolTarget.Site.of(use.literal().optUnwrap()), true);
                continue;
            }
            var at = new ToolTarget.Site(use.loc().source(), use.loc().expr().optUnwrapOr(-1L));
            if (!uncoveredSeen.add(at)) continue;
            var reason = switch (use.kind()) {
                case "field_use_untyped" ->
                    "the receiver type has no metadata, so the use cannot be tied to a definition";
                case "bind" -> "the binding name is not a source literal";
                case "scope_use" -> "the name is not a source literal";
                default -> "the key is not a source literal";
            };
            uncovered.add(new ToolUncovered(
                    ToolTarget.specOf(cache, at.source()), use.loc().expr(), reason));
        }
        var edits = new TList<ToolEdit>();
        var texts = new TOrderedMap<Long, JsonValue>();
        Opt<String> reads = Opt.none();
        for (var literal : literals.keySet()) {
            var spec = ToolTarget.specOf(cache, literal.source());
            switch (spec) {
                case SourceSpecAbsolute.Local sourceSpecAbsolute -> {}
                case SourceSpecAbsolute.Remote sourceSpecAbsolute -> {
                    uncovered.add(
                            new ToolUncovered(spec, Opt.some(literal.expr()), "the literal is in a remote source"));
                    continue;
                }
                case SourceSpecAbsolute.Virtual sourceSpecAbsolute -> {
                    uncovered.add(
                            new ToolUncovered(spec, Opt.some(literal.expr()), "the literal is in a virtual source"));
                    continue;
                }
            }
            if (texts.getOpt(literal.source()).optIsNone()) {
                var text = cache.cacheViewSourceText(spec);
                switch (text) {
                    case Result.Ok<String, String> result -> {
                        try {
                            texts.put(literal.source(), JsonValues.parse(result.value()));
                        } catch (IOException e) {
                            return Result.err(spec.sourceSpecAbsoluteSpecKey() + " is not a module: " + e.getMessage());
                        }
                    }
                    case Result.Err<String, String> result -> {
                        return Result.err("cannot read " + spec.sourceSpecAbsoluteSpecKey() + ": " + result.error());
                    }
                }
            }
            var current = literalAt(texts.getOpt(literal.source()).optUnwrap(), literal.expr());
            if (current.optIsNone()) {
                return Result.err("expression " + literal.expr() + " in " + spec.sourceSpecAbsoluteSpecKey()
                        + " is not a string literal: the module changed since it was compiled");
            }
            if (reads.optIsNone()) reads = current;
            if (!reads.optUnwrap().equals(current.optUnwrap())) {
                return Result.err("expression " + literal.expr() + " in " + spec.sourceSpecAbsoluteSpecKey()
                        + " reads '" + current.optUnwrap() + "' while another site of the same name reads '"
                        + reads.optUnwrap() + "': the sites changed since they were compiled");
            }
            edits.add(new ToolEdit(spec, Opt.some(literal.expr()), LITERAL_PATH, new JsonValueString(name)));
        }
        var uncoveredJson = new TList<JsonValue>(uncovered.size());
        for (var entry : uncovered) {
            var item = new TOrderedMap<String, JsonValue>();
            item.put("location", ToolArgs.locationJson(entry.source(), entry.expr()));
            item.put("reason", new JsonValueString(entry.reason()));
            uncoveredJson.add(new JsonValueObject(item));
        }
        var report = new TOrderedMap<String, JsonValue>();
        report.put("uncovered", new JsonValueArray(uncoveredJson));
        return Result.ok(new ToolResult(edits, new JsonValueObject(report)));
    }
}
