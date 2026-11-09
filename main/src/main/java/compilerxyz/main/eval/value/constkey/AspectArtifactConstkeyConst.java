package compilerxyz.main.eval.value.constkey;

import compilerxyz.main.artifact.ArtifactExporter;
import compilerxyz.main.artifact.ExporterRoot;
import compilerxyz.main.gen.AspectArtifact;

public final class AspectArtifactConstkeyConst implements AspectArtifact {
    public static final AspectArtifactConstkeyConst INSTANCE = new AspectArtifactConstkeyConst();

    private AspectArtifactConstkeyConst() {}

    @Override
    public ArtifactExporter aspectArtifactExporter() {
        return ExporterRoot.CONSTKEY_CONST;
    }
}
