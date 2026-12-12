package compilerxyz.main.langhelp;

import compilerxyz.main.eval.BindSite;
import compilerxyz.main.eval.BindUse;
import compilerxyz.main.eval.ImportRequest;
import compilerxyz.main.eval.SourceId;
import compilerxyz.main.eval.StatementSite;
import compilerxyz.main.langhelp.cache.CacheReal;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.TreeSet;

public final class UniverseClean {
    private UniverseClean() {}

    public sealed interface Finding {
        record Unreachable(String path) implements Finding {
            @Override
            public String findingLine() {
                return path + ": module is not reachable from any root of the universe";
            }
        }

        record Unevaluated(String path, long expr) implements Finding {
            @Override
            public String findingLine() {
                return path + "#" + expr + ": binding is never evaluated";
            }
        }

        record Dead(String path, long expr) implements Finding {
            @Override
            public String findingLine() {
                return path + "#" + expr + ": statement is never evaluated";
            }
        }

        record Unused(String path, long expr) implements Finding {
            @Override
            public String findingLine() {
                return path + "#" + expr + ": binding is never read and its type has no drop";
            }
        }

        String findingLine();
    }

    public record Cleaned(TList<Finding> findings, CacheReal.CacheCollected collected) {}

    private record SitesWalk(String path, SourceId source, CacheReal.UniverseFacts facts, TList<Finding> findings) {}

    public static Result<Cleaned, String> universeClean(CacheReal cache, String universe, TList<Path> dirs) {
        return cache.universeLocked(universe, () -> {
            cache.compilesPrepare();
            CacheReal.UniverseFacts facts;
            switch (cache.universeFacts(universe)) {
                case Result.Ok<CacheReal.UniverseFacts, String> result -> facts = result.value();
                case Result.Err<CacheReal.UniverseFacts, String> result -> {
                    return Result.err(result.error());
                }
            }
            var reachable = new TMap<String, SourceId>();
            for (var id : facts.compiles()) {
                switch (cache.sourcesSpecOf(id.source()).optUnwrap()) {
                    case SourceSpecAbsolute.Local sourceSpecAbsolute ->
                        reachable.put(sourceSpecAbsolute.path(), id.source());
                    case SourceSpecAbsolute.Remote sourceSpecAbsolute -> {}
                    case SourceSpecAbsolute.Virtual sourceSpecAbsolute -> {}
                }
            }
            var files = new TreeSet<String>();
            for (var dir : dirs) {
                var abs = dir.toAbsolutePath().normalize();
                if (!Files.exists(abs)) return Result.err("no such file or directory: " + dir);
                try (var walk = Files.walk(abs)) {
                    walk.filter(p -> Files.isRegularFile(p) && CacheReal.isModulePath(p.toString()))
                            .forEach(p -> files.add(p.toString()));
                } catch (IOException e) {
                    return Result.err("cannot list " + dir + ": " + e.getMessage());
                }
            }
            var findings = new TList<Finding>();
            for (var path : files) {
                var source = reachable.getOpt(path);
                if (source.optIsNone()) {
                    findings.add(new Finding.Unreachable(path));
                    continue;
                }
                if (facts.failed().contains(source.optUnwrap())) continue;
                SourceModule module;
                try (var session = cache.cacheSession()) {
                    switch (session.sourcesGet(ImportRequest.plain(new SourceSpecAbsolute.Local(path)))) {
                        case Result.Ok<Sources.SourceResolved, String> result -> {
                            switch (result.value()) {
                                case Sources.SourceResolved.Module sourceResolved -> module = sourceResolved.module();
                                case Sources.SourceResolved.Bundle sourceResolved ->
                                    throw new IllegalStateException("module file resolved to a bundle: " + path);
                            }
                        }
                        case Result.Err<Sources.SourceResolved, String> result -> {
                            return Result.err(result.error());
                        }
                    }
                }
                var walk = new SitesWalk(path, source.optUnwrap(), facts, findings);
                switch (module) {
                    case SourceModule.V1 sourceModule -> {
                        for (var expr : sourceModule.exprs()) siteVisit(expr, walk);
                    }
                }
            }
            return Result.ok(new Cleaned(findings, cache.cacheCollect()));
        });
    }

    private static void siteVisit(SourceExpr expr, SitesWalk out) {
        var id = expr.id().value();
        boolean isBind = switch (expr.variant()) {
            case SourceExpr.Bind variant -> true;
            case SourceExpr.As variant -> false;
            case SourceExpr.Call variant -> false;
            case SourceExpr.Field variant -> false;
            case SourceExpr.Foreach variant -> false;
            case SourceExpr.Graft variant -> false;
            case SourceExpr.If variant -> false;
            case SourceExpr.Import variant -> false;
            case SourceExpr.ImportOverride variant -> false;
            case SourceExpr.Labeled variant -> false;
            case SourceExpr.Loop variant -> false;
            case SourceExpr.Literal variant -> false;
            case SourceExpr.Lower variant -> false;
            case SourceExpr.Match variant -> false;
            case SourceExpr.OperatorBinary variant -> false;
            case SourceExpr.OperatorUnary variant -> false;
            case SourceExpr.Pipe variant -> false;
            case SourceExpr.Record variant -> false;
            case SourceExpr.Return variant -> false;
            case SourceExpr.ScopeUse variant -> false;
            case SourceExpr.Seq variant -> false;
            case SourceExpr.Set variant -> false;
            case SourceExpr.Stage variant -> false;
            case SourceExpr.Try variant -> false;
            case SourceExpr.Tuple variant -> false;
        };
        if (isBind) {
            var site = new BindSite(out.source(), id);
            if (!out.facts().failedSites().contains(site)) {
                var use = out.facts().binds().getOpt(site).optUnwrapOr(BindUse.NONE);
                if (!use.evaluated()) {
                    out.findings().add(new Finding.Unevaluated(out.path(), id));
                    return;
                }
                if (!use.read() && !use.dropped()) out.findings().add(new Finding.Unused(out.path(), id));
            }
        } else {
            var site = new StatementSite(out.source(), id);
            if (!out.facts().statements().contains(site)
                    && !out.facts().failedStatements().contains(site)) {
                out.findings().add(new Finding.Dead(out.path(), id));
                return;
            }
        }
        sitesWalk(expr, out);
    }

    private static void siteVisitOpt(Opt<SourceExpr> expr, SitesWalk out) {
        if (expr.optIsSome()) siteVisit(expr.optUnwrap(), out);
    }

    private static void sitesWalk(SourceExpr expr, SitesWalk out) {
        switch (expr.variant()) {
            case SourceExpr.As variant -> {
                sitesWalk(variant.base(), out);
                sitesWalk(variant.target(), out);
            }
            case SourceExpr.Bind variant -> {
                sitesWalk(variant.name(), out);
                sitesWalk(variant.value(), out);
            }
            case SourceExpr.Call variant -> {
                sitesWalk(variant.func(), out);
                sitesWalk(variant.arg(), out);
            }
            case SourceExpr.Field variant -> {
                sitesWalk(variant.base(), out);
                sitesWalk(variant.key(), out);
            }
            case SourceExpr.Foreach variant -> {
                sitesWalk(variant.base(), out);
                sitesWalk(variant.elementKey(), out);
                siteVisit(variant.body(), out);
            }
            case SourceExpr.Graft variant -> sitesWalk(variant.expr(), out);
            case SourceExpr.If variant -> {
                for (var branch : variant.conditions()) {
                    sitesWalk(branch.condition(), out);
                    siteVisit(branch.body(), out);
                }
                siteVisitOpt(variant.fallback(), out);
            }
            case SourceExpr.Import variant -> sitesWalk(variant.arg(), out);
            case SourceExpr.ImportOverride variant -> sitesWalk(variant.body(), out);
            case SourceExpr.Labeled variant -> sitesWalk(variant.inner(), out);
            case SourceExpr.Loop variant -> siteVisit(variant.body(), out);
            case SourceExpr.Literal variant -> {}
            case SourceExpr.Lower variant -> sitesWalk(variant.expr(), out);
            case SourceExpr.Match variant -> {
                sitesWalk(variant.base(), out);
                sitesWalk(variant.elementKey(), out);
                for (var branch : variant.cases()) {
                    sitesWalk(branch.condition(), out);
                    siteVisit(branch.body(), out);
                }
                siteVisitOpt(variant.fallback(), out);
            }
            case SourceExpr.OperatorBinary variant -> {
                sitesWalk(variant.base(), out);
                sitesWalk(variant.reference(), out);
            }
            case SourceExpr.OperatorUnary variant -> sitesWalk(variant.base(), out);
            case SourceExpr.Pipe variant -> {
                sitesWalk(variant.self(), out);
                sitesWalk(variant.func(), out);
                sitesWalk(variant.arg(), out);
            }
            case SourceExpr.Record variant -> {
                for (var entry : variant.entries()) {
                    sitesWalk(entry.key(), out);
                    sitesWalk(entry.value(), out);
                }
            }
            case SourceExpr.Return variant -> sitesWalkOpt(variant.value(), out);
            case SourceExpr.ScopeUse variant -> sitesWalk(variant.key(), out);
            case SourceExpr.Seq variant -> {
                for (var sub : variant.exprs()) siteVisit(sub, out);
            }
            case SourceExpr.Set variant -> {
                sitesWalk(variant.base(), out);
                sitesWalk(variant.value(), out);
            }
            case SourceExpr.Stage variant -> sitesWalk(variant.expr(), out);
            case SourceExpr.Try variant -> {
                sitesWalk(variant.body(), out);
                if (variant.catchClause().optIsSome()) {
                    var clause = variant.catchClause().optUnwrap();
                    sitesWalk(clause.bindingName(), out);
                    sitesWalk(clause.exceptionType(), out);
                    siteVisit(clause.body(), out);
                }
                sitesWalkOpt(variant.finallyBlock(), out);
            }
            case SourceExpr.Tuple variant -> {
                for (var sub : variant.exprs()) sitesWalk(sub, out);
            }
        }
    }

    private static void sitesWalkOpt(Opt<SourceExpr> expr, SitesWalk out) {
        if (expr.optIsSome()) sitesWalk(expr.optUnwrap(), out);
    }
}
