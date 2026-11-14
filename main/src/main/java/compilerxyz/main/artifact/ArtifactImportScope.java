package compilerxyz.main.artifact;

import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.util.TOrderedMap;
import java.util.IdentityHashMap;

@BuiltinFull(uniqueId = 6552L, lift = false)
public final class ArtifactImportScope {
    final TOrderedMap<ArtifactIdSource, Object> imported = new TOrderedMap<>();

    final IdentityHashMap<Object, ArtifactIdSource> dataIds = new IdentityHashMap<>();

    int depth = 0;
}
