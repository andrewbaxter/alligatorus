package compilerxyz.main.langhelp.tools;

import compilerxyz.main.eval.ArtifactExpr;
import compilerxyz.main.eval.CompileId;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.SourceId;
import compilerxyz.main.eval.TraceEntry;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.langhelp.CacheView;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;

public sealed interface ToolTarget {
    record Site(long source, long expr) {
        public static Site of(ArtifactExpr.ArtifactQExprId loc) {
            return new Site(loc.source(), loc.expr().optUnwrap());
        }

        public static boolean at(Opt<ArtifactExpr.ArtifactQExprId> loc, Site site) {
            return loc.optIsSome()
                    && loc.optUnwrap().expr().optIsSome()
                    && of(loc.optUnwrap()).equals(site);
        }
    }

    record Field(Unique identity, ConstKey key) implements ToolTarget {}

    record Local(Site bind) implements ToolTarget {}

    record Use(ArtifactExpr.ArtifactQExprId loc, String kind, Opt<ArtifactExpr.ArtifactQExprId> literal) {}

    static Result<Site, String> siteAt(CacheView cache, CompileId unit, long expr) {
        TList<SourceExpr> roots;
        switch (ToolModule.roots(cache, specOf(cache, unit.source().value()))) {
            case Result.Err<TList<SourceExpr>, String> loaded -> {
                return Result.err(loaded.error());
            }
            case Result.Ok<TList<SourceExpr>, String> loaded -> roots = loaded.value();
        }
        var path = ToolModule.pathTo(roots, expr);
        if (path.isEmpty()) return Result.err("no expression " + expr + " in the module");
        return Result.ok(new Site(
                unit.source().value(),
                ToolModule.unannotated(path.get(path.size() - 1)).id().value()));
    }

    static Result<ToolTarget, String> at(CacheView cache, CompileId unit, long expr) {
        var traceOpt = cache.cacheViewTrace(unit);
        if (traceOpt.optIsNone()) return Result.err("the source has no trace under that compile config");
        Site site;
        switch (siteAt(cache, unit, expr)) {
            case Result.Err<Site, String> found -> {
                return Result.err(found.error());
            }
            case Result.Ok<Site, String> found -> site = found.value();
        }
        for (var entry : traceOpt.optUnwrap()) {
            Opt<ToolTarget> found = switch (entry.variant()) {
                case TraceEntry.Variant.FieldDef variant ->
                    Site.at(variant.keyLiteral(), site) || Site.at(Opt.some(entry.loc()), site)
                            ? Opt.<ToolTarget>some(new Field(variant.identity(), variant.key()))
                            : Opt.<ToolTarget>none();
                case TraceEntry.Variant.FieldUse variant ->
                    (Site.at(variant.keyLiteral(), site) || Site.at(Opt.some(entry.loc()), site))
                                    && variant.identity().optIsSome()
                                    && variant.definition().optIsSome()
                            ? Opt.<ToolTarget>some(new Field(variant.identity().optUnwrap(), variant.key()))
                            : Opt.<ToolTarget>none();
                case TraceEntry.Variant.Bind variant ->
                    Site.at(variant.keyLiteral(), site) || Site.at(Opt.some(entry.loc()), site)
                            ? Opt.<ToolTarget>some(new Local(Site.of(entry.loc())))
                            : Opt.<ToolTarget>none();
                case TraceEntry.Variant.ScopeUse variant ->
                    Site.at(variant.keyLiteral(), site) || Site.at(Opt.some(entry.loc()), site)
                            ? Opt.<ToolTarget>some(new Local(Site.of(variant.bind())))
                            : Opt.<ToolTarget>none();
                case TraceEntry.Variant.Flow variant -> Opt.<ToolTarget>none();
                case TraceEntry.Variant.Call variant -> Opt.<ToolTarget>none();
            };
            if (found.optIsSome()) return Result.ok(found.optUnwrap());
        }
        return Result.err("no definition or use at this expression");
    }

    static TList<Use> uses(CacheView cache, ToolTarget target) {
        var out = new TList<Use>();
        for (var other : cache.cacheViewTraceUnits()) {
            var trace = cache.cacheViewTrace(other);
            if (trace.optIsNone()) continue;
            for (var entry : trace.optUnwrap()) {
                switch (target) {
                    case Field targetVariant -> {
                        switch (entry.variant()) {
                            case TraceEntry.Variant.FieldDef variant -> {
                                if (sameDefinition(variant.identity(), targetVariant.identity())
                                        && variant.key().equals(targetVariant.key())) {
                                    out.add(new Use(entry.loc(), "field_def", variant.keyLiteral()));
                                }
                            }
                            case TraceEntry.Variant.FieldUse variant -> {
                                if (variant.identity().optIsSome()
                                        && sameDefinition(variant.identity().optUnwrap(), targetVariant.identity())
                                        && variant.key().equals(targetVariant.key())) {
                                    out.add(new Use(entry.loc(), "field_use", variant.keyLiteral()));
                                } else if (variant.identity().optIsNone()
                                        && variant.key().equals(targetVariant.key())) {
                                    out.add(new Use(entry.loc(), "field_use_untyped", Opt.none()));
                                }
                            }
                            case TraceEntry.Variant.Bind variant -> {}
                            case TraceEntry.Variant.ScopeUse variant -> {}
                            case TraceEntry.Variant.Flow variant -> {}
                            case TraceEntry.Variant.Call variant -> {}
                        }
                    }
                    case Local targetVariant -> {
                        switch (entry.variant()) {
                            case TraceEntry.Variant.Bind variant -> {
                                if (Site.of(entry.loc()).equals(targetVariant.bind())) {
                                    out.add(new Use(entry.loc(), "bind", variant.keyLiteral()));
                                }
                            }
                            case TraceEntry.Variant.ScopeUse variant -> {
                                if (Site.of(variant.bind()).equals(targetVariant.bind())) {
                                    out.add(new Use(entry.loc(), "scope_use", variant.keyLiteral()));
                                }
                            }
                            case TraceEntry.Variant.FieldDef variant -> {}
                            case TraceEntry.Variant.FieldUse variant -> {}
                            case TraceEntry.Variant.Flow variant -> {}
                            case TraceEntry.Variant.Call variant -> {}
                        }
                    }
                }
            }
        }
        return out;
    }

    static boolean sameDefinition(Unique a, Unique b) {
        return switch (a) {
            case Unique.Builtin aVariant -> a.equals(b);
            case Unique.Source aVariant ->
                switch (b) {
                    case Unique.Builtin bVariant -> false;
                    case Unique.Source bVariant ->
                        aVariant.creation().loc().equals(bVariant.creation().loc());
                };
        };
    }

    static SourceSpecAbsolute specOf(CacheView cache, long source) {
        var spec = cache.cacheViewSourceSpec(new SourceId(source));
        if (spec.optIsNone()) throw new IllegalStateException("trace names an unknown source id: " + source);
        return spec.optUnwrap();
    }
}
