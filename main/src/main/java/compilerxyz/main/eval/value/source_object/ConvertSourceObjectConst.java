package compilerxyz.main.eval.value.source_object;

import compilerxyz.main.eval.BindingId;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.EvalContext;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.External;
import compilerxyz.main.eval.ExternalHost;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.prelude.util.MustCast;

public record ConvertSourceObjectConst(TypeSourceObjectConst type) {

    public EResult<CodeValue> convertToDynamic(ExprContext xx, QExprId loc, CodeValue cv) {
        if (cv.value().optIsNone()) {
            return EResult.err(loc, type.typeDesc() + "::convertToDynamic: no compile-time value");
        }
        var hostValue = MustCast.mustCast(ValueObjectConst.class, cv.value().optUnwrap())
                .data();
        var dynamic = type.dynamic();
        var entry = EvalContext.ExternalEntry.of(
                xx, new BindingId(), dynamic, new External(new ExternalHost.Data(hostValue)));
        var b = new JavaBytecodeBuilder(loc);
        if (dynamic.set != null) b.defSet(dynamic.set);
        var carryRes = b.addCode(loc, cv.code());
        if (carryRes.optIsSome()) return EResult.errs(carryRes.optUnwrap());
        var loaded = b.external(entry);
        return EResult.ok(DynUtil.regToValue(xx, b.code(), loaded, dynamic));
    }
}
