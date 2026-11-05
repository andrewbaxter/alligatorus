package compilerxyz.main.eval.value;

import compilerxyz.main.eval.BindingId;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.EvalContext;
import compilerxyz.main.eval.External;
import compilerxyz.main.eval.ExternalHost;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.expr.StagedExprCell;
import compilerxyz.main.eval.value.expr.TypeExpr;
import compilerxyz.main.gen.GenCodegenDescriptors;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;

public final class ConstHost {
    private ConstHost() {}

    public static <K, V> TOrderedMap<K, V> hostMap(TList<K> keys, TList<V> values) {
        var out = new TOrderedMap<K, V>();
        for (int i = 0; i < keys.size(); i++) out.put(keys.get(i), values.get(i));
        return out;
    }

    public static EResult<CodeValue> loadDynamic(
            QExprId loc, CodeValue cv, JavaDataDescriptor hostDesc, Type dynamicType) {
        if (cv.value().optIsNone()) {
            return EResult.err(loc, dynamicType.typeDesc() + "::toDynamic: CodeValue has no compile-time value");
        }
        var b = new JavaBytecodeBuilder(loc);
        var carryRes = b.addCode(loc, cv.code());
        if (carryRes.optIsSome()) return EResult.errs(carryRes.optUnwrap());
        var cell = new StagedExprCell(cv.value().optUnwrap());
        var entry = new EvalContext.ExternalEntry(
                new BindingId(), new TypeExpr(), new External(new ExternalHost.Staged(cell)));
        var host = hostDesc.isReference()
                ? b.invokeStatic(
                        GenCodegenDescriptors.DYN_RUNTIME_CONST_HOST_AS, b.external(entry), b.constClass(hostDesc))
                : b.invokeStatic(GenCodegenDescriptors.DYN_RUNTIME_CONST_HOST, b.external(entry));
        return EResult.ok(DynUtil.regToValue(b.code(), b.checkcast(hostDesc, host), dynamicType));
    }
}
