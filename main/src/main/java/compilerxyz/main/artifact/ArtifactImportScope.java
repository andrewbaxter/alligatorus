package compilerxyz.main.artifact;

import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.util.TOrderedMap;

@BuiltinFull(uniqueId = 6552L, lift = false)
public final class ArtifactImportScope {
    final TOrderedMap<ArtifactIdSource, Object> imported = new TOrderedMap<>();

    int depth = 0;
}
