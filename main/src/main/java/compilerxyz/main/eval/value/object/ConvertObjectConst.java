package compilerxyz.main.eval.value.object;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.ExternalHost;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.value.ConstHost;
import compilerxyz.main.gen.GenTrivialIdentityAspects;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.MustCast;

public record ConvertObjectConst(TypeObjectConst type) {

    public EResult<CodeValue> convertToDynamic(ExprContext xx, QExprId loc, CodeValue cv) {
        if (cv.value().optIsNone()) {
            return EResult.err(loc, type.typeDesc() + "::toDynamic: no compile-time value");
        }
        var value = cv.value().optUnwrap();
        var identities = type.meta().trivialIdentityAspects();
        Object host = type.meta().lift() == ObjectLiftKind.SELF
                ? value
                : MustCast.mustCast(ValueObjectConst.class, value).data();
        ExternalHost external;
        if (identities.contains(GenTrivialIdentityAspects.TYPE_IDENTITY)) {
            external = new ExternalHost.HostType(MustCast.mustCast(Type.class, host));
        } else if (identities.contains(GenTrivialIdentityAspects.VALUE_IDENTITY)) {
            external = new ExternalHost.HostValue(MustCast.mustCast(Value.class, host));
        } else {
            external = new ExternalHost.Data(host);
        }
        return ConstHost.loadExternal(xx, loc, cv, type.dynamic(), external);
    }
}
