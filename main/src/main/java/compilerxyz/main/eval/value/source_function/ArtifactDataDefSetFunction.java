package compilerxyz.main.eval.value.source_function;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.eval.ArtifactExpr;
import compilerxyz.main.eval.ArtifactExternal;
import compilerxyz.main.eval.DefSetId;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.safejson.SafeJsonSerializable;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;

public record ArtifactDataDefSetFunction(
        Artifact defSet,
        DefSetId defSetId,
        Opt<String> name,
        Unique identity,
        Artifact argType,
        Opt<Artifact> retType,
        Opt<Artifact> exceptionType,
        String jvmMethodName,
        Artifact compiledClass,
        TList<ArtifactExternal> capturedExternals,
        ArtifactExpr.ArtifactQExprId declaration,
        Artifact metadata)
        implements SafeJsonSerializable {}
