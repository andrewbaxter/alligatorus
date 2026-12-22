package compilerxyz.main.eval.value.source_interface;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.gen.AspectMetadata;
import compilerxyz.prelude.util.Opt;

public record AspectMetadataSourceInterfaceDynamic(InterfaceCell cell) implements AspectMetadata {
    @Override
    public Opt<Unique> aspectMetadataIdentity() {
        return Opt.some(cell.identity);
    }

    @Override
    public Opt<QExprId> aspectMetadataDefinition(ConstKey key) {
        return cell.methodKeyLiteral(key);
    }

    @Override
    public Opt<Type> aspectMetadataDenotes() {
        return Opt.none();
    }

    @Override
    public EResult<Artifact> aspectMetadataArtifact(ExprContext xx, QExprId loc) {
        return cell.metadataOf().typeMetadataExport(xx, loc);
    }
}
