package compilerxyz.main.langhelp.tools;

import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.TraceEntry;
import compilerxyz.main.gen.GenDefinitionSetBuilder;
import compilerxyz.main.gen.GenSourceObjectBuilder;
import compilerxyz.main.langhelp.CacheView;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.main.safejson.JsonValueArray;
import compilerxyz.main.safejson.JsonValueObject;
import compilerxyz.main.safejson.JsonValueString;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceLiteral;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;

public final class ToolIntroduceInterface implements Tool {
    public static final String KEY_INTERFACE = "interface";
    public static final String KEY_OBJECT = "object";
    public static final String KEY_TYPE = "type";
    public static final String KEY_IMPL_INTERFACE = "impl_interface";
    public static final String KEY_IFACE_REF = "iface_ref";
    public static final String KEY_RECORD = "record";
    public static final String KEY_NAME = "name";
    public static final String KEY_IS_ASPECT = "is_aspect";

    @Override
    public String toolName() {
        return "introduce_interface";
    }

    @Override
    public String toolDescription() {
        return "Declare an interface in the same definition set with the signatures of every method of the object"
                + " defined or used at the expression, and implement it on the object. An impl_interface body sees"
                + " the object's inner value and the argument, not the object, so the implementations are copies"
                + " of the method bodies.";
    }

    @Override
    public String toolArgsSchemaJson() {
        return "{\"type\": \"object\", \"properties\": {" + ToolArgs.LOCATION_PROPERTIES
                + ", \"name\": {\"type\": \"string\", \"description\": \"the interface's name\"}},"
                + " \"required\": [\"source\", \"import_state\", \"expr\", \"name\"]}";
    }

    record Method(ConstKey key, SourceExpr record, SourceExpr statement) {}

    static Opt<ConstKey> creationOf(TList<TraceEntry> trace, long source, SourceExpr bind, String key) {
        return switch (ToolModule.unannotated(bind).variant()) {
            case SourceExpr.Bind variant ->
                switch (ToolModule.unannotated(variant.value()).variant()) {
                    case SourceExpr.Call call ->
                        switch (ToolModule.unannotated(call.func()).variant()) {
                            case SourceExpr.Field field -> {
                                var identity = ToolModule.fieldUseIdentity(
                                        trace,
                                        source,
                                        ToolModule.unannotated(call.func()).id().value());
                                if (!ToolModule.literalKey(field.key()).equals(Opt.some(new ConstKey.Str(key)))
                                        || identity.optIsNone()
                                        || !ToolTarget.sameDefinition(
                                                identity.optUnwrap(),
                                                GenDefinitionSetBuilder.dynamicType()
                                                        .identity())) {
                                    yield Opt.none();
                                }
                                yield switch (ToolModule.unannotated(field.base())
                                        .variant()) {
                                    case SourceExpr.ScopeUse base -> ToolModule.literalKey(base.key());
                                    default -> Opt.<ConstKey>none();
                                };
                            }
                            default -> Opt.none();
                        };
                    default -> Opt.none();
                };
            default -> Opt.none();
        };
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
        Opt<Long> objectBind = Opt.none();
        for (int i = path.size() - 1; i >= 0 && objectBind.optIsNone(); i--) {
            var ancestor = path.get(i);
            if (creationOf(trace, source, ancestor, KEY_OBJECT).optIsSome()) {
                objectBind = Opt.some(ToolModule.unannotated(ancestor).id().value());
                break;
            }
            var named = ToolModule.builderName(
                    trace,
                    source,
                    ancestor,
                    GenSourceObjectBuilder.dynamicType().identity());
            if (named.optIsNone()) continue;
            var ancestorPath = new TList<SourceExpr>();
            for (int j = 0; j <= i; j++) ancestorPath.add(path.get(j));
            objectBind = ToolModule.resolve(roots, ancestorPath, named.optUnwrap());
        }
        if (objectBind.optIsNone()) return Result.err("the expression is not an object's declaration or member");
        var objectPath = ToolModule.pathTo(roots, objectBind.optUnwrap());
        var object = objectPath.get(objectPath.size() - 1);
        var setName = creationOf(trace, source, object, KEY_OBJECT);
        if (setName.optIsNone()) return Result.err("the object builder is not bound to a definition set's object");
        var objectName = switch (object.variant()) {
            case SourceExpr.Bind variant ->
                ToolModule.literalKey(variant.name()).optUnwrap();
            default -> throw new IllegalStateException("creationOf accepted a non-bind");
        };
        var container = ToolModule.containerOf(roots, objectPath);
        if (container.optIsNone()) return Result.err("the object declaration is not a statement");
        var objectParent = ToolModule.pathParent(objectPath);
        var siblings = objectParent.optIsNone()
                ? roots
                : switch (objectParent.optUnwrap().variant()) {
                    case SourceExpr.Seq variant -> variant.exprs();
                    default -> throw new IllegalStateException("containerOf yielded a non-sequence");
                };
        var methods = new TList<Method>();
        var builder = GenSourceObjectBuilder.dynamicType().identity();
        for (int i = container.optUnwrap().index() + 1; i < siblings.size(); i++) {
            var statement = siblings.get(i);
            switch (ToolModule.unannotated(statement).variant()) {
                case SourceExpr.Call implCall -> {
                    switch (ToolModule.unannotated(implCall.func()).variant()) {
                        case SourceExpr.Field implField -> {
                            if (!ToolModule.literalKey(implField.key())
                                    .equals(Opt.some(new ConstKey.Str(ToolExtractFunction.KEY_IMPL)))) continue;
                            switch (ToolModule.unannotated(implField.base()).variant()) {
                                case SourceExpr.Call funcCall -> {
                                    var methodName = ToolModule.literalKey(funcCall.arg());
                                    var isFunc = switch (ToolModule.unannotated(funcCall.func())
                                            .variant()) {
                                        case SourceExpr.Field funcField ->
                                            ToolModule.literalKey(funcField.key())
                                                            .equals(Opt.some(
                                                                    new ConstKey.Str(ToolExtractFunction.KEY_FUNC)))
                                                    && switch (ToolModule.unannotated(funcField.base())
                                                            .variant()) {
                                                        case SourceExpr.ScopeUse base ->
                                                            ToolModule.literalKey(base.key())
                                                                    .equals(Opt.some(objectName));
                                                        default -> false;
                                                    };
                                        default -> false;
                                    };
                                    if (!isFunc || methodName.optIsNone()) continue;
                                    var identity = ToolModule.fieldUseIdentity(
                                            trace,
                                            source,
                                            ToolModule.unannotated(funcCall.func())
                                                    .id()
                                                    .value());
                                    if (identity.optIsNone()
                                            || !ToolTarget.sameDefinition(identity.optUnwrap(), builder)) continue;
                                    methods.add(new Method(methodName.optUnwrap(), implCall.arg(), statement));
                                }
                                default -> {}
                            }
                        }
                        default -> {}
                    }
                }
                default -> {}
            }
        }
        if (methods.isEmpty()) return Result.err("the object has no methods declared after it in its sequence");
        if (ToolModule.resolve(roots, objectPath, new ConstKey.Str(name)).optIsSome()) {
            return Result.err("the name " + name + " is already bound at the object's declaration");
        }
        var declarations = new TList<JsonValue>();
        var declare = ToolModule.fresh(new SourceExpr.Bind(
                ToolModule.freshStr(name),
                ToolModule.fresh(new SourceExpr.Call(
                        ToolModule.fresh(new SourceExpr.Field(
                                ToolModule.fresh(new SourceExpr.ScopeUse(
                                        ToolModule.freshStr(((ConstKey.Str) setName.optUnwrap()).value()))),
                                ToolModule.freshStr(KEY_INTERFACE))),
                        ToolModule.fresh(new SourceExpr.Tuple(new TList<>()))))));
        declarations.add(ToolModule.copy(declare, true));
        var implEntries = new TList<SourceExpr.RecordEntry>();
        implEntries.add(new SourceExpr.RecordEntry(
                ToolModule.freshStr(KEY_IS_ASPECT),
                ToolModule.fresh(new SourceExpr.Literal(new SourceLiteral.Bool(false)))));
        implEntries.add(new SourceExpr.RecordEntry(
                ToolModule.freshStr(ToolExtractFunction.KEY_DESCRIPTION),
                ToolModule.fresh(new SourceExpr.Call(
                        ToolModule.fresh(new SourceExpr.Field(
                                ToolModule.fresh(new SourceExpr.Call(
                                        ToolModule.builtinPath("types.option"),
                                        ToolModule.builtinPath("types.string"))),
                                ToolModule.freshStr("none"))),
                        ToolModule.fresh(new SourceExpr.Tuple(new TList<>()))))));
        declarations.add(ToolModule.copy(
                ToolModule.fresh(new SourceExpr.Call(
                        ToolModule.fresh(new SourceExpr.Field(
                                ToolModule.fresh(new SourceExpr.ScopeUse(ToolModule.freshStr(name))),
                                ToolModule.freshStr(ToolExtractFunction.KEY_IMPL))),
                        ToolModule.fresh(new SourceExpr.Record(implEntries)))),
                true));
        var bodies = new TList<SourceExpr.RecordEntry>();
        var methodNames = new TList<JsonValue>();
        for (var method : methods) {
            var arg = ToolExtractFunction.entryValue(method.record(), ToolExtractFunction.KEY_ARG);
            var ret = ToolExtractFunction.entryValue(method.record(), ToolExtractFunction.KEY_RET);
            var exception = ToolExtractFunction.entryValue(method.record(), ToolExtractFunction.KEY_EXCEPTION_TYPE);
            var body = ToolExtractFunction.entryValue(method.record(), ToolExtractFunction.KEY_IMPL_BODY);
            if (arg.optIsNone() || ret.optIsNone() || exception.optIsNone() || body.optIsNone()) {
                return Result.err("the method " + method.key().constKeyToCanonical()
                        + " does not declare arg, ret, impl_body and exception_type as record entries");
            }
            var key = switch (method.key()) {
                case ConstKey.Str str -> str.value();
                default -> {
                    yield "";
                }
            };
            if (key.isEmpty()) {
                return Result.err("the method key " + method.key().constKeyToCanonical() + " is not a string");
            }
            var signature = new TList<SourceExpr.RecordEntry>();
            signature.add(new SourceExpr.RecordEntry(ToolModule.freshStr(KEY_NAME), ToolModule.freshStr(key)));
            signature.add(new SourceExpr.RecordEntry(
                    ToolModule.freshStr(ToolExtractFunction.KEY_ARG), ToolModule.freshCopy(arg.optUnwrap())));
            signature.add(new SourceExpr.RecordEntry(
                    ToolModule.freshStr(ToolExtractFunction.KEY_RET), ToolModule.freshCopy(ret.optUnwrap())));
            signature.add(new SourceExpr.RecordEntry(
                    ToolModule.freshStr(ToolExtractFunction.KEY_EXCEPTION_TYPE),
                    ToolModule.freshCopy(exception.optUnwrap())));
            declarations.add(ToolModule.copy(
                    ToolModule.fresh(new SourceExpr.Call(
                            ToolModule.fresh(new SourceExpr.Field(
                                    ToolModule.fresh(new SourceExpr.ScopeUse(ToolModule.freshStr(name))),
                                    ToolModule.freshStr(ToolExtractFunction.KEY_FUNC))),
                            ToolModule.fresh(new SourceExpr.Record(signature)))),
                    true));
            bodies.add(new SourceExpr.RecordEntry(ToolModule.freshStr(key), ToolModule.freshCopy(body.optUnwrap())));
            methodNames.add(new JsonValueString(key));
        }
        var mapType = ToolModule.fresh(new SourceExpr.Call(
                ToolModule.builtinPath("types.map"),
                ToolModule.fresh(new SourceExpr.Tuple(
                        TList.of(ToolModule.builtinPath("types.constkey"), ToolModule.builtinPath("types.expr"))))));
        var record = ToolModule.fresh(new SourceExpr.Call(
                ToolModule.fresh(new SourceExpr.Field(mapType, ToolModule.freshStr("new"))),
                ToolModule.fresh(new SourceExpr.Record(bodies))));
        var implInterfaceEntries = new TList<SourceExpr.RecordEntry>();
        implInterfaceEntries.add(new SourceExpr.RecordEntry(
                ToolModule.freshStr(KEY_IFACE_REF),
                ToolModule.fresh(new SourceExpr.Field(
                        ToolModule.fresh(new SourceExpr.ScopeUse(ToolModule.freshStr(name))),
                        ToolModule.freshStr(KEY_TYPE)))));
        implInterfaceEntries.add(new SourceExpr.RecordEntry(ToolModule.freshStr(KEY_RECORD), record));
        var implInterface = ToolModule.fresh(new SourceExpr.Call(
                ToolModule.fresh(new SourceExpr.Field(
                        ToolModule.fresh(
                                new SourceExpr.ScopeUse(ToolModule.freshStr(((ConstKey.Str) objectName).value()))),
                        ToolModule.freshStr(KEY_IMPL_INTERFACE))),
                ToolModule.fresh(new SourceExpr.Record(implInterfaceEntries))));
        var lastMethod = methods.get(methods.size() - 1).statement();
        var afterMethods = new ToolEdit.Container(
                container.optUnwrap().expr(), container.optUnwrap().path(), siblings.indexOf(lastMethod) + 1);
        var edits = new TList<ToolEdit>();
        edits.add(afterMethods.splice(
                location.spec(), 0, new JsonValueArray(TList.of(ToolModule.copy(implInterface, true)))));
        edits.add(container.optUnwrap().splice(location.spec(), 0, new JsonValueArray(declarations)));
        var report = new TOrderedMap<String, JsonValue>();
        report.put("name", new JsonValueString(name));
        report.put("object", new JsonValueString(((ConstKey.Str) objectName).value()));
        report.put("methods", new JsonValueArray(methodNames));
        return Result.ok(new ToolResult(edits, new JsonValueObject(report)));
    }
}
