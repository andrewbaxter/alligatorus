package compilerxyz.main.eval.value.source_record;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.safejson.SafeJsonSerializable;
import compilerxyz.prelude.util.TOrderedMap;

public record ArtifactSourceRecordConstValue(Artifact type, TOrderedMap<ConstKey, Artifact> fields)
        implements SafeJsonSerializable {}
