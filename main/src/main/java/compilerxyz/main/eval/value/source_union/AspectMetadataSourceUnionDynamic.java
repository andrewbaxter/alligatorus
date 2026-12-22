package compilerxyz.main.eval.value.source_union;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.gen.AspectMetadata;
import compilerxyz.prelude.util.Opt;

public record AspectMetadataSourceUnionDynamic(TypeSourceUnionDynamic type) implements AspectMetadata {
    @Override
    public Opt<Unique> aspectMetadataIdentity() {
        return Opt.some(type.identity);
    }

    @Override
    public Opt<QExprId> aspectMetadataDefinition(ConstKey key) {
        for (var index : type.active) {
            var variant = type.variants.get(index);
            if (variant.tag.equals(key)) return variant.keyLiteral;
        }
        return Opt.none();
    }

    @Override
    public Opt<Type> aspectMetadataDenotes() {
        return Opt.none();
    }

    @Override
    public EResult<Artifact> aspectMetadataArtifact(ExprContext xx, QExprId loc) {
        return type.metadataOf().typeMetadataExport(xx, loc);
    }
}
