package compilerxyz.main.eval.value.source_object;

import compilerxyz.main.artifact.ArtifactSupport;

public interface SourceObjectInstance {
    ArtifactSupport.ArtifactIdHolder sourceObjectInstanceArtifactId();

    void sourceObjectInstanceAdopt(Object underlying);
}
