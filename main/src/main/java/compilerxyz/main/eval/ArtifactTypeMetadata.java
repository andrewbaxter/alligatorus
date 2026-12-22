package compilerxyz.main.eval;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.safejson.SafeJsonSerializable;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;

public sealed interface ArtifactTypeMetadata extends SafeJsonSerializable {
    record Typed(String display, Opt<Unique> typeId, Opt<Artifact> metadata) {}

    record Field(ConstKey key, Typed type, Opt<ArtifactExpr.ArtifactQExprId> definition) {}

    record TypeObject(String display, TList<Field> fields, TList<Field> methods, TList<Unique> interfaces)
            implements ArtifactTypeMetadata {}

    record TypeRecord(String display, TList<Field> fields) implements ArtifactTypeMetadata {}

    record TypeUnion(String display, TList<Field> variants) implements ArtifactTypeMetadata {}

    record TypeInterface(String display, TList<Field> methods) implements ArtifactTypeMetadata {}

    record TypeFunction(String display, Opt<Typed> param, Opt<Typed> ret) implements ArtifactTypeMetadata {}
}
