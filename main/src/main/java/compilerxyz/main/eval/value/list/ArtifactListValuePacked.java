package compilerxyz.main.eval.value.list;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.safejson.SafeJsonSerializable;

public record ArtifactListValuePacked(Artifact elementType, byte[] data) implements SafeJsonSerializable {}
