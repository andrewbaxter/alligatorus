package compilerxyz.main.eval.value.list;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.ArtifactIdSource;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;

public record ArtifactListValue(
        Artifact elementType,
        Opt<Artifact> exporter,
        TList<JsonValue> datas,
        TList<ArtifactIdSource> refs,
        TList<Long> refAt) {}
