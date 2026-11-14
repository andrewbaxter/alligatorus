package compilerxyz.main.eval.value.list;

import compilerxyz.main.artifact.ArtifactExporter;
import compilerxyz.main.gen.AspectArtifact;

public record AspectArtifactListConst(ArtifactExporter exporter) implements AspectArtifact {
    @Override
    public ArtifactExporter aspectArtifactExporter() {
        return exporter;
    }
}
