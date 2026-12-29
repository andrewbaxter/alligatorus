package compilerxyz.main.langhelp.tools;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.TraceEntry;
import compilerxyz.main.eval.TypeMetadata;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.gen.GenSourceInterfaceResult;
import compilerxyz.main.gen.GenSourceObjectBuilder;
import compilerxyz.main.gen.codec.UniqueCodec;
import compilerxyz.main.langhelp.CacheDamaged;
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

public final class ToolInlineInterface implements Tool {
    @Override
    public String toolName() {
        return "inline_interface";
    }

    @Override
    public String toolDescription() {
        return "Remove an interface that exactly one object implements: every use of the interface's type value in"
                + " the module becomes the object's type, and the interface's declaration, methods and the object's"
                + " impl_interface are deleted. Uses in other modules are reported, not edited.";
    }

    @Override
    public String toolArgsSchemaJson() {
        return "{\"type\": \"object\", \"properties\": {" + ToolArgs.LOCATION_PROPERTIES
                + "}, \"required\": [\"source\", \"import_state\", \"expr\"]}";
    }

    private record Deletion(ToolEdit.Container container, SourceExpr statement) {}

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
        var interfaceBuilder = GenSourceInterfaceResult.dynamicType().identity();
        Opt<Long> ifaceBind = Opt.none();
        for (int i = path.size() - 1; i >= 0 && ifaceBind.optIsNone(); i--) {
            var ancestor = path.get(i);
            if (ToolIntroduceInterface.creationOf(trace, source, ancestor, ToolIntroduceInterface.KEY_INTERFACE)
                    .optIsSome()) {
                ifaceBind = Opt.some(ToolModule.unannotated(ancestor).id().value());
                break;
            }
            var named = ToolModule.builderName(trace, source, ancestor, interfaceBuilder);
            if (named.optIsNone()) continue;
            var ancestorPath = new TList<SourceExpr>();
            for (int j = 0; j <= i; j++) ancestorPath.add(path.get(j));
            ifaceBind = ToolModule.resolve(roots, ancestorPath, named.optUnwrap());
        }
        if (ifaceBind.optIsNone()) return Result.err("the expression is not an interface's declaration or use");
        var ifacePath = ToolModule.pathTo(roots, ifaceBind.optUnwrap());
        var iface = ifacePath.get(ifacePath.size() - 1);
        if (ToolIntroduceInterface.creationOf(trace, source, iface, ToolIntroduceInterface.KEY_INTERFACE)
                .optIsNone()) {
            return Result.err("the interface builder is not bound to a definition set's interface");
        }
        var ifaceName = switch (iface.variant()) {
            case SourceExpr.Bind variant ->
                ToolModule.literalKey(variant.name()).optUnwrap();
            default -> throw new IllegalStateException("creationOf accepted a non-bind");
        };
        var container = ToolModule.containerOf(roots, ifacePath);
        if (container.optIsNone()) return Result.err("the interface declaration is not a statement");
        var ifaceParent = ToolModule.pathParent(ifacePath);
        var siblings = ifaceParent.optIsNone()
                ? roots
                : switch (ifaceParent.optUnwrap().variant()) {
                    case SourceExpr.Seq variant -> variant.exprs();
                    default -> throw new IllegalStateException("containerOf yielded a non-sequence");
                };
        var deletions = new TList<Deletion>();
        deletions.add(new Deletion(container.optUnwrap(), iface));
        Opt<Unique> identity = Opt.none();
        for (int i = container.optUnwrap().index() + 1; i < siblings.size(); i++) {
            var statement = siblings.get(i);
            var named = ToolModule.builderName(trace, source, statement, interfaceBuilder);
            if (!named.equals(Opt.some(ifaceName))) continue;
            var statementPath = ifaceParent.optIsNone()
                    ? new TList<SourceExpr>()
                    : ToolModule.pathThrough(ifacePath, ifaceParent.optUnwrap());
            statementPath.add(statement);
            if (!ToolModule.resolve(roots, statementPath, ifaceName).equals(ifaceBind)) continue;
            deletions.add(new Deletion(
                    new ToolEdit.Container(
                            container.optUnwrap().expr(), container.optUnwrap().path(), i),
                    statement));
            for (var entry : trace) {
                if (entry.loc().source() != source
                        || !entry.loc()
                                .expr()
                                .equals(Opt.some(
                                        ToolModule.unannotated(statement).id().value()))) continue;
                switch (entry.variant()) {
                    case TraceEntry.Variant.FieldDef variant -> identity = Opt.some(variant.identity());
                    default -> {}
                }
            }
        }
        if (identity.optIsNone()) {
            return Result.err("the interface declares no method that the last compile evaluated");
        }
        var ifaceIdentity = identity.optUnwrap();
        var ifaceBindId = ifaceBind;
        var objectBuilder = GenSourceObjectBuilder.dynamicType().identity();
        var implementors = new TList<ConstKey>();
        var implStatements = new TList<Deletion>();
        var typeUses = new TList<TList<SourceExpr>>();
        var visitPath = new TList<SourceExpr>();
        for (var root : roots) {
            ToolModule.walk(visitPath, root, at -> {
                var expr = at.get(at.size() - 1);
                switch (expr.variant()) {
                    case SourceExpr.Field variant -> {
                        if (!ToolModule.literalKey(variant.key())
                                .equals(Opt.some(new ConstKey.Str(ToolIntroduceInterface.KEY_TYPE)))) return;
                        var useIdentity = ToolModule.fieldUseIdentity(
                                trace, source, expr.id().value());
                        if (useIdentity.optIsNone()
                                || !ToolTarget.sameDefinition(useIdentity.optUnwrap(), interfaceBuilder)) return;
                        var baseName =
                                switch (ToolModule.unannotated(variant.base()).variant()) {
                                    case SourceExpr.ScopeUse base -> ToolModule.literalKey(base.key());
                                    default -> Opt.<ConstKey>none();
                                };
                        if (baseName.optIsNone()
                                || !ToolModule.resolve(roots, at, baseName.optUnwrap())
                                        .equals(ifaceBindId)) return;
                        typeUses.add(TList.from(at));
                    }
                    case SourceExpr.Call variant -> {
                        var statementContainer = ToolModule.containerOf(roots, at);
                        if (statementContainer.optIsNone()) return;
                        Opt<ConstKey> objectName =
                                switch (ToolModule.unannotated(variant.func()).variant()) {
                                    case SourceExpr.Field func ->
                                        ToolModule.literalKey(func.key())
                                                        .equals(Opt.some(new ConstKey.Str(
                                                                ToolIntroduceInterface.KEY_IMPL_INTERFACE)))
                                                ? switch (ToolModule.unannotated(func.base())
                                                        .variant()) {
                                                    case SourceExpr.ScopeUse base -> ToolModule.literalKey(base.key());
                                                    default -> Opt.<ConstKey>none();
                                                }
                                                : Opt.<ConstKey>none();
                                    default -> Opt.none();
                                };
                        if (objectName.optIsNone()) return;
                        var funcIdentity = ToolModule.fieldUseIdentity(
                                trace,
                                source,
                                ToolModule.unannotated(variant.func()).id().value());
                        if (funcIdentity.optIsNone()
                                || !ToolTarget.sameDefinition(funcIdentity.optUnwrap(), objectBuilder)) return;
                        var ref = ToolExtractFunction.entryValue(variant.arg(), ToolIntroduceInterface.KEY_IFACE_REF);
                        if (ref.optIsNone()) return;
                        var refPath =
                                ToolModule.pathTo(roots, ref.optUnwrap().id().value());
                        var refersHere = switch (ToolModule.unannotated(ref.optUnwrap())
                                .variant()) {
                            case SourceExpr.Field refVariant ->
                                switch (ToolModule.unannotated(refVariant.base())
                                        .variant()) {
                                    case SourceExpr.ScopeUse base ->
                                        ToolModule.literalKey(refVariant.key())
                                                        .equals(Opt.some(
                                                                new ConstKey.Str(ToolIntroduceInterface.KEY_TYPE)))
                                                && ToolModule.literalKey(base.key())
                                                        .optIsSome()
                                                && ToolModule.resolve(
                                                                roots,
                                                                refPath,
                                                                ToolModule.literalKey(base.key())
                                                                        .optUnwrap())
                                                        .equals(ifaceBindId);
                                    default -> false;
                                };
                            case SourceExpr.ScopeUse refVariant -> {
                                var key = ToolModule.literalKey(refVariant.key());
                                if (key.optIsNone()) yield false;
                                var bound = ToolModule.resolve(roots, refPath, key.optUnwrap());
                                if (bound.optIsNone()) yield false;
                                var entry = ToolExtractFunction.bindEntry(trace, source, bound.optUnwrap());
                                yield entry.optIsSome()
                                        && entry.optUnwrap().valueIdentity().optIsSome()
                                        && ToolTarget.sameDefinition(
                                                entry.optUnwrap()
                                                        .valueIdentity()
                                                        .optUnwrap(),
                                                ifaceIdentity);
                            }
                            default -> false;
                        };
                        if (!refersHere) return;
                        implementors.add(objectName.optUnwrap());
                        implStatements.add(new Deletion(statementContainer.optUnwrap(), expr));
                    }
                    default -> {}
                }
            });
        }
        if (implementors.size() != 1) {
            return Result.err("the interface is implemented by " + implementors.size()
                    + " objects in this module; inline needs exactly one");
        }
        var uncovered = new TList<JsonValue>();
        var edits = new TList<ToolEdit>();
        var rewrittenCalls = new TList<Long>();
        var objectIdentities = new TList<Unique>();
        for (var unit : cache.cacheViewTraceUnits()) {
            var other = cache.cacheViewTrace(unit);
            if (other.optIsNone()) continue;
            var foreign = unit.source().value() != source;
            for (var entry : other.optUnwrap()) {
                switch (entry.variant()) {
                    case TraceEntry.Variant.Bind variant -> {
                        if (variant.metadata().optIsSome() && variant.identity().optIsSome()) {
                            var data = switch (variant.metadata().optUnwrap()) {
                                case Artifact.Inline artifactVariant ->
                                    artifactVariant.body().data();
                                case Artifact.Ref artifactVariant -> {
                                    var stored = cache.artifactsGet(artifactVariant.id());
                                    if (stored.optIsNone())
                                        throw new CacheDamaged("the trace refers to a missing metadata artifact");
                                    yield stored.optUnwrap().data();
                                }
                            };
                            var implementedAll = new TList<Unique>();
                            switch (data) {
                                case JsonValueObject json -> {
                                    var list = json.get(TypeMetadata.KEY_INTERFACES);
                                    if (list.optIsNone()) break;
                                    switch (list.optUnwrap()) {
                                        case JsonValueArray array -> {
                                            for (var element : array.elements())
                                                implementedAll.add(UniqueCodec.fromValue(element));
                                        }
                                        default -> throw new CacheDamaged("interfaces must be a list");
                                    }
                                }
                                default -> throw new CacheDamaged("type metadata must be a JSON object");
                            }

                            for (var implemented : implementedAll) {
                                if (!ToolTarget.sameDefinition(implemented, ifaceIdentity)) continue;
                                var seen = false;
                                for (var known : objectIdentities) {
                                    if (ToolTarget.sameDefinition(
                                            known, variant.identity().optUnwrap())) seen = true;
                                }
                                if (!seen)
                                    objectIdentities.add(variant.identity().optUnwrap());
                            }
                        }
                        if (foreign
                                && variant.valueIdentity().optIsSome()
                                && ToolTarget.sameDefinition(
                                        variant.valueIdentity().optUnwrap(), ifaceIdentity)) {
                            var item = new TOrderedMap<String, JsonValue>();
                            item.put(
                                    "location",
                                    ToolArgs.locationJson(
                                            ToolTarget.specOf(cache, entry.loc().source()),
                                            entry.loc().expr()));
                            item.put("reason", new JsonValueString("the interface type is bound in another module"));
                            uncovered.add(new JsonValueObject(item));
                        }
                    }
                    case TraceEntry.Variant.FieldUse variant -> {
                        if (variant.identity().optIsNone()
                                || !ToolTarget.sameDefinition(variant.identity().optUnwrap(), ifaceIdentity)
                                || entry.loc().expr().optIsNone()) continue;
                        if (!foreign) {
                            var refPath =
                                    ToolModule.pathTo(roots, entry.loc().expr().optUnwrap());
                            if (refPath.size() < 2) {
                                return Result.err("a method reference through the interface at expression "
                                        + entry.loc().expr().optUnwrap() + " is no longer in the module");
                            }
                            var field = refPath.get(refPath.size() - 1);
                            var call = ToolModule.pathParent(refPath).optUnwrap();
                            var key = switch (field.variant()) {
                                case SourceExpr.Field fieldVariant -> fieldVariant.key();
                                default -> throw new IllegalStateException("a field use at a non-field");
                            };
                            Opt<SourceExpr> rewritten = switch (call.variant()) {
                                case SourceExpr.Call callVariant -> {
                                    if (!ToolModule.unannotated(callVariant.func())
                                            .id()
                                            .equals(field.id())) yield Opt.none();
                                    yield switch (ToolModule.unannotated(callVariant.arg())
                                            .variant()) {
                                        case SourceExpr.Tuple argVariant -> {
                                            if (argVariant.exprs().isEmpty()) yield Opt.none();
                                            var rest = new TList<SourceExpr>();
                                            for (int i = 1;
                                                    i < argVariant.exprs().size();
                                                    i++)
                                                rest.add(argVariant.exprs().get(i));
                                            var self = argVariant.exprs().get(0);
                                            yield Opt.some(new SourceExpr(
                                                    call.id(),
                                                    new SourceExpr.Call(
                                                            ToolModule.annotatedMap(
                                                                    callVariant.func(),
                                                                    func -> new SourceExpr(
                                                                            func.id(),
                                                                            new SourceExpr.Field(self, key))),
                                                            ToolModule.annotatedMap(
                                                                    callVariant.arg(),
                                                                    arg -> new SourceExpr(
                                                                            arg.id(), new SourceExpr.Tuple(rest))))));
                                        }
                                        case SourceExpr.Record argVariant -> {
                                            Opt<SourceExpr> self = Opt.none();
                                            var rest = new TList<SourceExpr.RecordEntry>();
                                            for (var recordEntry : argVariant.entries()) {
                                                if (ToolModule.literalKey(recordEntry.key())
                                                        .equals(Opt.some(new ConstKey.Str("self")))) {
                                                    self = Opt.some(recordEntry.value());
                                                } else {
                                                    rest.add(recordEntry);
                                                }
                                            }
                                            if (self.optIsNone()) yield Opt.none();
                                            var selfValue = self.optUnwrap();
                                            yield Opt.some(new SourceExpr(
                                                    call.id(),
                                                    new SourceExpr.Call(
                                                            ToolModule.annotatedMap(
                                                                    callVariant.func(),
                                                                    func -> new SourceExpr(
                                                                            func.id(),
                                                                            new SourceExpr.Field(selfValue, key))),
                                                            ToolModule.annotatedMap(
                                                                    callVariant.arg(),
                                                                    arg -> new SourceExpr(
                                                                            arg.id(), new SourceExpr.Record(rest))))));
                                        }
                                        default -> Opt.none();
                                    };
                                }
                                case SourceExpr.Pipe callVariant ->
                                    ToolModule.unannotated(callVariant.func())
                                                    .id()
                                                    .equals(field.id())
                                            ? Opt.some(new SourceExpr(
                                                    call.id(),
                                                    new SourceExpr.Call(
                                                            ToolModule.annotatedMap(
                                                                    callVariant.func(),
                                                                    func -> new SourceExpr(
                                                                            func.id(),
                                                                            new SourceExpr.Field(
                                                                                    callVariant.self(), key))),
                                                            callVariant.arg())))
                                            : Opt.none();
                                default -> Opt.none();
                            };
                            if (rewritten.optIsNone()) {
                                return Result.err("the method reference through the interface at expression "
                                        + field.id().value() + " is not called with a receiver");
                            }
                            edits.add(new ToolEdit(
                                    location.spec(),
                                    Opt.some(call.id().value()),
                                    "",
                                    ToolModule.copy(rewritten.optUnwrap(), true)));
                            rewrittenCalls.add(call.id().value());
                            continue;
                        }
                        {
                            var item = new TOrderedMap<String, JsonValue>();
                            item.put(
                                    "location",
                                    ToolArgs.locationJson(
                                            ToolTarget.specOf(cache, entry.loc().source()),
                                            entry.loc().expr()));
                            item.put(
                                    "reason",
                                    new JsonValueString("a method is called through the interface in another module"));
                            uncovered.add(new JsonValueObject(item));
                        }
                    }
                    default -> {}
                }
            }
        }
        if (objectIdentities.size() > 1) {
            return Result.err("the interface is implemented by " + objectIdentities.size()
                    + " object types across the compiled modules; inline needs exactly one");
        }
        var objectName = implementors.get(0);
        var replaced = 0;
        for (var use : typeUses) {
            var useExpr = use.get(use.size() - 1);
            var insideDeleted = false;
            for (var deletion : implStatements) {
                for (var ancestor : use) {
                    if (ancestor.id().equals(deletion.statement().id())) insideDeleted = true;
                }
            }
            for (var deletion : deletions) {
                for (var ancestor : use) {
                    if (ancestor.id().equals(deletion.statement().id())) insideDeleted = true;
                }
            }
            for (var ancestor : use) {
                if (rewrittenCalls.contains(ancestor.id().value())) insideDeleted = true;
            }
            if (insideDeleted) continue;
            var objectBind = ToolModule.resolve(roots, use, objectName);
            if (objectBind.optIsNone()) {
                return Result.err("the object " + objectName.constKeyToCanonical()
                        + " is not in scope at the interface type use at expression "
                        + useExpr.id().value());
            }
            var replacement = new SourceExpr(
                    useExpr.id(),
                    new SourceExpr.Field(
                            ToolModule.fresh(
                                    new SourceExpr.ScopeUse(ToolModule.freshStr(((ConstKey.Str) objectName).value()))),
                            ToolModule.freshStr(ToolIntroduceInterface.KEY_TYPE)));
            edits.add(new ToolEdit(
                    location.spec(), Opt.some(useExpr.id().value()), "", ToolModule.copy(replacement, true)));
            replaced++;
        }
        var all = new TList<Deletion>();
        all.addAll(deletions);
        all.addAll(implStatements);
        all.sort((a, b) -> {
            var byContainer = Long.compare(
                    b.container().expr().optUnwrapOr(-1L), a.container().expr().optUnwrapOr(-1L));
            if (byContainer != 0) return byContainer;
            return Integer.compare(b.container().index(), a.container().index());
        });
        for (var deletion : all) {
            edits.add(deletion.container().splice(location.spec(), 1, new JsonValueArray(new TList<>())));
        }
        var report = new TOrderedMap<String, JsonValue>();
        report.put("interface", new JsonValueString(((ConstKey.Str) ifaceName).value()));
        report.put("object", new JsonValueString(((ConstKey.Str) objectName).value()));
        report.put("uses", new JsonValueNumberInt(replaced));
        report.put("uncovered", new JsonValueArray(uncovered));
        return Result.ok(new ToolResult(edits, new JsonValueObject(report)));
    }
}
