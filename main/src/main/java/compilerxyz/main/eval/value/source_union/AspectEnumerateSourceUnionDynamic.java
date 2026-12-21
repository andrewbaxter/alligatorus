package compilerxyz.main.eval.value.source_union;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.gen.AspectEnumerate;
import compilerxyz.prelude.util.Opt;

public record AspectEnumerateSourceUnionDynamic(TypeSourceUnionDynamic type) implements AspectEnumerate {
    @Override
    public Unique aspectEnumerateTypeId() {
        return type.identity;
    }

    @Override
    public Opt<QExprId> aspectEnumerateDefinition(ConstKey key) {
        for (var index : type.active) {
            var variant = type.variants.get(index);
            if (variant.tag.equals(key)) return variant.keyLiteral;
        }
        return Opt.none();
    }

    @Override
    public EResult<Artifact> aspectEnumerateMetadata(ExprContext xx, QExprId loc) {
        return type.metadataOf().typeMetadataExport(xx, loc);
    }
}
