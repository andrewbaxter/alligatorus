package compilerxyz.main.eval;

import compilerxyz.main.eval.dynamic.StageLiftCell;
import compilerxyz.main.eval.expr.StagedExprCell;
import compilerxyz.main.gen.Value;

public sealed interface ExternalHost {
    record Staged(StagedExprCell cell) implements ExternalHost {}

    record Lift(StageLiftCell cell) implements ExternalHost {}

    record Graft(QExprId loc, Value value) implements ExternalHost {}

    record HostType(Type type) implements ExternalHost {}

    record HostValue(Value value) implements ExternalHost {}

    record Id(Unique unique) implements ExternalHost {}

    record Loc(QExprId loc) implements ExternalHost {}

    record Data(Object data) implements ExternalHost {}
}
