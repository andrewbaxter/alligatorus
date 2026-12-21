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
            case Opt.Some<Long> opt -> sb.append(opt.value());
            case Opt.None<Long> opt -> sb.append('m');
        }
        switch (at.site()) {
            case Opt.Some<QExprId> opt -> {
                sb.append('s');
                locMangle(sb, opt.value());
            }
            case Opt.None<QExprId> opt -> {}
        }
    }

    public static int locCompare(QExprId a, QExprId b) {
        int c = Long.compare(a.source().value(), b.source().value());
        if (c != 0) return c;
        c = switch (a.expr()) {
            case Opt.Some<Long> opt ->
                switch (b.expr()) {
                    case Opt.Some<Long> optB -> Long.compare(opt.value(), optB.value());
                    case Opt.None<Long> optB -> 1;
                };
            case Opt.None<Long> opt ->
                switch (b.expr()) {
                    case Opt.Some<Long> optB -> -1;
                    case Opt.None<Long> optB -> 0;
                };
        };
        if (c != 0) return c;
        return switch (a.site()) {
            case Opt.Some<QExprId> opt ->
                switch (b.site()) {
                    case Opt.Some<QExprId> optB -> locCompare(opt.value(), optB.value());
                    case Opt.None<QExprId> optB -> 1;
                };
            case Opt.None<QExprId> opt ->
                switch (b.site()) {
                    case Opt.Some<QExprId> optB -> -1;
                    case Opt.None<QExprId> optB -> 0;
                };
        };
    }
}
