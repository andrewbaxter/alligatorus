package compilerxyz.main.eval.value.composite;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.safejson.SafeJsonSerializable;
import compilerxyz.prelude.util.TOrderedMap;

public record ArtifactCompositeData(Artifact type, TOrderedMap<ConstKey, Artifact> slots)
        implements SafeJsonSerializable {}
