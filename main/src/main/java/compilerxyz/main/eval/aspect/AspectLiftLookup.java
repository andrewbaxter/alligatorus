package compilerxyz.main.eval.aspect;

import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.gen.AspectLift;
import compilerxyz.main.gen.GenAspectLift;
import java.util.function.BooleanSupplier;

public final class AspectLiftLookup {
    private AspectLiftLookup() {}

    public static EResult<AspectLift> get(ExprContext xx, QExprId loc, Type type) {
        var maybe = GenAspectLift.getMaybe(xx, type);
        if (maybe.optIsSome()) return EResult.ok(maybe.optUnwrap());
        return EResult.err(loc, "Type " + type.typeDesc() + " does not implement AspectLift");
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
