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
import compilerxyz.prelude.util.TSet;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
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

        record Uncalled(String path, long expr) implements Finding {
            @Override
            public String findingLine() {
                return path + "#" + expr + ": function is never called";
            }
        }

        record UncalledInterfaceMethod(String path, long expr) implements Finding {
            @Override
            public String findingLine() {
                return path + "#" + expr + ": interface method is never called";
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

    private record SitesWalk(
            String path,
            SourceId source,
            CacheReal.UniverseFacts facts,
            TSet<StatementSite> called,
            TList<Finding> findings) {}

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
            var called = new TSet<StatementSite>();
            var pending = new ArrayDeque<StatementSite>();
            for (var root : facts.rootCalls()) pending.add(root);
            while (!pending.isEmpty()) {
                var site = pending.poll();
                if (!called.add(site)) continue;
                for (var next : facts.calls().getOpt(site).optUnwrapOr(new TSet<>())) pending.add(next);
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
                var walk = new SitesWalk(path, source.optUnwrap(), facts, called, findings);
                switch (module) {
                    case SourceModule.V1 sourceModule -> {
                        for (var expr : sourceModule.exprs()) siteVisit(expr, true, walk);
                    }
                }
            }
            return Result.ok(new Cleaned(findings, cache.cacheCollect()));
        });
    }

    private static void siteVisit(SourceExpr expr, boolean position, SitesWalk out) {
        Opt<SourceExpr> first = switch (expr.variant()) {
            case SourceExpr.As variant -> Opt.<SourceExpr>none();
            case SourceExpr.Bind variant -> Opt.<SourceExpr>none();
            case SourceExpr.Call variant -> Opt.<SourceExpr>none();
            case SourceExpr.Field variant -> Opt.<SourceExpr>none();
            case SourceExpr.Foreach variant -> Opt.<SourceExpr>none();
            case SourceExpr.Graft variant -> Opt.<SourceExpr>none();
            case SourceExpr.If variant -> Opt.<SourceExpr>none();
            case SourceExpr.Import variant -> Opt.<SourceExpr>none();
            case SourceExpr.ImportOverride variant -> Opt.<SourceExpr>none();
            case SourceExpr.Labeled variant -> Opt.<SourceExpr>none();
            case SourceExpr.Loop variant -> Opt.<SourceExpr>none();
            case SourceExpr.Literal variant -> Opt.<SourceExpr>none();
            case SourceExpr.Lower variant -> Opt.<SourceExpr>none();
            case SourceExpr.Match variant -> Opt.<SourceExpr>none();
            case SourceExpr.OperatorBinary variant -> Opt.<SourceExpr>none();
            case SourceExpr.OperatorUnary variant -> Opt.<SourceExpr>none();
            case SourceExpr.Pipe variant -> Opt.<SourceExpr>none();
            case SourceExpr.Record variant -> Opt.<SourceExpr>none();
            case SourceExpr.Return variant -> Opt.<SourceExpr>none();
            case SourceExpr.ScopeUse variant -> Opt.<SourceExpr>none();
            case SourceExpr.Seq variant ->
                variant.exprs().isEmpty()
                        ? Opt.<SourceExpr>none()
                        : Opt.some(variant.exprs().get(0));
            case SourceExpr.Set variant -> Opt.<SourceExpr>none();
            case SourceExpr.Stage variant -> Opt.<SourceExpr>none();
            case SourceExpr.Try variant -> Opt.<SourceExpr>none();
            case SourceExpr.Tuple variant -> Opt.<SourceExpr>none();
        };
        var id = expr.id().value();
        var body = new StatementSite(out.source(), id);
        if (!out.called().contains(body)) {
            if (out.facts().bodies().contains(body)) {
                out.findings().add(new Finding.Uncalled(out.path(), id));
                return;
            }
            if (out.facts().interfaceMethods().contains(body)) {
                out.findings().add(new Finding.UncalledInterfaceMethod(out.path(), id));
                return;
            }
            if (out.facts().implBodies().contains(body)) return;
        }
        if (!position && first.optIsNone()) {
            sitesWalk(expr, out);
            return;
        }
        if (bindIs(expr)) {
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
            boolean reached = out.facts().statements().contains(site)
                    || out.facts().failedStatements().contains(site);
            if (first.optIsSome()) {
                var entry = first.optUnwrap();
                var entryId = entry.id().value();
                if (bindIs(entry)) {
                    var entrySite = new BindSite(out.source(), entryId);
                    reached = reached
                            || out.facts().failedSites().contains(entrySite)
                            || out.facts()
                                    .binds()
                                    .getOpt(entrySite)
                                    .optUnwrapOr(BindUse.NONE)
                                    .evaluated();
                } else {
                    var entrySite = new StatementSite(out.source(), entryId);
                    reached = reached
                            || out.facts().statements().contains(entrySite)
                            || out.facts().failedStatements().contains(entrySite);
                }
            }
            if (!reached) {
                out.findings().add(new Finding.Dead(out.path(), id));
                return;
            }
        }
        sitesWalk(expr, out);
    }

    private static boolean bindIs(SourceExpr expr) {
        return switch (expr.variant()) {
            case SourceExpr.As variant -> false;
            case SourceExpr.Bind variant -> true;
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
    }

    private static void siteVisitOpt(Opt<SourceExpr> expr, boolean position, SitesWalk out) {
        if (expr.optIsSome()) siteVisit(expr.optUnwrap(), position, out);
    }

    private static void sitesWalk(SourceExpr expr, SitesWalk out) {
        switch (expr.variant()) {
            case SourceExpr.As variant -> {
                siteVisit(variant.base(), false, out);
                siteVisit(variant.target(), false, out);
            }
            case SourceExpr.Bind variant -> {
                siteVisit(variant.name(), false, out);
                siteVisit(variant.value(), false, out);
            }
            case SourceExpr.Call variant -> {
                siteVisit(variant.func(), false, out);
                siteVisit(variant.arg(), false, out);
            }
            case SourceExpr.Field variant -> {
                siteVisit(variant.base(), false, out);
                siteVisit(variant.key(), false, out);
            }
            case SourceExpr.Foreach variant -> {
                siteVisit(variant.base(), false, out);
                siteVisit(variant.elementKey(), false, out);
                siteVisit(variant.body(), true, out);
            }
            case SourceExpr.Graft variant -> siteVisit(variant.expr(), false, out);
            case SourceExpr.If variant -> {
                for (var branch : variant.conditions()) {
                    siteVisit(branch.condition(), false, out);
                    siteVisit(branch.body(), true, out);
                }
                siteVisitOpt(variant.fallback(), true, out);
            }
            case SourceExpr.Import variant -> siteVisit(variant.arg(), false, out);
            case SourceExpr.ImportOverride variant -> siteVisit(variant.body(), false, out);
            case SourceExpr.Labeled variant -> siteVisit(variant.inner(), false, out);
            case SourceExpr.Loop variant -> siteVisit(variant.body(), true, out);
            case SourceExpr.Literal variant -> {}
            case SourceExpr.Lower variant -> siteVisit(variant.expr(), false, out);
            case SourceExpr.Match variant -> {
                siteVisit(variant.base(), false, out);
                siteVisit(variant.elementKey(), false, out);
                for (var branch : variant.cases()) {
                    siteVisit(branch.condition(), false, out);
                    siteVisit(branch.body(), true, out);
                }
                siteVisitOpt(variant.fallback(), true, out);
            }
            case SourceExpr.OperatorBinary variant -> {
                siteVisit(variant.base(), false, out);
                siteVisit(variant.reference(), false, out);
            }
            case SourceExpr.OperatorUnary variant -> siteVisit(variant.base(), false, out);
            case SourceExpr.Pipe variant -> {
                siteVisit(variant.self(), false, out);
                siteVisit(variant.func(), false, out);
                siteVisit(variant.arg(), false, out);
            }
            case SourceExpr.Record variant -> {
                for (var entry : variant.entries()) {
                    siteVisit(entry.key(), false, out);
                    siteVisit(entry.value(), false, out);
                }
            }
            case SourceExpr.Return variant -> siteVisitOpt(variant.value(), false, out);
            case SourceExpr.ScopeUse variant -> siteVisit(variant.key(), false, out);
            case SourceExpr.Seq variant -> {
                for (var sub : variant.exprs()) siteVisit(sub, true, out);
            }
            case SourceExpr.Set variant -> {
                siteVisit(variant.base(), false, out);
                siteVisit(variant.value(), false, out);
            }
            case SourceExpr.Stage variant -> siteVisit(variant.expr(), false, out);
            case SourceExpr.Try variant -> {
                siteVisit(variant.body(), false, out);
                if (variant.catchClause().optIsSome()) {
                    var clause = variant.catchClause().optUnwrap();
                    siteVisit(clause.bindingName(), false, out);
                    siteVisit(clause.exceptionType(), false, out);
                    siteVisit(clause.body(), true, out);
                }
                siteVisitOpt(variant.finallyBlock(), false, out);
            }
            case SourceExpr.Tuple variant -> {
                for (var sub : variant.exprs()) siteVisit(sub, false, out);
            }
        }
    }
}
