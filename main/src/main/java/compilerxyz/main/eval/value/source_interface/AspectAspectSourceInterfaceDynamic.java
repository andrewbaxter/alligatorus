package compilerxyz.main.eval.value.source_interface;

import compilerxyz.main.eval.Unique;
import compilerxyz.main.gen.AspectAspect;

public record AspectAspectSourceInterfaceDynamic(TypeSourceInterfaceDynamic type) implements AspectAspect {

    @Override
    public Unique aspectAspectGetUnique(InterfaceCell value) {
        return type.typeAspectId();
    }

    @Override
    public InterfaceCell aspectAspectGetIfaceCell(InterfaceCell value) {
        return type.cell();
    }

    @Override
    public Unique aspectAspectId() {
        return type.typeAspectId();
    }
}
