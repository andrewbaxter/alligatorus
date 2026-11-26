package compilerxyz.main.eval.value.source_record;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.safejson.SafeJsonSerializable;

public record ArtifactSourceRecordConstType(Artifact record) implements SafeJsonSerializable {}
