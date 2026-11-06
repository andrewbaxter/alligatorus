package compilerxyz.main.eval.value.composite;

import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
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
        var jvmTargetRes = DynUtil.jvmTarget(xx, loc);
        if (jvmTargetRes.hasErrors()) return jvmTargetRes.reerr();
        var sourcedRes = type.instantiate(xx, loc, cv);
        if (sourcedRes.hasErrors()) return sourcedRes.reerr();
        var sourced = sourcedRes.requireValue("TypeCompositeDynamic::bind sourced");
        var bound = MustCast.mustCast(
                TypeCompositeDynamic.class, sourced.value().optUnwrap().valueType());
        var scope = new TOrderedMap<ConstKey, CompositeScopeField>();
        var codes = new TList<Code>();
        for (var entry : bound.fields()) {
            switch (entry.getValue()) {
                case CompositeField.Slot slot -> scope.put(entry.getKey(), new CompositeScopeField.Slot(slot.type()));
                case CompositeField.Held held -> {
                    var heldCv = held.result().requireValue("TypeCompositeDynamic::bind held");
                    var bindRes = GenAspectBind.get(
                            xx, loc, heldCv.value().optUnwrap().valueType());
                    if (bindRes.hasErrors()) return bindRes.reerr();
                    var heldBound = bindRes.requireValue("TypeCompositeDynamic::bind held aspect")
                            .aspectBindBind(xx, loc, heldCv);
                    if (heldBound.hasErrors()) return heldBound.reerr();
                    var heldBinding = heldBound.requireValue("TypeCompositeDynamic::bind held binding");
                    codes.add(heldBinding.code());
                    scope.put(entry.getKey(), new CompositeScopeField.Scope(heldBinding.binding()));
                }
            }
        }
        var reg = DynUtil.valueReg(xx, loc, sourced);
        if (reg.hasErrors()) return reg.reerr();
        var slot = jvmTargetRes
                .requireValue("TypeCompositeDynamic::bind target")
                .bindSlot(loc, new BindSubDynamic(reg.requireValue("TypeCompositeDynamic::bind reg"), bound));
        codes.add(Code.target(slot.code));
        var code = xx.target.targetSeq(loc, codes);
        if (code.hasErrors()) return code.reerr();
        return EResult.ok(new BindResult(
                code.requireValue("TypeCompositeDynamic::bind code"),
                new BindingCompositeDynamic(bound.kind(), scope, slot.id)));
    }
}
