package compilerxyz.main.eval.value.source_function;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.TypeMetadata;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.gen.AspectMetadata;
import compilerxyz.prelude.util.Opt;

public record AspectMetadataSourceFunctionConst(TypeSourceFunctionConst type) implements AspectMetadata {
    @Override
    public Opt<Unique> aspectMetadataIdentity() {
        return Opt.some(type.data().identity);
    }

    @Override
    public Opt<QExprId> aspectMetadataDefinition(ConstKey key) {
        return Opt.none();
    }

    @Override
    public Opt<Type> aspectMetadataDenotes() {
        return Opt.none();
    }

    @Override
    public EResult<Artifact> aspectMetadataArtifact(ExprContext xx, QExprId loc) {
        return TypeMetadata.exportFunction(
                xx,
                loc,
                new TypeMetadata.Share.Cell(type.data().metadataIdCell),
                type.typeDesc(),
                type.data().argType,
                type.data().retType);
    }
}
