package compilerxyz.main.langhelp.tools;

import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.TraceEntry;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.gen.codec.SourceExprCodec;
import compilerxyz.main.gen.codec.SourceModuleCodec;
import compilerxyz.main.langhelp.CacheView;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.main.safejson.JsonValueArray;
import compilerxyz.main.safejson.JsonValueBoolean;
import compilerxyz.main.safejson.JsonValueNull;
import compilerxyz.main.safejson.JsonValueNumber;
import compilerxyz.main.safejson.JsonValueNumberInt;
import compilerxyz.main.safejson.JsonValueObject;
import compilerxyz.main.safejson.JsonValueString;
import compilerxyz.main.syntax.ExprId;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceLiteral;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.UnaryOperator;

public final class ToolModule {
    private ToolModule() {}

    public static final long FRESH_ID = -1;
    public static final String ROOT_EXPRS_PATH = ".v1";
    public static final String SEQ_EXPRS_PATH = ".variant.seq";

    public static Result<TList<SourceExpr>, String> roots(CacheView cache, SourceSpecAbsolute spec) {
        return switch (cache.cacheViewSourceText(spec)) {
            case Result.Err<String, String> text ->
                Result.err("cannot read " + spec.sourceSpecAbsoluteSpecKey() + ": " + text.error());
            case Result.Ok<String, String> text -> {
                try {
                    yield Result.ok(
                            switch (SourceModuleCodec.deserialize(text.value())) {
                                case SourceModule.V1 module -> module.exprs();
                            });
                } catch (IOException e) {
                    yield Result.err(spec.sourceSpecAbsoluteSpecKey() + " is not a module: " + e.getMessage());
                }
            }
        };
    }

    public static Result<TList<String>, String> context(TList<SourceExpr> roots, long id) {
        var path = pathTo(roots, id);
        if (path.isEmpty()) return Result.err("the module has no expression with id " + id);
        var lines = new TList<String>();
        for (int level = 0; level < path.size(); level++) {
            var expr = path.get(level);
            var next = level + 1 < path.size() ? Opt.some(path.get(level + 1)) : Opt.<SourceExpr>none();
            var line = "#" + expr.id().value() + " "
                    + switch (expr.variant()) {
                        case SourceExpr.AnnotationAttached variant -> KEY_ANNOTATION_ATTACHED;
                        case SourceExpr.AnnotationStandalone variant -> KEY_ANNOTATION_STANDALONE;
                        case SourceExpr.As variant -> "as";
                        case SourceExpr.Bind variant ->
                            "bind"
                                    + literalKey(variant.name())
                                            .optMap(k -> " " + k.constKeyToCanonical())
                                            .optUnwrapOr("");
                        case SourceExpr.Call variant -> "call";
                        case SourceExpr.Field variant ->
                            "field"
                                    + literalKey(variant.key())
                                            .optMap(k -> " " + k.constKeyToCanonical())
                                            .optUnwrapOr("");
                        case SourceExpr.Foreach variant -> "foreach";
                        case SourceExpr.Graft variant -> "graft";
                        case SourceExpr.If variant -> "if";
                        case SourceExpr.Import variant -> "import";
                        case SourceExpr.ImportOverride variant -> "import_override";
                        case SourceExpr.RegisterMetadataSupplementer variant -> "register_metadata_supplementer";
                        case SourceExpr.Labeled variant -> "labeled " + variant.label();
                        case SourceExpr.Loop variant -> "loop";
                        case SourceExpr.Literal variant ->
                            "literal "
                                    + literalKey(expr)
                                            .optMap(ConstKey::constKeyToCanonical)
                                            .optUnwrapOr("");
                        case SourceExpr.Lower variant -> "lower";
                        case SourceExpr.Match variant -> "match";
                        case SourceExpr.OperatorBinary variant -> "operator_binary";
                        case SourceExpr.OperatorUnary variant -> "operator_unary";
                        case SourceExpr.Pipe variant -> "pipe";
                        case SourceExpr.Record variant ->
                            "record"
                                    + next.optMap(child -> {
                                                for (var entry : variant.entries()) {
                                                    if (entry.value().id().value()
                                                            == child.id().value()) {
                                                        return literalKey(entry.key())
                                                                .optMap(k -> " " + k.constKeyToCanonical())
                                                                .optUnwrapOr("");
                                                    }
                                                }
                                                return "";
                                            })
                                            .optUnwrapOr("");
                        case SourceExpr.Return variant -> "return";
                        case SourceExpr.ScopeUse variant ->
                            "scope_use"
                                    + literalKey(variant.key())
                                            .optMap(k -> " " + k.constKeyToCanonical())
                                            .optUnwrapOr("");
                        case SourceExpr.Seq variant -> "seq";
                        case SourceExpr.Set variant -> "set";
                        case SourceExpr.Stage variant -> "stage";
                        case SourceExpr.Try variant -> "try";
                        case SourceExpr.Tuple variant -> "tuple";
                    };
            lines.add(line);
        }
        return Result.ok(lines);
    }

    public static TList<SourceExpr> pathTo(TList<SourceExpr> roots, long id) {
        var path = new TList<SourceExpr>();
        for (var root : roots) {
            if (pathTo(root, id, path)) break;
        }
        return path;
    }

    private static boolean pathTo(SourceExpr expr, long id, TList<SourceExpr> path) {
        path.add(expr);
        if (expr.id().value() == id) return true;
        for (var child : children(expr)) {
            if (pathTo(child, id, path)) return true;
        }
        path.removeLast();
        return false;
    }

    public static SourceExpr unannotated(SourceExpr expr) {
        return switch (expr.variant()) {
            case SourceExpr.AnnotationAttached variant -> variant.child();
            default -> expr;
        };
    }

    public static SourceExpr annotatedMap(SourceExpr expr, Function<SourceExpr, SourceExpr> map) {
        return switch (expr.variant()) {
            case SourceExpr.AnnotationAttached variant ->
                new SourceExpr(
                        expr.id(),
                        new SourceExpr.AnnotationAttached(variant.annotations(), map.apply(variant.child())));
            default -> map.apply(expr);
        };
    }

    public static SourceExpr annotationsAttach(SourceExpr from, SourceExpr to) {
        return switch (from.variant()) {
            case SourceExpr.AnnotationAttached fromVariant ->
                switch (to.variant()) {
                    case SourceExpr.AnnotationAttached toVariant -> {
                        var annotations = new TList<JsonValue>();
                        annotations.addAll(fromVariant.annotations());
                        annotations.addAll(toVariant.annotations());
                        yield new SourceExpr(
                                to.id(), new SourceExpr.AnnotationAttached(annotations, toVariant.child()));
                    }
                    default -> fresh(new SourceExpr.AnnotationAttached(fromVariant.annotations(), to));
                };
            default -> to;
        };
    }

    public static TList<SourceExpr> children(SourceExpr expr) {
        var children = new TList<SourceExpr>();
        switch (expr.variant()) {
            case SourceExpr.AnnotationAttached variant -> children.add(variant.child());
            case SourceExpr.AnnotationStandalone variant -> {}
            case SourceExpr.As variant -> {
                children.add(variant.base());
                children.add(variant.target());
            }
            case SourceExpr.Bind variant -> {
                children.add(variant.name());
                children.add(variant.value());
            }
            case SourceExpr.Call variant -> {
                children.add(variant.func());
                children.add(variant.arg());
            }
            case SourceExpr.Field variant -> {
                children.add(variant.base());
                children.add(variant.key());
            }
            case SourceExpr.Foreach variant -> {
                children.add(variant.base());
                children.add(variant.elementKey());
                children.add(variant.body());
            }
            case SourceExpr.Graft variant -> children.add(variant.expr());
            case SourceExpr.If variant -> {
                for (var branch : variant.conditions()) {
                    children.add(branch.condition());
                    children.add(branch.body());
                }
                if (variant.fallback().optIsSome())
                    children.add(variant.fallback().optUnwrap());
            }
            case SourceExpr.Import variant -> children.add(variant.arg());
            case SourceExpr.ImportOverride variant -> children.add(variant.body());
            case SourceExpr.RegisterMetadataSupplementer variant -> {
                children.add(variant.key());
                children.add(variant.body());
            }
            case SourceExpr.Labeled variant -> children.add(variant.inner());
            case SourceExpr.Loop variant -> children.add(variant.body());
            case SourceExpr.Literal variant -> {}
            case SourceExpr.Lower variant -> children.add(variant.expr());
            case SourceExpr.Match variant -> {
                children.add(variant.base());
                children.add(variant.elementKey());
                for (var branch : variant.cases()) {
                    children.add(branch.condition());
                    children.add(branch.body());
                }
                if (variant.fallback().optIsSome())
                    children.add(variant.fallback().optUnwrap());
            }
            case SourceExpr.OperatorBinary variant -> {
                children.add(variant.base());
                children.add(variant.reference());
            }
            case SourceExpr.OperatorUnary variant -> children.add(variant.base());
            case SourceExpr.Pipe variant -> {
                children.add(variant.self());
                children.add(variant.func());
                children.add(variant.arg());
            }
            case SourceExpr.Record variant -> {
                for (var entry : variant.entries()) {
                    children.add(entry.key());
                    children.add(entry.value());
                }
            }
            case SourceExpr.Return variant -> {
                if (variant.value().optIsSome()) children.add(variant.value().optUnwrap());
            }
            case SourceExpr.ScopeUse variant -> children.add(variant.key());
            case SourceExpr.Seq variant -> children.addAll(variant.exprs());
            case SourceExpr.Set variant -> {
                children.add(variant.base());
                children.add(variant.value());
            }
            case SourceExpr.Stage variant -> children.add(variant.expr());
            case SourceExpr.Try variant -> {
                children.add(variant.body());
                if (variant.catchClause().optIsSome()) {
                    children.add(variant.catchClause().optUnwrap().bindingName());
                    children.add(variant.catchClause().optUnwrap().exceptionType());
                    children.add(variant.catchClause().optUnwrap().body());
                }
                if (variant.finallyBlock().optIsSome())
                    children.add(variant.finallyBlock().optUnwrap());
            }
            case SourceExpr.Tuple variant -> children.addAll(variant.exprs());
        }
        return children;
    }

    public static Opt<ConstKey> literalKey(SourceExpr expr) {
        return switch (unannotated(expr).variant()) {
            case SourceExpr.Literal variant ->
                switch (variant.value()) {
                    case SourceLiteral.Str literal -> Opt.some(new ConstKey.Str(literal.value()));
                    case SourceLiteral.Bool literal -> Opt.some(new ConstKey.Bool(literal.value()));
                    case SourceLiteral.Number literal -> {
                        var decimal = BigDecimal.valueOf(literal.value());
                        if (decimal.stripTrailingZeros().scale() > 0) yield Opt.none();
                        yield Opt.some(new ConstKey.Int(decimal.toBigIntegerExact()));
                    }
                };
            default -> Opt.none();
        };
    }

    public static void scopeUses(SourceExpr expr, TList<SourceExpr> out) {
        switch (expr.variant()) {
            case SourceExpr.ScopeUse variant -> out.add(expr);
            default -> {}
        }
        for (var child : children(expr)) scopeUses(child, out);
    }

    public static Opt<Long> resolve(TList<SourceExpr> roots, TList<SourceExpr> path, ConstKey name) {
        var lowered = 0;
        for (int level = path.size() - 1; level >= 0; level--) {
            var expr = path.get(level);
            var child = level + 1 < path.size() ? Opt.some(path.get(level + 1)) : Opt.<SourceExpr>none();
            switch (expr.variant()) {
                case SourceExpr.Lower variant -> lowered++;
                case SourceExpr.Stage variant -> {
                    if (lowered == 0) return Opt.none();
                    lowered--;
                }
                case SourceExpr.Seq variant -> {
                    if (lowered > 0 || child.optIsNone()) break;
                    var found = bindBefore(variant.exprs(), child.optUnwrap(), name);
                    if (found.optIsSome()) return found;
                }
                case SourceExpr.Foreach variant -> {
                    if (lowered > 0 || child.optIsNone()) break;
                    if (child.optUnwrap().id().equals(variant.body().id())
                            && literalKey(variant.elementKey()).equals(Opt.some(name))) {
                        return Opt.some(expr.id().value());
                    }
                }
                case SourceExpr.Match variant -> {
                    if (lowered > 0 || child.optIsNone()) break;
                    for (var branch : variant.cases()) {
                        if (child.optUnwrap().id().equals(branch.body().id())
                                && literalKey(variant.elementKey()).equals(Opt.some(name))) {
                            return Opt.some(expr.id().value());
                        }
                    }
                }
                case SourceExpr.Try variant -> {
                    if (lowered > 0
                            || child.optIsNone()
                            || variant.catchClause().optIsNone()) break;
                    var catchClause = variant.catchClause().optUnwrap();
                    if (child.optUnwrap().id().equals(catchClause.body().id())
                            && literalKey(catchClause.bindingName()).equals(Opt.some(name))) {
                        return Opt.some(expr.id().value());
                    }
                }
                default -> {}
            }
        }
        if (lowered > 0 || path.isEmpty()) return Opt.none();
        return bindBefore(roots, path.get(0), name);
    }

    private static Opt<Long> bindBefore(TList<SourceExpr> siblings, SourceExpr before, ConstKey name) {
        Opt<Long> found = Opt.none();
        for (var sibling : siblings) {
            if (sibling.id().equals(before.id())) break;
            switch (unannotated(sibling).variant()) {
                case SourceExpr.Bind variant -> {
                    if (literalKey(variant.name()).equals(Opt.some(name)))
                        found = Opt.some(unannotated(sibling).id().value());
                }
                default -> {}
            }
        }
        return found;
    }

    public static Opt<Unique> fieldUseIdentity(TList<TraceEntry> trace, long source, long expr) {
        for (var entry : trace) {
            if (entry.loc().source() != source || !entry.loc().expr().equals(Opt.some(expr))) continue;
            switch (entry.variant()) {
                case TraceEntry.Variant.FieldUse variant -> {
                    return variant.identity();
                }
                default -> {}
            }
        }
        return Opt.none();
    }

    public static Opt<ConstKey> builderName(TList<TraceEntry> trace, long source, SourceExpr expr, Unique builder) {
        var bare = unannotated(expr);
        return switch (bare.variant()) {
            case SourceExpr.Call variant -> builderName(trace, source, variant.func(), builder);
            case SourceExpr.Field variant -> {
                var identity = fieldUseIdentity(trace, source, bare.id().value());
                if (identity.optIsSome() && ToolTarget.sameDefinition(identity.optUnwrap(), builder)) {
                    switch (unannotated(variant.base()).variant()) {
                        case SourceExpr.ScopeUse base -> {
                            yield literalKey(base.key());
                        }
                        default -> {}
                    }
                }
                yield builderName(trace, source, variant.base(), builder);
            }
            default -> Opt.none();
        };
    }

    public static void walk(TList<SourceExpr> path, SourceExpr expr, Consumer<TList<SourceExpr>> visit) {
        path.add(expr);
        visit.accept(path);
        for (var child : children(expr)) walk(path, child, visit);
        path.removeLast();
    }

    public static SourceExpr builtinPath(String path) {
        SourceExpr expr = fresh(new SourceExpr.ScopeUse(freshStr(Eval.KEY_BUILTINS)));
        for (var segment : path.split("\\.")) expr = fresh(new SourceExpr.Field(expr, freshStr(segment)));
        return expr;
    }

    public static SourceExpr rewrite(SourceExpr expr, Function<SourceExpr, Opt<SourceExpr>> replacement) {
        var replaced = replacement.apply(expr);
        if (replaced.optIsSome()) return replaced.optUnwrap();
        Function<SourceExpr, SourceExpr> sub = child -> rewrite(child, replacement);
        Function<Opt<SourceExpr>, Opt<SourceExpr>> subOpt = child -> child.optMap(sub);
        SourceExpr.Variant variant = switch (expr.variant()) {
            case SourceExpr.AnnotationAttached v ->
                new SourceExpr.AnnotationAttached(v.annotations(), sub.apply(v.child()));
            case SourceExpr.AnnotationStandalone v -> v;
            case SourceExpr.As v -> new SourceExpr.As(sub.apply(v.base()), sub.apply(v.target()));
            case SourceExpr.Bind v -> new SourceExpr.Bind(sub.apply(v.name()), sub.apply(v.value()));
            case SourceExpr.Call v -> new SourceExpr.Call(sub.apply(v.func()), sub.apply(v.arg()));
            case SourceExpr.Field v -> new SourceExpr.Field(sub.apply(v.base()), sub.apply(v.key()));
            case SourceExpr.Foreach v ->
                new SourceExpr.Foreach(sub.apply(v.base()), sub.apply(v.elementKey()), sub.apply(v.body()));
            case SourceExpr.Graft v -> new SourceExpr.Graft(sub.apply(v.expr()));
            case SourceExpr.If v -> {
                var branches = new TList<SourceExpr.IfBranch>();
                for (var branch : v.conditions()) {
                    branches.add(new SourceExpr.IfBranch(sub.apply(branch.condition()), sub.apply(branch.body())));
                }
                yield new SourceExpr.If(branches, subOpt.apply(v.fallback()));
            }
            case SourceExpr.Import v -> new SourceExpr.Import(sub.apply(v.arg()));
            case SourceExpr.ImportOverride v -> new SourceExpr.ImportOverride(sub.apply(v.body()));
            case SourceExpr.RegisterMetadataSupplementer v ->
                new SourceExpr.RegisterMetadataSupplementer(sub.apply(v.key()), sub.apply(v.body()));
            case SourceExpr.Labeled v -> new SourceExpr.Labeled(v.label(), sub.apply(v.inner()));
            case SourceExpr.Loop v -> new SourceExpr.Loop(sub.apply(v.body()));
            case SourceExpr.Literal v -> v;
            case SourceExpr.Lower v -> new SourceExpr.Lower(sub.apply(v.expr()));
            case SourceExpr.Match v -> {
                var cases = new TList<SourceExpr.MatchBranch>();
                for (var branch : v.cases()) {
                    cases.add(new SourceExpr.MatchBranch(sub.apply(branch.condition()), sub.apply(branch.body())));
                }
                yield new SourceExpr.Match(
                        sub.apply(v.base()), sub.apply(v.elementKey()), cases, subOpt.apply(v.fallback()));
            }
            case SourceExpr.OperatorBinary v ->
                new SourceExpr.OperatorBinary(v.op(), sub.apply(v.base()), sub.apply(v.reference()));
            case SourceExpr.OperatorUnary v -> new SourceExpr.OperatorUnary(v.op(), sub.apply(v.base()));
            case SourceExpr.Pipe v -> new SourceExpr.Pipe(sub.apply(v.self()), sub.apply(v.func()), sub.apply(v.arg()));
            case SourceExpr.Record v -> {
                var entries = new TList<SourceExpr.RecordEntry>();
                for (var entry : v.entries()) {
                    entries.add(new SourceExpr.RecordEntry(sub.apply(entry.key()), sub.apply(entry.value())));
                }
                yield new SourceExpr.Record(entries);
            }
            case SourceExpr.Return v -> new SourceExpr.Return(v.label(), subOpt.apply(v.value()));
            case SourceExpr.ScopeUse v -> new SourceExpr.ScopeUse(sub.apply(v.key()));
            case SourceExpr.Seq v -> {
                var exprs = new TList<SourceExpr>();
                for (var inner : v.exprs()) exprs.add(sub.apply(inner));
                yield new SourceExpr.Seq(exprs);
            }
            case SourceExpr.Set v -> new SourceExpr.Set(sub.apply(v.base()), sub.apply(v.value()));
            case SourceExpr.Stage v -> new SourceExpr.Stage(sub.apply(v.expr()));
            case SourceExpr.Try v ->
                new SourceExpr.Try(
                        sub.apply(v.body()),
                        v.catchClause()
                                .optMap(clause -> new SourceExpr.TryCatch(
                                        sub.apply(clause.bindingName()),
                                        sub.apply(clause.exceptionType()),
                                        sub.apply(clause.body()))),
                        subOpt.apply(v.finallyBlock()));
            case SourceExpr.Tuple v -> {
                var exprs = new TList<SourceExpr>();
                for (var inner : v.exprs()) exprs.add(sub.apply(inner));
                yield new SourceExpr.Tuple(exprs);
            }
        };
        return new SourceExpr(expr.id(), variant);
    }

    public static void ids(SourceExpr expr, TList<Long> out) {
        out.add(expr.id().value());
        for (var child : children(expr)) ids(child, out);
    }

    public static SourceExpr freshStr(String value) {
        return new SourceExpr(new ExprId(FRESH_ID), new SourceExpr.Literal(new SourceLiteral.Str(value)));
    }

    public static SourceExpr fresh(SourceExpr.Variant variant) {
        return new SourceExpr(new ExprId(FRESH_ID), variant);
    }

    public static SourceExpr freshCopy(SourceExpr expr) {
        return SourceExprCodec.fromValue(freshIds(SourceExprCodec.toValue(expr)));
    }

    public static JsonValue copy(SourceExpr expr, boolean keepIds) {
        var json = SourceExprCodec.toValue(expr);
        return keepIds ? json : freshIds(json);
    }

    public static final String KEY_ANNOTATION_ATTACHED = "annotation_attached";
    public static final String KEY_ANNOTATION_STANDALONE = "annotation_standalone";
    public static final String KEY_ANNOTATION_CHILD = "child";

    public static JsonValue jsonExprField(String key, JsonValue inner, UnaryOperator<JsonValue> walk) {
        if (key.equals(KEY_ANNOTATION_STANDALONE)) return inner;
        if (!key.equals(KEY_ANNOTATION_ATTACHED)) return walk.apply(inner);
        return switch (inner) {
            case JsonValueObject json -> {
                var out = new TOrderedMap<String, JsonValue>();
                for (var field : json.keys()) {
                    var value = json.get(field).optUnwrap();
                    out.put(field, field.equals(KEY_ANNOTATION_CHILD) ? walk.apply(value) : value);
                }
                yield new JsonValueObject(out);
            }
            default -> throw new IllegalStateException("an attached annotation is an object");
        };
    }

    public static TList<JsonValue> jsonExprFieldExprs(String key, JsonValue inner) {
        if (key.equals(KEY_ANNOTATION_STANDALONE)) return new TList<>();
        if (!key.equals(KEY_ANNOTATION_ATTACHED)) return TList.of(inner);
        return switch (inner) {
            case JsonValueObject json -> TList.of(json.get(KEY_ANNOTATION_CHILD).optUnwrap());
            default -> throw new IllegalStateException("an attached annotation is an object");
        };
    }

    private static JsonValue freshIds(JsonValue value) {
        return switch (value) {
            case JsonValueObject json -> {
                var out = new TOrderedMap<String, JsonValue>();
                for (var key : json.keys()) {
                    var inner = json.get(key).optUnwrap();
                    out.put(
                            key,
                            key.equals("id")
                                    ? switch (inner) {
                                        case JsonValueNumberInt number -> new JsonValueNumberInt(FRESH_ID);
                                        default -> freshIds(inner);
                                    }
                                    : jsonExprField(key, inner, ToolModule::freshIds));
                }
                yield new JsonValueObject(out);
            }
            case JsonValueArray json -> {
                var out = new TList<JsonValue>(json.len());
                for (var element : json.elements()) out.add(freshIds(element));
                yield new JsonValueArray(out);
            }
            case JsonValueString json -> value;
            case JsonValueNumber json -> value;
            case JsonValueBoolean json -> value;
            case JsonValueNull json -> value;
        };
    }

    public static TList<SourceExpr> pathUnannotated(TList<SourceExpr> path) {
        var out = new TList<SourceExpr>(path.size());
        for (var element : path) {
            switch (element.variant()) {
                case SourceExpr.AnnotationAttached variant -> {}
                default -> out.add(element);
            }
        }
        return out;
    }

    public static TList<SourceExpr> pathThrough(TList<SourceExpr> path, SourceExpr element) {
        var out = new TList<SourceExpr>();
        for (var at : path) {
            out.add(at);
            if (at.id().equals(element.id())) return out;
        }
        throw new IllegalStateException("the element is not on the path");
    }

    public static int pathAnnotatedIndex(TList<SourceExpr> path) {
        var last = path.size() - 1;
        if (last == 0) return last;
        return switch (path.get(last - 1).variant()) {
            case SourceExpr.AnnotationAttached variant -> last - 1;
            default -> last;
        };
    }

    public static SourceExpr pathAnnotated(TList<SourceExpr> path) {
        return path.get(pathAnnotatedIndex(path));
    }

    public static Opt<SourceExpr> pathParent(TList<SourceExpr> path) {
        var index = pathAnnotatedIndex(path);
        return index == 0 ? Opt.none() : Opt.some(path.get(index - 1));
    }

    public static Opt<ToolEdit.Container> containerOf(TList<SourceExpr> roots, TList<SourceExpr> path) {
        var statement = pathAnnotated(path);
        var parent = pathParent(path);
        if (parent.optIsNone()) {
            return Opt.some(new ToolEdit.Container(Opt.none(), ROOT_EXPRS_PATH, roots.indexOf(statement)));
        }
        return switch (parent.optUnwrap().variant()) {
            case SourceExpr.Seq variant ->
                Opt.some(new ToolEdit.Container(
                        Opt.some(parent.optUnwrap().id().value()),
                        SEQ_EXPRS_PATH,
                        variant.exprs().indexOf(statement)));
            default -> Opt.none();
        };
    }
}
