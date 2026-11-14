package compilerxyz.main.eval.value.array;

import compilerxyz.main.artifact.ArtifactExporter;
import compilerxyz.main.gen.AspectArtifact;

public record AspectArtifactArrayConst(ArtifactExporter exporter) implements AspectArtifact {
    @Override
    public ArtifactExporter aspectArtifactExporter() {
        return exporter;
    }
}
