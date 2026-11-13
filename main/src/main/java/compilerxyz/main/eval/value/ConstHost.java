package compilerxyz.main.eval.value;

import compilerxyz.main.eval.BindingId;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.EvalContext;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.External;
import compilerxyz.main.eval.ExternalHost;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.gen.AspectHostCopyDynamic;
import compilerxyz.main.gen.GenAspectHostCopyDynamic;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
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

    public static EResult<CodeValue> loadData(ExprContext xx, QExprId loc, CodeValue cv, Type dynamicType) {
        if (cv.value().optIsNone()) {
            return EResult.err(loc, dynamicType.typeDesc() + "::toDynamic: CodeValue has no compile-time value");
        }
        var data = MustCast.mustCast(ValueObjectConst.class, cv.value().optUnwrap())
                .data();
        return switch (loadExternal(xx, loc, cv, dynamicType, new ExternalHost.Data(data))) {
            case EResult.Ok<CodeValue> ok -> copy(xx, loc, dynamicType, ok.value());
            case EResult.Failed<CodeValue> f -> f.failedReerr();
        };
    }

    public static EResult<CodeValue> copy(ExprContext xx, QExprId loc, Type dynamicType, CodeValue host) {
        return switch (GenAspectHostCopyDynamic.getMaybe(xx, dynamicType)) {
            case Opt.Some<AspectHostCopyDynamic> some -> some.value().aspectHostCopyDynamicCopy(xx, loc, host);
            case Opt.None<AspectHostCopyDynamic> none -> EResult.ok(host);
        };
    }
}
