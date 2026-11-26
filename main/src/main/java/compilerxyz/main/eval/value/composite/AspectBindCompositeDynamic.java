package compilerxyz.main.eval.value.composite;

import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.dynamic.BindSubDynamic;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.gen.AspectBind;
import compilerxyz.main.gen.GenAspectBind;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;

public record AspectBindCompositeDynamic(TypeCompositeDynamic type) implements AspectBind {
    @Override
    public EResult<BindResult> aspectBindBind(ExprContext xx, QExprId loc, CodeValue cv) {
        var erb = new Erb(loc);
        var jvmTargetOpt = erb.mustEr(DynUtil.jvmTarget(xx, loc));
        var sourcedOpt = erb.mustEr(type.instantiate(xx, loc, cv));
        if (jvmTargetOpt.optIsNone() || sourcedOpt.optIsNone()) return erb.failed();
        var sourced = sourcedOpt.optUnwrap();
        var bound = MustCast.mustCast(
                TypeCompositeDynamic.class, sourced.value().optUnwrap().valueType());
        var scope = new TOrderedMap<ConstKey, CompositeScopeField>();
        var codes = new TList<Code>();
        for (var entry : bound.fields()) {
            switch (entry.getValue()) {
                case CompositeField.Slot compositeField ->
                    scope.put(entry.getKey(), new CompositeScopeField.Slot(compositeField.type()));
                case CompositeField.Held compositeField -> {
                    var heldCv =
                            switch (compositeField.result()) {
                                case EResult.Ok<CodeValue> result -> result.value();
                                case EResult.Failed<CodeValue> result ->
                                    throw new IllegalStateException(
                                            "TypeCompositeDynamic::bind held: " + result.failedErrors());
                            };
                    var bindOpt = erb.mustEr(GenAspectBind.get(
                            xx, loc, heldCv.value().optUnwrap().valueType()));
                    if (bindOpt.optIsNone()) continue;
                    var heldBoundOpt = erb.mustEr(bindOpt.optUnwrap().aspectBindBind(xx, loc, heldCv));
                    if (heldBoundOpt.optIsNone()) continue;
                    var heldBinding = heldBoundOpt.optUnwrap();
                    codes.add(heldBinding.code());
                    scope.put(entry.getKey(), new CompositeScopeField.Scope(heldBinding.binding()));
                }
            }
        }
        if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
        var regOpt = erb.mustEr(DynUtil.valueReg(xx, loc, sourced));
        if (regOpt.optIsNone()) return erb.failed();
        var slot = jvmTargetOpt.optUnwrap().bindSlot(loc, new BindSubDynamic(regOpt.optUnwrap(), bound));
        codes.add(Code.target(slot.code));
        var codeOpt = erb.mustEr(xx.target.targetSeq(loc, codes));
        if (codeOpt.optIsNone()) return erb.failed();
        return EResult.ok(new BindResult(codeOpt.optUnwrap(), new BindingCompositeDynamic(scope, slot.id)));
    }
}
