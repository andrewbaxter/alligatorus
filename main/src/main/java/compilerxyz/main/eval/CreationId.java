package compilerxyz.main.eval;

import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.util.Opt;

@BuiltinFull(uniqueId = 6610L)
public record CreationId(CompileId compileId, QExprId loc, long ordinal) {
    public String creationIdMangle() {
        var sb = new StringBuilder();
        sb.append(compileId.compileConfig().value())
                .append('_')
                .append(compileId.source().value())
                .append('_');
        locMangle(sb, loc);
        sb.append('_').append(ordinal);
        return sb.toString();
    }

    private static void locMangle(StringBuilder sb, QExprId at) {
        sb.append(at.source().value()).append('e');
        switch (at.expr()) {
            case Opt.Some<Long> expr -> sb.append(expr.value());
            case Opt.None<Long> expr -> sb.append('m');
        }
        switch (at.site()) {
            case Opt.Some<QExprId> site -> {
                sb.append('s');
                locMangle(sb, site.value());
            }
            case Opt.None<QExprId> site -> {}
        }
    }

    public static int creationIdCompare(CreationId a, CreationId b) {
        int c = Long.compare(
                a.compileId.compileConfig().value(), b.compileId.compileConfig().value());
        if (c != 0) return c;
        c = Long.compare(a.compileId.source().value(), b.compileId.source().value());
        if (c != 0) return c;
        c = locCompare(a.loc, b.loc);
        if (c != 0) return c;
        return Long.compare(a.ordinal, b.ordinal);
    }

    public static int locCompare(QExprId a, QExprId b) {
        int c = Long.compare(a.source().value(), b.source().value());
        if (c != 0) return c;
        c = optLongCompare(a.expr(), b.expr());
        if (c != 0) return c;
        return switch (a.site()) {
            case Opt.Some<QExprId> aSite ->
                switch (b.site()) {
                    case Opt.Some<QExprId> bSite -> locCompare(aSite.value(), bSite.value());
                    case Opt.None<QExprId> bSite -> 1;
                };
            case Opt.None<QExprId> aSite ->
                switch (b.site()) {
                    case Opt.Some<QExprId> bSite -> -1;
                    case Opt.None<QExprId> bSite -> 0;
                };
        };
    }

    private static int optLongCompare(Opt<Long> a, Opt<Long> b) {
        return switch (a) {
            case Opt.Some<Long> aVal ->
                switch (b) {
                    case Opt.Some<Long> bVal -> Long.compare(aVal.value(), bVal.value());
                    case Opt.None<Long> bVal -> 1;
                };
            case Opt.None<Long> aVal ->
                switch (b) {
                    case Opt.Some<Long> bVal -> -1;
                    case Opt.None<Long> bVal -> 0;
                };
        };
    }
}
