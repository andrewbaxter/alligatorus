package compilerxyz.main.eval.value.source_function;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.eval.ArtifactExternal;
import compilerxyz.main.eval.DefSetId;
import compilerxyz.main.eval.StatementSite;
import compilerxyz.main.safejson.SafeJsonSerializable;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;

public record ArtifactDataDefSetFunction(
        Artifact defSet,
        DefSetId defSetId,
        Opt<String> name,
        Artifact argType,
        Opt<Artifact> retType,
        Opt<Artifact> exceptionType,
        String jvmMethodName,
        Artifact compiledClass,
        TList<ArtifactExternal> capturedExternals,
        StatementSite body)
        implements SafeJsonSerializable {}
