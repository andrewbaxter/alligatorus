package compilerxyz.main.eval.value.source_record;

import compilerxyz.main.artifact.ArtifactExporter;
import compilerxyz.main.eval.value.composite.ArtifactExporterCompositeDynamic;
import compilerxyz.main.eval.value.composite.TypeCompositeDynamic;
import compilerxyz.main.gen.AspectArtifact;

public record AspectArtifactSourceRecordConst(TypeCompositeDynamic composite) implements AspectArtifact {
    @Override
    public ArtifactExporter aspectArtifactExporter() {
        return new ArtifactExporterCompositeDynamic(composite);
    }
}
