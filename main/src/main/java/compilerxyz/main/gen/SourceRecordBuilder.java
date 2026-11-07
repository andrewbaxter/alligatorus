package compilerxyz.main.gen;

import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.DefinitionSet;
import compilerxyz.main.eval.EvalContext;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.eval.value.source_record.TypeSourceRecordDynamic;
import compilerxyz.prelude.annotations.BuiltinEvalContext;
import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TOrderedMap;

@BuiltinFull(uniqueId = 6564L)
public final class SourceRecordBuilder {
    private final TypeSourceRecordDynamic record;
    private final DefinitionSet set;

    public final Type type;

    public SourceRecordBuilder(TypeSourceRecordDynamic record, DefinitionSet set) {
        this.record = record;
        this.set = set;
        this.type = record;
    }

    @BuiltinEvalContext
    public void impl(EvalContext vx, Type fields) {
        if (this.set.finished) {
            throw new IllegalStateException("Cannot give a record's fields after its definition set is finished");
        }
        if (this.record.composite.optIsSome()) {
            throw new IllegalStateException("Record '" + this.record.name + "' already has its fields");
        }
        var xx = DefinitionSetBuilder.builderContext(vx);
        var recordAspect = GenAspectRecord.getMaybe(xx, fields);
        if (recordAspect.optIsNone()) {
            throw new IllegalStateException(
                    "Record '" + this.record.name + "': fields must be a record of types, got " + fields.typeDesc());
        }
        var types = new TOrderedMap<ConstKey, Type>();
        for (var entry : recordAspect.optUnwrap().aspectRecordFieldTypes().entrySet()) {
            types.put(entry.getKey(), TypeForms.registerForm(xx, entry.getValue()));
        }
        this.record.composite = Opt.some(TypeSourceRecordDynamic.compositeOfFields(types));
    }
}
