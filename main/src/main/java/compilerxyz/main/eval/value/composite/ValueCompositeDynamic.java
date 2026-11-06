package compilerxyz.main.eval.value.composite;

import compilerxyz.main.artifact.ArtifactExporter;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.Type;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.IOrderedMap;
import compilerxyz.prelude.util.Opt;

public record ValueCompositeDynamic(TypeCompositeDynamic type, IOrderedMap<ConstKey, EResult<CodeValue>> parts)
        implements Value {
    public Type valueType() {
        return type;
    }

    @Override
    public Opt<ArtifactExporter> valueArtifactExporter(ExprContext xx) {
        return Opt.none();
    }
}
