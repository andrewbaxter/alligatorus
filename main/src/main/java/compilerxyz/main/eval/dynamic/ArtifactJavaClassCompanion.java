package compilerxyz.main.eval.dynamic;

import compilerxyz.main.eval.ArtifactExpr;
import compilerxyz.prelude.util.TList;

public record ArtifactJavaClassCompanion(
        String binaryName, byte[] bytecode, TList<ArtifactExpr.ArtifactQExprId> locs) {}
