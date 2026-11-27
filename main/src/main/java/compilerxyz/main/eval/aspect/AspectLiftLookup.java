package compilerxyz.main.eval.aspect;

import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.gen.AspectLift;
import compilerxyz.main.gen.GenAspectLift;
import compilerxyz.prelude.util.Opt;
import java.util.function.BooleanSupplier;

public final class AspectLiftLookup {
    private AspectLiftLookup() {}

    public static EResult<AspectLift> get(ExprContext xx, QExprId loc, Type type) {
        var scope = xx.vx.ix.aspectLiftScope;
        scope.culprit = Opt.none();
        var maybe = GenAspectLift.getMaybe(xx, type);
        var culprit = scope.culprit;
        scope.culprit = Opt.none();
        if (maybe.optIsSome()) return EResult.ok(maybe.optUnwrap());
        return switch (culprit) {
            case Opt.Some<Type> opt ->
                EResult.err(
                        loc,
                        "Type " + opt.value().typeDesc() + " does not implement AspectLift (lifting a value of type "
                                + type.typeDesc() + ")");
            case Opt.None<Type> opt -> EResult.err(loc, "Type " + type.typeDesc() + " does not implement AspectLift");
        };
    }

    public static Opt<AspectLift> component(ExprContext xx, Type component) {
        var scope = xx.vx.ix.aspectLiftScope;
        var outer = scope.culprit;
        scope.culprit = Opt.none();
        var lift = GenAspectLift.getMaybe(xx, component);
        if (lift.optIsSome()) {
            scope.culprit = outer;
        } else if (scope.culprit.optIsNone()) {
            scope.culprit = Opt.some(component);
        }
        return lift;
    }

    public static boolean nominalLiftable(ExprContext xx, Unique identity, BooleanSupplier components) {
        var inProgress = xx.vx.ix.aspectLiftScope.inProgress;
        if (inProgress.contains(identity)) return true;
        inProgress.add(identity);
        try {
            return components.getAsBoolean();
        } finally {
            inProgress.removeLast();
        }
    }
}
