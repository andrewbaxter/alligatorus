package compilerxyz.main.eval.value.array;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.safejson.SafeJsonSerializable;

public record ArtifactArrayValuePacked(Artifact elementType, byte[] data) implements SafeJsonSerializable {}
