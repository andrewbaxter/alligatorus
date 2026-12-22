package compilerxyz.main.langhelp.tools;

import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.langhelp.cache.CacheReal;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.main.safejson.JsonValueArray;
import compilerxyz.main.safejson.JsonValueBoolean;
import compilerxyz.main.safejson.JsonValueObject;
import compilerxyz.main.safejson.JsonValueString;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;
import java.nio.file.Path;

public final class ToolMove implements Tool {
    public static final String RECORD_ENTRIES_PATH = ".variant.record";

    @Override
    public String toolName() {
        return "move";
    }

    @Override
    public String toolDescription() {
        return "Move a module-level binding to another module. Imports the binding reads are copied to the"
                + " destination with their paths adjusted; the destination exports the binding from its returned"
                + " record (added when missing); the source module re-exports it from the destination when it"
                + " exports or reads it, so other modules keep working. Refused when the binding reads another"
                + " module-level binding that is not an import, when the destination imports the source module,"
                + " or when the destination already binds the name.";
    }

    @Override
    public String toolArgsSchemaJson() {
        return "{\"type\": \"object\", \"properties\": {" + ToolArgs.LOCATION_PROPERTIES
                + ", \"destination\": {\"type\": \"string\", \"description\": \"the destination module's path,"
                + " absolute or relative to the source module\"}},"
                + " \"required\": [\"source\", \"import_state\", \"expr\", \"destination\"]}";
    }

    private record LocalImport(String name, String key, String path) {}

    private static Opt<LocalImport> localImport(SourceExpr statement) {
        return switch (statement.variant()) {
            case SourceExpr.Bind bind -> {
                var bindName = ToolModule.literalKey(bind.name());
                var bound = switch (bindName) {
                    case Opt.Some<ConstKey> opt ->
                        switch (opt.value()) {
                            case ConstKey.Str str -> Opt.some(str.value());
                            default -> Opt.<String>none();
                        };
                    case Opt.None<ConstKey> opt -> Opt.<String>none();
                };
                if (bound.optIsNone()) yield Opt.none();
                yield switch (bind.value().variant()) {
                    case SourceExpr.Field field ->
                        switch (field.base().variant()) {
                            case SourceExpr.Import imported -> {
                                var key = ToolModule.literalKey(field.key());
                                if (key.optIsNone()) yield Opt.none();
                                yield switch (imported.arg().variant()) {
                                    case SourceExpr.Record record -> {
                                        if (record.entries().size() != 1) yield Opt.none();
                                        var entry = record.entries().get(0);
                                        if (!ToolModule.literalKey(entry.key()).equals(key)) yield Opt.none();
                                        yield switch (entry.value().variant()) {
                                            case SourceExpr.Call call -> {
                                                var path = ToolModule.literalKey(call.arg());
                                                var isLocal = switch (call.func()
                                                        .variant()) {
                                                    case SourceExpr.Field local ->
                                                        ToolModule.literalKey(local.key())
                                                                        .equals(Opt.some(new ConstKey.Str("local")))
                                                                && switch (local.base()
                                                                        .variant()) {
                                                                    case SourceExpr.Field sourceField ->
                                                                        ToolModule.literalKey(sourceField.key())
                                                                                        .equals(Opt.some(
                                                                                                new ConstKey.Str(
                                                                                                        "source")))
                                                                                && switch (sourceField
                                                                                        .base()
                                                                                        .variant()) {
                                                                                    case SourceExpr.ScopeUse root ->
                                                                                        ToolModule.literalKey(
                                                                                                        root.key())
                                                                                                .equals(
                                                                                                        Opt.some(
                                                                                                                new ConstKey
                                                                                                                        .Str(
                                                                                                                        Eval
                                                                                                                                .KEY_BUILTINS)));
                                                                                    default -> false;
                                                                                };
                                                                    default -> false;
                                                                };
                                                    default -> false;
                                                };
                                                if (!isLocal || path.optIsNone()) yield Opt.none();
                                                yield switch (path.optUnwrap()) {
                                                    case ConstKey.Str str ->
                                                        switch (key.optUnwrap()) {
                                                            case ConstKey.Str keyStr ->
                                                                Opt.some(new LocalImport(
                                                                        bound.optUnwrap(),
                                                                        keyStr.value(),
                                                                        str.value()));
                                                            default -> Opt.<LocalImport>none();
                                                        };
                                                    default -> Opt.none();
                                                };
                                            }
                                            default -> Opt.none();
                                        };
                                    }
                                    default -> Opt.none();
                                };
                            }
                            default -> Opt.none();
                        };
                    default -> Opt.none();
                };
            }
            default -> Opt.none();
        };
    }

    private static SourceExpr importExpr(String key, String path, Opt<SourceExpr> member) {
        var local = ToolModule.fresh(
                new SourceExpr.Call(ToolModule.builtinPath("source.local"), ToolModule.freshStr(path)));
        var imported = ToolModule.fresh(new SourceExpr.Field(
                ToolModule.fresh(new SourceExpr.Import(ToolModule.fresh(
                        new SourceExpr.Record(TList.of(new SourceExpr.RecordEntry(ToolModule.freshStr(key), local)))))),
                ToolModule.freshStr(key)));
        return member.optIsSome() ? ToolModule.fresh(new SourceExpr.Field(imported, member.optUnwrap())) : imported;
    }

    @Override
    public Result<ToolResult, String> toolRun(CacheReal cache, JsonValueObject args) {
        var destinationOpt = ToolArgs.string(args, "destination");
        if (destinationOpt.optIsNone()) return Result.err("missing string argument: destination");
        ToolArgs.Location location;
        switch (ToolArgs.location(cache, args)) {
            case Result.Err<ToolArgs.Location, String> result -> {
                return Result.err(result.error());
            }
            case Result.Ok<ToolArgs.Location, String> result -> location = result.value();
        }
        Path sourcePath;
        switch (location.spec()) {
            case SourceSpecAbsolute.Local spec ->
                sourcePath = Path.of(spec.path()).toAbsolutePath().normalize();
            case SourceSpecAbsolute.Remote spec -> {
                return Result.err("only bindings of local modules can be moved");
            }
            case SourceSpecAbsolute.Virtual spec -> {
                return Result.err("only bindings of local modules can be moved");
            }
        }
        var sourceParent = sourcePath.getParent();
        var sourceDir = sourceParent == null ? Path.of("") : sourceParent;
        var destinationPath =
                sourceDir.resolve(destinationOpt.optUnwrap()).toAbsolutePath().normalize();
        if (destinationPath.equals(sourcePath)) return Result.err("the destination is the source module");
        var destinationSpec = new SourceSpecAbsolute.Local(destinationPath.toString());
        var destinationParent = destinationPath.getParent();
        var destinationDir = destinationParent == null ? Path.of("") : destinationParent;
        TList<SourceExpr> roots;
        switch (ToolModule.roots(cache, location.spec())) {
            case Result.Err<TList<SourceExpr>, String> loaded -> {
                return Result.err(loaded.error());
            }
            case Result.Ok<TList<SourceExpr>, String> loaded -> roots = loaded.value();
        }
        TList<SourceExpr> destination;
        switch (ToolModule.roots(cache, destinationSpec)) {
            case Result.Err<TList<SourceExpr>, String> loaded -> {
                return Result.err(loaded.error());
            }
            case Result.Ok<TList<SourceExpr>, String> loaded -> destination = loaded.value();
        }
        var path = ToolModule.pathTo(roots, location.expr());
        if (path.isEmpty()) return Result.err("no expression " + location.expr() + " in the module");
        var statement = path.get(0);
        ConstKey.Str name;
        SourceExpr value;
        SourceExpr nameLiteral;
        switch (statement.variant()) {
            case SourceExpr.Bind variant -> {
                var key = ToolModule.literalKey(variant.name());
                if (key.optIsNone()) return Result.err("the binding's name is not a literal");
                switch (key.optUnwrap()) {
                    case ConstKey.Str str -> name = str;
                    default -> {
                        return Result.err("the binding's name is not a string");
                    }
                }
                value = variant.value();
                nameLiteral = variant.name();
            }
            default -> {
                return Result.err("the expression is not inside a module-level binding");
            }
        }
        var index = roots.indexOf(statement);
        for (var other : destination) {
            var imported = localImport(other);
            if (imported.optIsSome()
                    && destinationDir
                            .resolve(imported.optUnwrap().path())
                            .toAbsolutePath()
                            .normalize()
                            .equals(sourcePath)) {
                return Result.err("the destination imports the source module, so the move would be circular");
            }
            var bound = switch (other.variant()) {
                case SourceExpr.Bind variant -> ToolModule.literalKey(variant.name());
                default -> Opt.<ConstKey>none();
            };
            if (bound.equals(Opt.some(name))) {
                return Result.err("the destination already binds " + name.constKeyToCanonical());
            }
        }
        var valueIds = new TList<Long>();
        ToolModule.ids(value, valueIds);
        var uses = new TList<SourceExpr>();
        ToolModule.scopeUses(value, uses);
        var copiedImports = new TOrderedMap<String, LocalImport>();
        for (var use : uses) {
            var key = switch (use.variant()) {
                case SourceExpr.ScopeUse variant -> ToolModule.literalKey(variant.key());
                default -> throw new IllegalStateException("scopeUses yielded a non-use");
            };
            if (key.optIsNone()) continue;
            var binder =
                    ToolModule.resolve(roots, ToolModule.pathTo(roots, use.id().value()), key.optUnwrap());
            if (binder.optIsNone() || valueIds.contains(binder.optUnwrap())) continue;
            var binderPath = ToolModule.pathTo(roots, binder.optUnwrap());
            var imported = binderPath.size() == 1 ? localImport(binderPath.get(0)) : Opt.<LocalImport>none();
            if (imported.optIsNone()) {
                return Result.err("the binding reads " + key.optUnwrap().constKeyToCanonical()
                        + ", which is bound in the module and is not an import of a local module");
            }
            copiedImports.put(imported.optUnwrap().name(), imported.optUnwrap());
        }
        var copies = new TList<JsonValue>();
        var copiedNames = new TList<JsonValue>();
        for (var imported : copiedImports.values()) {
            var target = sourceDir.resolve(imported.path()).toAbsolutePath().normalize();
            Opt<LocalImport> existing = Opt.none();
            for (var other : destination) {
                var otherImport = localImport(other);
                if (otherImport.optIsSome() && otherImport.optUnwrap().name().equals(imported.name()))
                    existing = otherImport;
            }
            if (existing.optIsSome()) {
                var existingTarget = destinationDir
                        .resolve(existing.optUnwrap().path())
                        .toAbsolutePath()
                        .normalize();
                if (!existingTarget.equals(target)) {
                    return Result.err("the destination binds " + imported.name()
                            + " to another module than the one the binding reads");
                }
                continue;
            }
            var relative = destinationDir.relativize(target).toString();
            copies.add(ToolModule.copy(
                    ToolModule.fresh(new SourceExpr.Bind(
                            ToolModule.freshStr(imported.name()), importExpr(imported.key(), relative, Opt.none()))),
                    true));
            copiedNames.add(new JsonValueString(imported.name()));
        }
        var exported = false;
        var readElsewhere = false;
        for (var other : roots) {
            if (other.id().equals(statement.id())) continue;
            var otherUses = new TList<SourceExpr>();
            ToolModule.scopeUses(other, otherUses);
            for (var use : otherUses) {
                var key = switch (use.variant()) {
                    case SourceExpr.ScopeUse variant -> ToolModule.literalKey(variant.key());
                    default -> throw new IllegalStateException("scopeUses yielded a non-use");
                };
                if (!key.equals(Opt.some(name))) continue;
                if (ToolModule.resolve(roots, ToolModule.pathTo(roots, use.id().value()), name)
                        .equals(Opt.some(statement.id().value()))) {
                    readElsewhere = true;
                    exported = exported
                            || switch (other.variant()) {
                                case SourceExpr.Return variant -> true;
                                default -> false;
                            };
                }
            }
        }
        var edits = new TList<ToolEdit>();
        var sourceContainer = new ToolEdit.Container(Opt.none(), ToolModule.ROOT_EXPRS_PATH, index);
        if (readElsewhere) {
            var relative = sourceDir.relativize(destinationPath).toString();
            var reexport = new SourceExpr(
                    statement.id(),
                    new SourceExpr.Bind(
                            nameLiteral,
                            importExpr(name.value(), relative, Opt.some(ToolModule.freshStr(name.value())))));
            edits.add(sourceContainer.splice(
                    location.spec(), 1, new JsonValueArray(TList.of(ToolModule.copy(reexport, true)))));
        } else {
            edits.add(sourceContainer.splice(location.spec(), 1, new JsonValueArray(new TList<>())));
        }
        Opt<SourceExpr> destinationReturn = Opt.none();
        if (!destination.isEmpty()) {
            var last = destination.get(destination.size() - 1);
            switch (last.variant()) {
                case SourceExpr.Return variant -> {
                    if (variant.label().optIsSome() || variant.value().optIsNone()) {
                        return Result.err("the destination ends with a return that yields no module value");
                    }
                    switch (variant.value().optUnwrap().variant()) {
                        case SourceExpr.Record record -> destinationReturn = Opt.some(last);
                        default -> {
                            return Result.err("the destination's module value is not a record literal");
                        }
                    }
                }
                default -> {}
            }
        }
        var moved = new TList<JsonValue>();
        moved.addAll(copies);
        moved.add(ToolModule.copy(
                ToolModule.fresh(new SourceExpr.Bind(ToolModule.freshStr(name.value()), ToolModule.freshCopy(value))),
                true));
        var insertAt = destinationReturn.optIsSome() ? destination.size() - 1 : destination.size();
        edits.add(new ToolEdit.Container(Opt.none(), ToolModule.ROOT_EXPRS_PATH, insertAt)
                .splice(destinationSpec, 0, new JsonValueArray(moved)));
        var exportEntry = new SourceExpr.RecordEntry(
                ToolModule.freshStr(name.value()),
                ToolModule.fresh(new SourceExpr.ScopeUse(ToolModule.freshStr(name.value()))));
        switch (destinationReturn) {
            case Opt.Some<SourceExpr> opt -> {
                var record = switch (opt.value().variant()) {
                    case SourceExpr.Return variant -> variant.value().optUnwrap();
                    default -> throw new IllegalStateException("destinationReturn is a return");
                };
                var count = switch (record.variant()) {
                    case SourceExpr.Record variant -> variant.entries().size();
                    default -> throw new IllegalStateException("destinationReturn yields a record");
                };
                for (var entry : switch (record.variant()) {
                    case SourceExpr.Record variant -> variant.entries();
                    default -> throw new IllegalStateException("destinationReturn yields a record");
                }) {
                    if (ToolModule.literalKey(entry.key()).equals(Opt.some(name))) {
                        return Result.err("the destination already exports " + name.constKeyToCanonical());
                    }
                }
                var entryJson = ToolModule.copy(ToolModule.fresh(new SourceExpr.Record(TList.of(exportEntry))), true);
                var entries = switch (entryJson) {
                    case JsonValueObject json ->
                        switch (json.get("variant").optUnwrap()) {
                            case JsonValueObject variant ->
                                variant.get("record").optUnwrap();
                            default -> throw new IllegalStateException("record variant is an object");
                        };
                    default -> throw new IllegalStateException("an expression is an object");
                };
                edits.add(new ToolEdit(
                        destinationSpec,
                        Opt.some(record.id().value()),
                        RECORD_ENTRIES_PATH + "[" + count + ":" + count + "]",
                        entries));
            }
            case Opt.None<SourceExpr> opt -> {
                var ret = ToolModule.fresh(new SourceExpr.Return(
                        Opt.none(), Opt.some(ToolModule.fresh(new SourceExpr.Record(TList.of(exportEntry))))));
                edits.add(new ToolEdit.Container(Opt.none(), ToolModule.ROOT_EXPRS_PATH, insertAt + moved.size())
                        .splice(destinationSpec, 0, new JsonValueArray(TList.of(ToolModule.copy(ret, true)))));
            }
        }
        var report = new TOrderedMap<String, JsonValue>();
        report.put("name", new JsonValueString(name.value()));
        report.put("destination", new JsonValueString(destinationPath.toString()));
        report.put("imports_copied", new JsonValueArray(copiedNames));
        report.put("reexported", new JsonValueBoolean(readElsewhere));
        report.put("exported_before", new JsonValueBoolean(exported));
        return Result.ok(new ToolResult(edits, new JsonValueObject(report)));
    }
}
