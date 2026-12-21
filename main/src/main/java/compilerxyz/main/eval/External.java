package compilerxyz.main.eval;

import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JvmSort;
import compilerxyz.main.eval.dynamic.StageLiftCell;
import compilerxyz.main.eval.expr.StagedExprCell;
import compilerxyz.prelude.util.Opt;

public record External(ExternalHost host) {

    public Object externalHostValue() {
        return switch (host) {
            case ExternalHost.Staged externalHost -> externalHost.cell();
            case ExternalHost.Lift externalHost -> externalHost.cell();
            case ExternalHost.Graft externalHost ->
                new CodeValue(Code.none(externalHost.loc()), EvalOutcome.ofValue(externalHost.value()));
            case ExternalHost.HostType externalHost -> externalHost.type();
            case ExternalHost.HostValue externalHost -> externalHost.value();
            case ExternalHost.Id externalHost -> externalHost.unique();
            case ExternalHost.Loc externalHost -> externalHost.loc();
            case ExternalHost.Origin externalHost -> externalHost.origin();
            case ExternalHost.Data externalHost -> externalHost.data();
        };
    }

    public JavaDataDescriptor externalDescriptor(ExprContext xx, Type entryType) {
        return switch (host) {
            case ExternalHost.Staged externalHost -> JavaDataDescriptor.fromClass(StagedExprCell.class);
            case ExternalHost.Lift externalHost -> JavaDataDescriptor.fromClass(StageLiftCell.class);
            case ExternalHost.Graft externalHost -> JavaDataDescriptor.fromClass(CodeValue.class);
            case ExternalHost.Id externalHost -> JavaDataDescriptor.fromClass(Unique.class);
            case ExternalHost.Loc externalHost -> JavaDataDescriptor.fromClass(QExprId.class);
            case ExternalHost.Origin externalHost -> JavaDataDescriptor.fromClass(Opt.class);
            case ExternalHost.HostType externalHost -> JvmSort.descriptor(xx, entryType);
            case ExternalHost.HostValue externalHost -> JvmSort.descriptor(xx, entryType);
            case ExternalHost.Data externalHost -> JvmSort.descriptor(xx, entryType);
        };
    }
}
