package compilerxyz.main.eval.value.object;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.value.function.TypeMethodDynamic;
import compilerxyz.main.eval.value.source_interface.TypeInterfaceMethodBuiltin;
import compilerxyz.main.gen.AspectFieldTypeValue;
import compilerxyz.prelude.util.MustCast;

public record AspectFieldTypeValueObjectDynamic(TypeObjectDynamic type) implements AspectFieldTypeValue {

    @Override
    public EResult<CodeValue> aspectFieldTypeValueField(
            ExprContext xx, QExprId loc, CodeValue typeValue, ConstKey key) {
        for (var m : type.methods()) {
            if (key.equals(new ConstKey.Str(m.langName()))) {
                var mt = MustCast.mustCast(TypeMethodDynamic.class, m.funcType());
                var refType = new TypeInterfaceMethodBuiltin(type, m.langName(), mt);
                return EResult.ok(
                        new CodeValue(typeValue.code(), EvalOutcome.ofValue(new ValueObjectConst(refType, refType))));
            }
        }
        return EResult.err(loc, "Method " + key.constKeyToCanonical() + " not found on interface");
    }
}
