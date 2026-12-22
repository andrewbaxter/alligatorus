package compilerxyz.main.eval.value.source_record;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.safejson.SafeJsonSerializable;
import compilerxyz.prelude.util.TOrderedMap;

public record ArtifactDataSourceRecord(
        Artifact defSet,
        Unique identity,
        Unique state,
        Artifact metadata,
        String name,
        TOrderedMap<ConstKey, Artifact> fields)
        implements SafeJsonSerializable {}
