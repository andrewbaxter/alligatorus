package compilerxyz.main.langhelp;

import compilerxyz.main.eval.BindSite;
import compilerxyz.main.eval.BindUse;
import compilerxyz.main.eval.ImportRequest;
import compilerxyz.main.eval.SourceId;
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

        record Unused(String path, long expr) implements Finding {
            @Override
            public String findingLine() {
                return path + "#" + expr + ": binding is never read and its type has no drop";
            }
        }

        String findingLine();
    }

    public record Cleaned(TList<Finding> findings, CacheReal.CacheCollected collected) {}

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
                var binds = new TList<SourceExpr>();
                switch (module) {
                    case SourceModule.V1 sourceModule -> {
                        for (var expr : sourceModule.exprs()) bindsCollect(expr, binds);
                    }
                }
                for (var bind : binds) {
                    var site = new BindSite(source.optUnwrap(), bind.id().value());
                    if (facts.failedSites().contains(site)) continue;
                    var use = facts.binds().getOpt(site).optUnwrapOr(BindUse.NONE);
                    if (!use.evaluated()) {
                        findings.add(new Finding.Unevaluated(path, bind.id().value()));
                    } else if (!use.read() && !use.dropped()) {
                        findings.add(new Finding.Unused(path, bind.id().value()));
                    }
                }
            }
            return Result.ok(new Cleaned(findings, cache.cacheCollect()));
        });
    }

    private static void bindsCollect(SourceExpr expr, TList<SourceExpr> out) {
        switch (expr.variant()) {
            case SourceExpr.As variant -> {
                bindsCollect(variant.base(), out);
                bindsCollect(variant.target(), out);
            }
            case SourceExpr.Bind variant -> {
                out.add(expr);
                bindsCollect(variant.name(), out);
                bindsCollect(variant.value(), out);
            }
            case SourceExpr.Call variant -> {
                bindsCollect(variant.func(), out);
                bindsCollect(variant.arg(), out);
            }
            case SourceExpr.Field variant -> {
                bindsCollect(variant.base(), out);
                bindsCollect(variant.key(), out);
            }
            case SourceExpr.Foreach variant -> {
                bindsCollect(variant.base(), out);
                bindsCollect(variant.elementKey(), out);
                bindsCollect(variant.body(), out);
            }
            case SourceExpr.Graft variant -> bindsCollect(variant.expr(), out);
            case SourceExpr.If variant -> {
                for (var branch : variant.conditions()) {
                    bindsCollect(branch.condition(), out);
                    bindsCollect(branch.body(), out);
                }
                bindsCollectOpt(variant.fallback(), out);
            }
            case SourceExpr.Import variant -> bindsCollect(variant.arg(), out);
            case SourceExpr.ImportOverride variant -> bindsCollect(variant.body(), out);
            case SourceExpr.Labeled variant -> bindsCollect(variant.inner(), out);
            case SourceExpr.Loop variant -> bindsCollect(variant.body(), out);
            case SourceExpr.Literal variant -> {}
            case SourceExpr.Lower variant -> bindsCollect(variant.expr(), out);
            case SourceExpr.Match variant -> {
                bindsCollect(variant.base(), out);
                bindsCollect(variant.elementKey(), out);
                for (var branch : variant.cases()) {
                    bindsCollect(branch.condition(), out);
                    bindsCollect(branch.body(), out);
                }
                bindsCollectOpt(variant.fallback(), out);
            }
            case SourceExpr.OperatorBinary variant -> {
                bindsCollect(variant.base(), out);
                bindsCollect(variant.reference(), out);
            }
            case SourceExpr.OperatorUnary variant -> bindsCollect(variant.base(), out);
            case SourceExpr.Pipe variant -> {
                bindsCollect(variant.self(), out);
                bindsCollect(variant.func(), out);
                bindsCollect(variant.arg(), out);
            }
            case SourceExpr.Record variant -> {
                for (var entry : variant.entries()) {
                    bindsCollect(entry.key(), out);
                    bindsCollect(entry.value(), out);
                }
            }
            case SourceExpr.Return variant -> bindsCollectOpt(variant.value(), out);
            case SourceExpr.ScopeUse variant -> bindsCollect(variant.key(), out);
            case SourceExpr.Seq variant -> {
                for (var sub : variant.exprs()) bindsCollect(sub, out);
            }
            case SourceExpr.Set variant -> {
                bindsCollect(variant.base(), out);
                bindsCollect(variant.value(), out);
            }
            case SourceExpr.Stage variant -> bindsCollect(variant.expr(), out);
            case SourceExpr.Try variant -> {
                bindsCollect(variant.body(), out);
                if (variant.catchClause().optIsSome()) {
                    var clause = variant.catchClause().optUnwrap();
                    bindsCollect(clause.bindingName(), out);
                    bindsCollect(clause.exceptionType(), out);
                    bindsCollect(clause.body(), out);
                }
                bindsCollectOpt(variant.finallyBlock(), out);
            }
            case SourceExpr.Tuple variant -> {
                for (var sub : variant.exprs()) bindsCollect(sub, out);
            }
        }
    }

    private static void bindsCollectOpt(Opt<SourceExpr> expr, TList<SourceExpr> out) {
        if (expr.optIsSome()) bindsCollect(expr.optUnwrap(), out);
    }
}
