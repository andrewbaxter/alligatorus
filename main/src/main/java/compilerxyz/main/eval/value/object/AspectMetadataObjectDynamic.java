package compilerxyz.main.eval.value.object;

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

public record AspectMetadataObjectDynamic(TypeObjectDynamic type) implements AspectMetadata {
    @Override
    public Opt<Unique> aspectMetadataIdentity() {
        return Opt.some(type.identity());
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
        return new TypeMetadata(new TypeMetadata.Share.Host(type), Opt.some(type.metadataContent()))
                .typeMetadataExport(xx, loc);
    }
}
