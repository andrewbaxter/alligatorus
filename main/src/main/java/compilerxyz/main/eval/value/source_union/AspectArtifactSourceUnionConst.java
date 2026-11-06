package compilerxyz.main.eval.value.source_union;

import compilerxyz.main.artifact.ArtifactExporter;
import compilerxyz.main.gen.AspectArtifact;

public record AspectArtifactSourceUnionConst(TypeSourceUnionConst type) implements AspectArtifact {
    @Override
    public ArtifactExporter aspectArtifactExporter() {
        return new ArtifactExporterSourceUnionConst(type);
    }
}
