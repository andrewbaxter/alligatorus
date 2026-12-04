package compilerxyz.main.eval.value.source_union;

import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.gen.AspectLift;
import compilerxyz.main.gen.AspectUnionConst;
import compilerxyz.main.gen.GenAspectLift;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.MustCast;

public record AspectUnionConstSourceUnionConst(TypeSourceUnionConst type) implements AspectUnionConst {

    private static SourceUnionInstance instance(Value value) {
        return MustCast.mustCast(
                SourceUnionInstance.class,
                MustCast.mustCast(ValueObjectConst.class, value).data());
    }

    @Override
    public int aspectUnionConstVariant(ExprContext xx, Value value) {
        return instance(value).sourceUnionInstanceVariantIndex();
    }

    @Override
    public EResult<Value> aspectUnionConstPayload(ExprContext xx, QExprId loc, Value value) {
        var instance = instance(value);
        var variantType = type.union.variants.get(instance.sourceUnionInstanceVariantIndex()).type;
        return switch (GenAspectLift.get(xx, loc, TypeForms.registerForm(xx, variantType))) {
            case EResult.Ok<AspectLift> result ->
                result.value().aspectLiftLift(xx, loc, instance.sourceUnionInstancePayload());
            case EResult.Failed<AspectLift> result -> result.failedReerr();
        };
    }
}
