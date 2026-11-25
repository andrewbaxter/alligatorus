package compilerxyz.main.eval.aspect;

import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.gen.AspectLift;
import compilerxyz.main.gen.GenAspectLift;
import compilerxyz.main.gen.GenAspectRecord;
import compilerxyz.main.gen.GenAspectUnion;
import compilerxyz.prelude.util.Opt;

public final class AspectLiftLookup {
    private AspectLiftLookup() {}

    public static EResult<AspectLift> get(ExprContext xx, QExprId loc, Type type) {
        var maybe = GenAspectLift.getMaybe(xx, type);
        if (maybe.optIsSome()) return EResult.ok(maybe.optUnwrap());
        return switch (innerCulprit(xx, type)) {
            case Opt.Some<Type> inner ->
                EResult.err(
                        loc,
                        "Type " + inner.value().typeDesc() + " does not implement AspectLift (lifting a value of type "
                                + type.typeDesc() + ")");
            case Opt.None<Type> none -> EResult.err(loc, "Type " + type.typeDesc() + " does not implement AspectLift");
        };
    }

    private static Opt<Type> innerCulprit(ExprContext xx, Type type) {
        var record = GenAspectRecord.getMaybe(xx, type);
        if (record.optIsSome()) {
            for (var fieldType : record.optUnwrap().aspectRecordFieldTypes().values()) {
                var inner = TypeForms.registerForm(xx, fieldType);
                if (GenAspectLift.getMaybe(xx, inner).optIsNone()) return Opt.some(deepest(xx, inner));
            }
        }
        var union = GenAspectUnion.getMaybe(xx, type);
        if (union.optIsSome()) {
            for (var variant : union.optUnwrap().aspectUnionVariants()) {
                var inner = TypeForms.registerForm(xx, variant.type());
                if (GenAspectLift.getMaybe(xx, inner).optIsNone()) return Opt.some(deepest(xx, inner));
            }
        }
        return Opt.none();
    }

    private static Type deepest(ExprContext xx, Type type) {
        return innerCulprit(xx, type).optUnwrapOr(type);
    }
}
