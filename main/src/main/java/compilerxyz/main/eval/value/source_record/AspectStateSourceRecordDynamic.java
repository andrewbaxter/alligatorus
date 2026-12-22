package compilerxyz.main.eval.value.source_record;

import compilerxyz.main.eval.Unique;
import compilerxyz.main.gen.AspectState;

public record AspectStateSourceRecordDynamic(TypeSourceRecordDynamic type) implements AspectState {
    @Override
    public Unique aspectStateId() {
        return type.state;
    }
}
