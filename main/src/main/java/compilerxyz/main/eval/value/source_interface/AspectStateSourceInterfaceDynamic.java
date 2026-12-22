package compilerxyz.main.eval.value.source_interface;

import compilerxyz.main.eval.Unique;
import compilerxyz.main.gen.AspectState;

public record AspectStateSourceInterfaceDynamic(InterfaceCell cell) implements AspectState {
    @Override
    public Unique aspectStateId() {
        return cell.stateId();
    }
}
