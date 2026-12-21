package compilerxyz.main.eval.value.source_interface;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.gen.AspectEnumerate;
import compilerxyz.prelude.util.Opt;

public record AspectEnumerateSourceInterfaceDynamic(InterfaceCell cell) implements AspectEnumerate {
    @Override
    public Unique aspectEnumerateTypeId() {
        return cell.identity;
    }

    @Override
    public Opt<QExprId> aspectEnumerateDefinition(ConstKey key) {
        return cell.methodKeyLiteral(key);
    }

    @Override
    public EResult<Artifact> aspectEnumerateMetadata(ExprContext xx, QExprId loc) {
        return cell.metadataOf().typeMetadataExport(xx, loc);
    }
}
