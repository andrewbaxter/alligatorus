package compilerxyz.main.eval.value.composite;

import compilerxyz.main.artifact.ArtifactExporter;
import compilerxyz.main.gen.AspectArtifact;

public record AspectArtifactCompositeDynamic(TypeCompositeDynamic type) implements AspectArtifact {
    @Override
    public ArtifactExporter aspectArtifactExporter() {
        return new ArtifactExporterCompositeDynamic(type);
    }
}
