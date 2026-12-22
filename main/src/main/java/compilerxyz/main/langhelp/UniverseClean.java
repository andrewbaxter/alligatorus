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
            TSet<Long> interrupted,
            TList<Finding> findings) {}

    private record Child(SourceExpr expr, boolean position) {}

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
                var errorSites = new TSet<Long>();
                for (var site : facts.interrupted()) {
                    if (site.source().equals(source.optUnwrap())) errorSites.add(site.expr());
                }
                var interrupted = new TSet<Long>();
                var walk = new SitesWalk(path, source.optUnwrap(), facts, called, interrupted, findings);
                switch (module) {
                    case SourceModule.V1 sourceModule -> {
                        for (var expr : sourceModule.exprs()) interruptedMark(expr, errorSites, interrupted);
                        for (var expr : sourceModule.exprs()) siteVisit(expr, true, false, walk);
                    }
                }
            }
            return Result.ok(new Cleaned(findings, cache.cacheCollect()));
        });
    }

    private static boolean interruptedMark(SourceExpr expr, TSet<Long> errorSites, TSet<Long> interrupted) {
        var id = expr.id().value();
        var open = errorSites.contains(id);
        for (var child : childrenOf(expr)) {
            if (interruptedMark(child.expr(), errorSites, interrupted)) open = true;
        }
        if (open) interrupted.add(id);
        boolean stage = switch (expr.variant()) {
            case SourceExpr.As variant -> false;
            case SourceExpr.Bind variant -> false;
            case SourceExpr.Call variant -> false;
            case SourceExpr.Field variant -> false;
            case SourceExpr.Foreach variant -> false;
            case SourceExpr.Graft variant -> false;
            case SourceExpr.If variant -> false;
            case SourceExpr.Import variant -> false;
            case SourceExpr.ImportOverride variant -> false;
            case SourceExpr.RegisterMetadataSupplementer variant -> false;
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
            case SourceExpr.Stage variant -> true;
            case SourceExpr.Try variant -> false;
            case SourceExpr.Tuple variant -> false;
        };
        return open && !stage;
    }

    private static void siteVisit(SourceExpr expr, boolean position, boolean inInterrupted, SitesWalk out) {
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
            case SourceExpr.RegisterMetadataSupplementer variant -> Opt.<SourceExpr>none();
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
        var callSite = new StatementSite(out.source(), id);
        if (!out.called().contains(callSite)) {
            if (out.facts().functions().contains(callSite)) {
                out.findings().add(new Finding.Uncalled(out.path(), id));
                return;
            }
            if (out.facts().interfaceMethods().contains(callSite)) {
                out.findings().add(new Finding.UncalledInterfaceMethod(out.path(), id));
                return;
            }
            if (out.facts().bodies().contains(callSite)) return;
        }
        var interrupted = out.interrupted().contains(id);
        if (!position && first.optIsNone()) {
            sitesWalk(expr, interrupted, out);
            return;
        }
        var exempt = inInterrupted || interrupted;
        if (bindIs(expr)) {
            var site = new BindSite(out.source(), id);
            if (!out.facts().failedSites().contains(site)) {
                var use = out.facts().binds().getOpt(site).optUnwrapOr(BindUse.NONE);
                if (!use.evaluated()) {
                    if (!exempt) out.findings().add(new Finding.Unevaluated(out.path(), id));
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
                if (!exempt) out.findings().add(new Finding.Dead(out.path(), id));
                return;
            }
        }
        sitesWalk(expr, interrupted, out);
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
            case SourceExpr.RegisterMetadataSupplementer variant -> false;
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

    private static void sitesWalk(SourceExpr expr, boolean inInterrupted, SitesWalk out) {
        for (var child : childrenOf(expr)) siteVisit(child.expr(), child.position(), inInterrupted, out);
    }

    private static TList<Child> childrenOf(SourceExpr expr) {
        var out = new TList<Child>();
        switch (expr.variant()) {
            case SourceExpr.As variant -> {
                out.add(new Child(variant.base(), false));
                out.add(new Child(variant.target(), false));
            }
            case SourceExpr.Bind variant -> {
                out.add(new Child(variant.name(), false));
                out.add(new Child(variant.value(), false));
            }
            case SourceExpr.Call variant -> {
                out.add(new Child(variant.func(), false));
                out.add(new Child(variant.arg(), false));
            }
            case SourceExpr.Field variant -> {
                out.add(new Child(variant.base(), false));
                out.add(new Child(variant.key(), false));
            }
            case SourceExpr.Foreach variant -> {
                out.add(new Child(variant.base(), false));
                out.add(new Child(variant.elementKey(), false));
                out.add(new Child(variant.body(), true));
            }
            case SourceExpr.Graft variant -> out.add(new Child(variant.expr(), false));
            case SourceExpr.If variant -> {
                for (var branch : variant.conditions()) {
                    out.add(new Child(branch.condition(), false));
                    out.add(new Child(branch.body(), true));
                }
                if (variant.fallback().optIsSome())
                    out.add(new Child(variant.fallback().optUnwrap(), true));
            }
            case SourceExpr.Import variant -> out.add(new Child(variant.arg(), false));
            case SourceExpr.ImportOverride variant -> out.add(new Child(variant.body(), false));
            case SourceExpr.RegisterMetadataSupplementer variant -> {
                out.add(new Child(variant.key(), false));
                out.add(new Child(variant.body(), false));
            }
            case SourceExpr.Labeled variant -> out.add(new Child(variant.inner(), false));
            case SourceExpr.Loop variant -> out.add(new Child(variant.body(), true));
            case SourceExpr.Literal variant -> {}
            case SourceExpr.Lower variant -> out.add(new Child(variant.expr(), false));
            case SourceExpr.Match variant -> {
                out.add(new Child(variant.base(), false));
                out.add(new Child(variant.elementKey(), false));
                for (var branch : variant.cases()) {
                    out.add(new Child(branch.condition(), false));
                    out.add(new Child(branch.body(), true));
                }
                if (variant.fallback().optIsSome())
                    out.add(new Child(variant.fallback().optUnwrap(), true));
            }
            case SourceExpr.OperatorBinary variant -> {
                out.add(new Child(variant.base(), false));
                out.add(new Child(variant.reference(), false));
            }
            case SourceExpr.OperatorUnary variant -> out.add(new Child(variant.base(), false));
            case SourceExpr.Pipe variant -> {
                out.add(new Child(variant.self(), false));
                out.add(new Child(variant.func(), false));
                out.add(new Child(variant.arg(), false));
            }
            case SourceExpr.Record variant -> {
                for (var entry : variant.entries()) {
                    out.add(new Child(entry.key(), false));
                    out.add(new Child(entry.value(), false));
                }
            }
            case SourceExpr.Return variant -> {
                if (variant.value().optIsSome())
                    out.add(new Child(variant.value().optUnwrap(), false));
            }
            case SourceExpr.ScopeUse variant -> out.add(new Child(variant.key(), false));
            case SourceExpr.Seq variant -> {
                for (var sub : variant.exprs()) out.add(new Child(sub, true));
            }
            case SourceExpr.Set variant -> {
                out.add(new Child(variant.base(), false));
                out.add(new Child(variant.value(), false));
            }
            case SourceExpr.Stage variant -> out.add(new Child(variant.expr(), false));
            case SourceExpr.Try variant -> {
                out.add(new Child(variant.body(), false));
                if (variant.catchClause().optIsSome()) {
                    var clause = variant.catchClause().optUnwrap();
                    out.add(new Child(clause.bindingName(), false));
                    out.add(new Child(clause.exceptionType(), false));
                    out.add(new Child(clause.body(), true));
                }
                if (variant.finallyBlock().optIsSome())
                    out.add(new Child(variant.finallyBlock().optUnwrap(), false));
            }
            case SourceExpr.Tuple variant -> {
                for (var sub : variant.exprs()) out.add(new Child(sub, false));
            }
        }
        return out;
    }
}
