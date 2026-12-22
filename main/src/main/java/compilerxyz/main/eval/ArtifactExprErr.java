package compilerxyz.main.eval;

import compilerxyz.main.safejson.SafeJsonSerializable;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.TList;

public record ArtifactExprErr(ArtifactExpr.ArtifactQExprId loc, TList<Sub> errors) implements SafeJsonSerializable {
    public sealed interface Sub {
        record Opaque(String message) implements Sub {}

        record ImportFailed(String spec, String reason) implements Sub {}
    }

    public static ArtifactExprErr fromExprErr(ExprErr err) {
        var subs = new TList<Sub>(err.errors().size());
        for (var sub : err.errors()) {
            subs.add(
                    switch (sub) {
                        case ExprSubErr.Opaque exprSubErr -> new Sub.Opaque(exprSubErr.message());
                        case ExprSubErr.ImportFailed exprSubErr ->
                            new Sub.ImportFailed(exprSubErr.spec().sourceSpecAbsoluteSpecKey(), exprSubErr.reason());
                    });
        }
        return new ArtifactExprErr(ArtifactExpr.ArtifactQExprId.fromQExprId(err.loc()), subs);
    }

    public ExprErr toExprErr() {
        var subs = new TList<ExprSubErr>(errors.size());
        for (var sub : errors) {
            subs.add(
                    switch (sub) {
                        case Sub.Opaque subVariant -> new ExprSubErr.Opaque(subVariant.message());
                        case Sub.ImportFailed subVariant ->
                            new ExprSubErr.ImportFailed(
                                    SourceSpecAbsolute.sourceSpecAbsoluteParseKey(subVariant.spec()),
                                    subVariant.reason());
                    });
        }
        return new ExprErr(loc.toQExprId(), subs);
    }
}
