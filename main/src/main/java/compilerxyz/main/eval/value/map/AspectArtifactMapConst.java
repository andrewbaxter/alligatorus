package compilerxyz.main.eval.value.map;

import compilerxyz.main.artifact.ArtifactExporter;
import compilerxyz.main.gen.AspectArtifact;

public record AspectArtifactMapConst(ArtifactExporter exporter) implements AspectArtifact {
    @Override
    public ArtifactExporter aspectArtifactExporter() {
        return exporter;
    }
}
