package compilerxyz.main.eval.value.source_object;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.eval.ArtifactExpr;
import compilerxyz.prelude.util.TList;

public record ArtifactDataDefSetInterfaceImpl(
        Artifact iface,
        TList<ArtifactDataDefSetInterfaceMethodImpl> methodImpls,
        ArtifactExpr.ArtifactQExprId declaration) {}
