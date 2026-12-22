package compilerxyz.main.eval.value.source_object;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.eval.ArtifactExpr;
import compilerxyz.main.eval.ArtifactExternal;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;

public record ArtifactDataDefSetMethod(
        ConstKey key,
        Artifact argType,
        Opt<Artifact> retType,
        Opt<Artifact> exceptionType,
        String jvmMethodName,
        TList<ArtifactExternal> capturedExternals,
        ArtifactExpr.ArtifactQExprId declaration,
        Opt<ArtifactExpr.ArtifactQExprId> keyLiteral,
        Artifact metadata) {}
