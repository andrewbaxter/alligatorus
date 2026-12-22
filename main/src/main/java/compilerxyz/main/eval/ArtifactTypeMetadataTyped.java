package compilerxyz.main.eval;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.safejson.SafeJsonSerializable;
import compilerxyz.prelude.util.Opt;

public record ArtifactTypeMetadataTyped(String display, Opt<Unique> identity, Opt<Artifact> metadata, Opt<String> path)
        implements SafeJsonSerializable {}
