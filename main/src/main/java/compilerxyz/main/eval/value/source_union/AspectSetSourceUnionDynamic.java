package compilerxyz.main.eval.value.source_union;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.value.ValueDynamic;
import compilerxyz.main.eval.value.ValueDynamicSource;
import compilerxyz.main.eval.value.binding.BindingDynamicBinding;
import compilerxyz.main.gen.AspectSet;
import compilerxyz.prelude.util.MustCast;

public record AspectSetSourceUnionDynamic(TypeSourceUnionDynamic type) implements AspectSet {

    @Override
    public EResult<CodeValue> aspectSetSet(ExprContext xx, QExprId loc, CodeValue base, CodeValue value) {
        if (value.value().optIsNone()) {
            return EResult.err(loc, "set: assigned union value has no compile-time value");
        }
        var newOpt =
                TypeSourceUnionDynamic.unionOf(xx, value.value().optUnwrap().valueType());
        var out = DynUtil.dynamicSet(xx, loc, base, value);
        if (newOpt.optIsNone() || !newOpt.optUnwrap().identity.equals(type.identity)) {
            var erb = new Erb(loc);
            erb.mustDrain(out);
            erb.errPush("set: assigned value is not a value of this union");
            return erb.failed();
        }
        switch (out) {
            case EResult.Ok<CodeValue> result -> {}
            case EResult.Failed<CodeValue> result -> {
                return out;
            }
        }
        var selfDyn = MustCast.mustCast(ValueDynamic.class, base.value().optUnwrap());
        switch (selfDyn.source()) {
            case ValueDynamicSource.Slot valueDynamicSource -> {
                var replacement = new BindingDynamicBinding(
                        valueDynamicSource.slot(), type.withActiveVariants(newOpt.optUnwrap().active));
                if (!valueDynamicSource.setter().bindingSetterSet(xx, loc, replacement, false)) {
                    return EResult.err(loc, "set: union binding is no longer in scope");
                }
            }
            case ValueDynamicSource.Field valueDynamicSource -> {}
            case ValueDynamicSource.Reg valueDynamicSource -> {}
            case ValueDynamicSource.Constant valueDynamicSource -> {}
        }
        return out;
    }
}
