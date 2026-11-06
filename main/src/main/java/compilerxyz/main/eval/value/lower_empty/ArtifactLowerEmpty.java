package compilerxyz.main.eval.value.lower_empty;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.safejson.SafeJsonSerializable;

public record ArtifactLowerEmpty(Artifact type) implements SafeJsonSerializable {}
