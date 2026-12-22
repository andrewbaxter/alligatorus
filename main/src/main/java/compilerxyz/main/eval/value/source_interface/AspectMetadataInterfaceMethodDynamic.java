package compilerxyz.main.eval.value.source_interface;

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

public record AspectMetadataInterfaceMethodDynamic(TypeInterfaceMethodDynamic type) implements AspectMetadata {
    @Override
    public Opt<Unique> aspectMetadataIdentity() {
        return Opt.none();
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
                new TypeMetadata.Share.Cell(type.method().metadataIdCell),
                type.typeDesc(),
                Opt.some(type.method().argType),
                type.method().retType);
    }
}
