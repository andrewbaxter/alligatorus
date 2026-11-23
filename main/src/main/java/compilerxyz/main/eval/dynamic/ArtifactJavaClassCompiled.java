package compilerxyz.main.eval.dynamic;

import compilerxyz.main.eval.ArtifactExpr;
import compilerxyz.main.eval.QExprId;
import compilerxyz.prelude.util.IList;
import compilerxyz.prelude.util.TList;

public record ArtifactJavaClassCompiled(
        byte[] bytecode, TList<ArtifactExpr.ArtifactQExprId> locs, TList<ArtifactJavaClassCompanion> companions) {
    private static TList<ArtifactExpr.ArtifactQExprId> exportLocs(IList<QExprId> locs) {
        var out = new TList<ArtifactExpr.ArtifactQExprId>(locs.size());
        for (var loc : locs) {
            out.add(ArtifactExpr.ArtifactQExprId.fromQExprId(loc));
        }
        return out;
    }

    private static IList<QExprId> importLocs(TList<ArtifactExpr.ArtifactQExprId> locs) {
        var out = new TList<QExprId>(locs.size());
        for (var loc : locs) {
            out.add(loc.toQExprId());
        }
        return IList.from(out);
    }

    public static ArtifactJavaClassCompiled fromCompiled(JavaClassCompiled compiled) {
        var companions =
                new TList<ArtifactJavaClassCompanion>(compiled.companions().size());
        for (var companion : compiled.companions()) {
            companions.add(new ArtifactJavaClassCompanion(
                    companion.binaryName(), companion.bytecode(), exportLocs(companion.locs())));
        }
        return new ArtifactJavaClassCompiled(compiled.bytecode(), exportLocs(compiled.locs()), companions);
    }

    public static TList<ArtifactJavaClassCompiled> fromCompiledList(TList<JavaClassCompiled> compiled) {
        var out = new TList<ArtifactJavaClassCompiled>(compiled.size());
        for (var klass : compiled) out.add(fromCompiled(klass));
        return out;
    }

    public static TList<JavaClassCompiled> toCompiledList(TList<ArtifactJavaClassCompiled> artifacts) {
        var out = new TList<JavaClassCompiled>(artifacts.size());
        for (var artifact : artifacts) out.add(artifact.toCompiled());
        return out;
    }

    public JavaClassCompiled toCompiled() {
        var out = new TList<JavaClassCompanion>(companions.size());
        for (var companion : companions) {
            out.add(new JavaClassCompanion(companion.binaryName(), companion.bytecode(), importLocs(companion.locs())));
        }
        return new JavaClassCompiled(bytecode, importLocs(locs), IList.from(out));
    }
}
