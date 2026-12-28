package compilerxyz.main.eval;

import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.gen.Target;
import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import compilerxyz.prelude.util.TMapIdentity;

@BuiltinFull(uniqueId = 6025L)
public final class EvalContext {

    public final CompileImportContext ix;

    final Opt<StatementSite> body;

    private final Counter dropStateCounter = new Counter();

    private final Counter emissionCounter = new Counter();

    final TList<LogEntry> logs = new TList<>();

    final TMapIdentity<Target, TMap<ScopeChains.ScopeChainKey, ScopeChains.ScopeChainBuilt>> scopeChains =
            new TMapIdentity<>();

    public EvalContext(CompileImportContext ix, Opt<StatementSite> body) {
        this.ix = ix;
        this.body = body;
    }

    public static EvalContext evalContextSibling(EvalContext vx) {
        return new EvalContext(vx.ix, vx.body);
    }

    public long nextDropState() {
        return dropStateCounter.next();
    }

    public long nextEmission() {
        return emissionCounter.next();
    }

    public void log(String message) {
        logs.add(new LogEntry(System.currentTimeMillis(), message));
    }

    public record ExternalEntry(BindingId key, Type type, External external, JavaDataDescriptor descriptor) {
        public static ExternalEntry of(ExprContext xx, BindingId key, Type type, External external) {
            return new ExternalEntry(key, type, external, external.externalDescriptor(xx, type));
        }
    }
}
