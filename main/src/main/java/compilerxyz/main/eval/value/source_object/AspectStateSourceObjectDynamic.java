package compilerxyz.main.eval.value.source_object;

import compilerxyz.main.eval.Unique;
import compilerxyz.main.gen.AspectState;

public record AspectStateSourceObjectDynamic(TypeSourceObjectDynamic type) implements AspectState {
    @Override
    public Unique aspectStateId() {
        return type.state;
    }
}
