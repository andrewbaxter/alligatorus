package compilerxyz.main.eval.value.jvm_object;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.ExternalHost;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.value.ConstHost;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.prelude.util.MustCast;

public final class ConvertJvmObjectConst {
    public static final ConvertJvmObjectConst INSTANCE = new ConvertJvmObjectConst();

    private ConvertJvmObjectConst() {}

    public EResult<CodeValue> convertToDynamic(ExprContext xx, QExprId loc, CodeValue cv) {
        if (cv.value().optIsNone()) {
            return EResult.err(loc, "TypeJvmObjectConst::convertToDynamic: no compile-time value");
        }
        var hostValue = MustCast.mustCast(ValueObjectConst.class, cv.value().optUnwrap())
                .data();
        return ConstHost.loadExternal(xx, loc, cv, new TypeJvmObjectDynamic(), new ExternalHost.Data(hostValue));
    }
}
