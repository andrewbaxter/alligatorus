package compilerxyz.main.eval.value.composite;

import compilerxyz.main.artifact.ArtifactExporter;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.Type;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.Opt;

public record ValueCompositeDynamic(Type type, CompositeSource source) implements Value {
    public Type valueType() {
        return type;
    }

    @Override
    public Opt<ArtifactExporter> valueArtifactExporter(ExprContext xx) {
        return Opt.none();
    }

    @Override
    public Value valueUnderlying() {
        return this;
    }
}
