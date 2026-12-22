package compilerxyz.main.eval.value.source_union;

import compilerxyz.main.artifact.ArtifactSupport.ArtifactIdHolder;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.prelude.util.Opt;

public final class SourceUnionVariant {
    public final ConstKey tag;
    public final Type type;
    public final Opt<QExprId> keyLiteral;
    public final ArtifactIdHolder newArtifactIdCell = new ArtifactIdHolder();

    public SourceUnionVariant(ConstKey tag, Type type, Opt<QExprId> keyLiteral) {
        this.tag = tag;
        this.type = type;
        this.keyLiteral = keyLiteral;
    }
}
