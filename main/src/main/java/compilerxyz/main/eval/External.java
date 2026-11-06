package compilerxyz.main.eval;

import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JvmSort;
import compilerxyz.main.eval.dynamic.StageLiftCell;
import compilerxyz.main.eval.expr.StagedExprCell;

public record External(ExternalHost host) {

    public Object externalHostValue() {
        return switch (host) {
            case ExternalHost.Staged s -> s.cell();
            case ExternalHost.Lift l -> l.cell();
            case ExternalHost.Graft g -> g.cv();
            case ExternalHost.HostType t -> t.type();
            case ExternalHost.HostValue v -> v.value();
            case ExternalHost.Id i -> i.unique();
            case ExternalHost.Loc l -> l.loc();
            case ExternalHost.Data d -> d.data();
        };
    }

    public JavaDataDescriptor externalDescriptor(ExprContext xx, Type entryType) {
        return switch (host) {
            case ExternalHost.Staged s -> JavaDataDescriptor.fromClass(StagedExprCell.class);
            case ExternalHost.Lift l -> JavaDataDescriptor.fromClass(StageLiftCell.class);
            case ExternalHost.Graft g -> JavaDataDescriptor.fromClass(CodeValue.class);
            case ExternalHost.Id i -> JavaDataDescriptor.fromClass(Unique.class);
            case ExternalHost.Loc l -> JavaDataDescriptor.fromClass(QExprId.class);
            case ExternalHost.HostType t -> JvmSort.descriptor(xx, entryType);
            case ExternalHost.HostValue v -> JvmSort.descriptor(xx, entryType);
            case ExternalHost.Data d -> JvmSort.descriptor(xx, entryType);
        };
    }
}
