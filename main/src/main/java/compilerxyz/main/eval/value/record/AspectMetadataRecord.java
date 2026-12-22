package compilerxyz.main.eval.value.record;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.TypeMetadata;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.gen.AspectMetadata;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;

public record AspectMetadataRecord(Record type) implements AspectMetadata {
    @Override
    public Opt<Unique> aspectMetadataIdentity() {
        return Opt.none();
    }

    @Override
    public Opt<QExprId> aspectMetadataDefinition(ConstKey key) {
        return Opt.none();
    }

    @Override
    public Opt<Type> aspectMetadataDenotes() {
        return Opt.none();
    }

    @Override
    public EResult<Artifact> aspectMetadataArtifact(ExprContext xx, QExprId loc) {
        var fields = new TList<TypeMetadata.Field>(type.fields().size());
        for (var entry : type.fields()) {
            var fieldType = Record.recordFieldType(entry.getValue());
            fields.add(new TypeMetadata.Field(
                    entry.getKey(),
                    fieldType.typeDesc(),
                    Opt.some(new TypeMetadata.Nested.OfType(fieldType)),
                    Opt.none()));
        }
        return TypeMetadata.inline(new TypeMetadata.Content.TypeRecord(type.typeDesc(), fields))
                .typeMetadataExport(xx, loc);
    }
}
