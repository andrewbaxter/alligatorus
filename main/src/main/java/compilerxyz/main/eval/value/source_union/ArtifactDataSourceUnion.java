package compilerxyz.main.eval.value.source_union;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.eval.DefSetId;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.eval.dynamic.ArtifactJavaClassCompiled;
import compilerxyz.main.safejson.SafeJsonSerializable;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;

public record ArtifactDataSourceUnion(
        Artifact defSet,
        DefSetId defSetId,
        Unique identity,
        Unique state,
        Artifact metadata,
        TList<ArtifactDataSourceUnionVariant> variants,
        String baseBinaryName,
        Opt<ArtifactJavaClassCompiled> compiledBase,
        Opt<TList<ArtifactJavaClassCompiled>> compiledVariants,
        Opt<ArtifactJavaClassCompiled> compiledConstructor)
        implements SafeJsonSerializable {}
