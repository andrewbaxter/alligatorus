package compilerxyz.main.eval.dynamic;

import compilerxyz.main.safejson.SafeJsonSerializable;

public record ArtifactDataDefSetFunctionsClass(String binaryName, ArtifactJavaClassCompiled compiled)
        implements SafeJsonSerializable {}
