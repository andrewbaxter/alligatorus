package compilerxyz.main.eval.value.source_union;

import compilerxyz.main.eval.BindingId;
import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.value.ValueDynamic;
import compilerxyz.main.eval.value.ValueDynamicSource;
import compilerxyz.main.gen.Binding;
import compilerxyz.main.gen.BindingSetter;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;

public record BindingSourceUnionDynamic(BindingId dynamicKey, TypeSourceUnionDynamic type) implements Binding {
    @Override
    public EResult<CodeValue> bindingUse(ExprContext xx, QExprId loc, BindingSetter setter, Code code) {
        Value value = new ValueDynamic(new ValueDynamicSource.Slot(dynamicKey, setter), type);
        return EResult.ok(new CodeValue(code, EvalOutcome.ofValue(value)));
    }

    @Override
    public Binding bindingFork() {
        return this;
    }

    @Override
    public EResult<Binding> bindingMerge(ExprContext xx, QExprId loc, TList<Binding> others) {
        var mergedActive = new TList<Integer>();
        mergedActive.addAll(type.active);
        for (var other : others) {
            mergedActive.addAll(MustCast.mustCast(BindingSourceUnionDynamic.class, other).type.active);
        }
        return EResult.ok(new BindingSourceUnionDynamic(dynamicKey, type.withActiveVariants(mergedActive)));
    }

    @Override
    public EResult<Opt<CodeValue>> bindingDrop(ExprContext xx, QExprId loc) {
        return Binding.bindingDrop(xx, loc, this);
    }
}
