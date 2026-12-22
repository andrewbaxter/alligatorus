package compilerxyz.main.eval;

import compilerxyz.main.safejson.SafeJsonSerializable;
import compilerxyz.prelude.util.Opt;

public record ArtifactTypeMetadataField(
        ConstKey key, ArtifactTypeMetadataTyped type, Opt<ArtifactExpr.ArtifactQExprId> definition)
        implements SafeJsonSerializable {}
