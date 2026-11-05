package compilerxyz.main.eval;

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

    public Class<?> externalHostClass() {
        return switch (host) {
            case ExternalHost.Staged s -> StagedExprCell.class;
            case ExternalHost.Lift l -> StageLiftCell.class;
            case ExternalHost.Graft g -> CodeValue.class;
            case ExternalHost.HostType t -> t.hostClass();
            case ExternalHost.HostValue v -> v.hostClass();
            case ExternalHost.Id i -> Unique.class;
            case ExternalHost.Loc l -> QExprId.class;
            case ExternalHost.Data d -> d.hostClass();
        };
    }
}
