package compilerxyz.main.eval.value.source_union;

import compilerxyz.main.eval.Unique;
import compilerxyz.main.gen.AspectState;

public record AspectStateSourceUnionDynamic(TypeSourceUnionDynamic type) implements AspectState {
    @Override
    public Unique aspectStateId() {
        return type.state;
    }
}
