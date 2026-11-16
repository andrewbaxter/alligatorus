package compilerxyz.main.eval.value.map;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.safejson.SafeJsonSerializable;

public record ArtifactMapValuePacked(Artifact keyType, Artifact valueType, byte[] keys, byte[] values)
        implements SafeJsonSerializable {}
