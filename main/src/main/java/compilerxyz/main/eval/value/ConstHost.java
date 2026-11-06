package compilerxyz.main.eval.value;

import compilerxyz.main.eval.BindingId;
import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.EvalContext;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.External;
import compilerxyz.main.eval.ExternalHost;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.CodeDynamicReg;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.gen.GenAspectLift;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;

public final class ConstHost {
    private ConstHost() {}

    public static <K, V> TOrderedMap<K, V> hostMap(TList<K> keys, TList<V> values) {
        var out = new TOrderedMap<K, V>();
        for (int i = 0; i < keys.size(); i++) out.put(keys.get(i), values.get(i));
        return out;
    }

    public static EResult<CodeValue> loadExternal(
            ExprContext xx, QExprId loc, CodeValue cv, Type dynamicType, ExternalHost host) {
        if (cv.value().optIsNone()) {
            return EResult.err(loc, dynamicType.typeDesc() + "::toDynamic: CodeValue has no compile-time value");
        }
        var b = new JavaBytecodeBuilder(loc);
        var carryRes = b.addCode(loc, cv.code());
        if (carryRes.optIsSome()) return EResult.errs(carryRes.optUnwrap());
        var loaded = b.external(EvalContext.ExternalEntry.of(xx, new BindingId(), dynamicType, new External(host)));
        return EResult.ok(DynUtil.regToValue(b.code(), loaded, dynamicType));
    }

    public static EResult<CodeDynamicReg> elementRegister(ExprContext xx, QExprId loc, Type dynamicType, Object data) {
        var liftRes = GenAspectLift.get(xx, loc, dynamicType);
        if (liftRes.hasErrors()) return liftRes.reerr();
        var constRes = liftRes.requireValue("ConstHost::elementRegister lift").aspectLiftLift(xx, loc, data);
        if (constRes.hasErrors()) return constRes.reerr();
        var constCv = new CodeValue(
                Code.none(loc), EvalOutcome.ofValue(constRes.requireValue("ConstHost::elementRegister constant")));
        var converted = Eval.typecheckConvert(xx, loc, dynamicType, constCv);
        if (converted.hasErrors()) return converted.reerr();
        return DynUtil.materialize(xx, loc, converted.requireValue("ConstHost::elementRegister converted"));
    }
}
