package compilerxyz.main.langhelp.cluster;

import compilerxyz.main.eval.value.source.AspectFunctionSourceLocal;
import compilerxyz.main.langhelp.UniverseClean;
import compilerxyz.main.langhelp.tools.ToolModule;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceLiteral;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TSet;
import java.nio.file.Path;

public final class ClusterImportHints {
    private ClusterImportHints() {}

    public static TList<String> collect(SourceModule module, SourceSpecAbsolute.Local current) {
        var seen = new TSet<String>();
        var out = new TList<String>();
        switch (module) {
            case SourceModule.V1 sourceModule -> {
                for (var expr : sourceModule.exprs()) visit(expr, current, seen, out);
            }
        }
        return out;
    }

    private static Opt<String> literalString(SourceExpr expr) {
        return switch (ToolModule.unannotated(expr).variant()) {
            case SourceExpr.Literal variant ->
                switch (variant.value()) {
                    case SourceLiteral.Str literal -> Opt.some(literal.value());
                    default -> Opt.none();
                };
            default -> Opt.none();
        };
    }

    private static void visit(SourceExpr expr, SourceSpecAbsolute.Local current, TSet<String> seen, TList<String> out) {
        switch (expr.variant()) {
            case SourceExpr.Import variant -> {
                switch (ToolModule.unannotated(variant.arg()).variant()) {
                    case SourceExpr.Record record -> {
                        for (var entry : record.entries()) {
                            switch (ToolModule.unannotated(entry.value()).variant()) {
                                case SourceExpr.Call call -> {
                                    var at = ToolModule.unannotated(call.func());
                                    var matched = true;
                                    for (var segment : new String[] {"local", "source"}) {
                                        switch (at.variant()) {
                                            case SourceExpr.Field field -> {
                                                if (!literalString(field.key()).equals(Opt.some(segment)))
                                                    matched = false;
                                                at = ToolModule.unannotated(field.base());
                                            }
                                            default -> matched = false;
                                        }
                                        if (!matched) break;
                                    }
                                    if (matched) {
                                        matched = switch (at.variant()) {
                                            case SourceExpr.ScopeUse scope ->
                                                literalString(scope.key()).equals(Opt.some("builtins"));
                                            default -> false;
                                        };
                                    }
                                    if (!matched) continue;
                                    var path = literalString(call.arg());
                                    if (path.optIsNone()) continue;
                                    var key = AspectFunctionSourceLocal.localRelative(
                                                    current, Path.of(path.optUnwrap()))
                                            .sourceSpecAbsoluteSpecKey();
                                    if (seen.add(key)) out.add(key);
                                }
                                default -> {}
                            }
                        }
                    }
                    default -> {}
                }
            }
            case SourceExpr.ImportOverride variant -> {
                return;
            }
            default -> {}
        }
        for (var child : UniverseClean.childrenOf(expr)) visit(child.expr(), current, seen, out);
    }
}
