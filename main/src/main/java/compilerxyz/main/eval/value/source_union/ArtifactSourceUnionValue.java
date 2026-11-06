package compilerxyz.main.eval.value.source_union;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.safejson.SafeJsonSerializable;

public record ArtifactSourceUnionValue(Artifact union, int variantIndex, Artifact payload)
        implements SafeJsonSerializable {}
