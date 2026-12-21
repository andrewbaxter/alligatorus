package compilerxyz.main.eval.value.source_object;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.gen.AspectEnumerate;
import compilerxyz.prelude.util.Opt;

public record AspectEnumerateSourceObjectDynamic(TypeSourceObjectDynamic type) implements AspectEnumerate {
    @Override
    public Unique aspectEnumerateTypeId() {
        return type.identity;
    }

    @Override
    public Opt<QExprId> aspectEnumerateDefinition(ConstKey key) {
        for (var method : type.methods) {
            if (method.key.equals(key)) return method.keyLiteral;
        }
        return Opt.none();
    }

    @Override
    public EResult<Artifact> aspectEnumerateMetadata(ExprContext xx, QExprId loc) {
        return type.metadataOf().typeMetadataExport(xx, loc);
    }
}
