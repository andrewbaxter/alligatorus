package compilerxyz.main.eval.value.object;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.dynamic.CodeDynamicReg;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.gen.AspectField;

public record AspectFieldObjectDynamic(TypeObjectDynamic type) implements AspectField {

    @Override
    public EResult<CodeValue> aspectFieldField(ExprContext xx, QExprId loc, CodeValue self, ConstKey key) {
        CodeDynamicReg dyn;
        switch (DynUtil.valueReg(xx, loc, self)) {
            case EResult.Ok<CodeDynamicReg> ok -> dyn = ok.value();
            case EResult.Failed<CodeDynamicReg> failed -> {
                return failed.failedReerr();
            }
        }
        for (var f : type.dataFields()) {
            if (key.equals(new ConstKey.Str(f.langName()))) {
                var b = new JavaBytecodeBuilder(loc);
                var selfReg = b.reg(dyn);
                var out =
                        switch (f.access()) {
                            case ObjectDataField.Access.FieldGet fg ->
                                b.getField(type.jvmClass, fg.jvmFieldName(), fg.jvmFieldDesc(), selfReg);
                            case ObjectDataField.Access.MethodCall mc ->
                                b.invokeVirtual(type.jvmClass, mc.jvmMethodName(), mc.jvmMethodDesc(), selfReg);
                        };
                return EResult.ok(DynUtil.regToValue(b.code(), out, f.fieldType()));
            }
        }
        if (type.interfaceRepresented.optIsNone()) {
            for (var m : type.methods()) {
                if (key.equals(new ConstKey.Str(m.langName()))) {
                    return EResult.ok(DynUtil.methodRefOn(self, m.funcType()));
                }
            }
        }
        return EResult.err(loc, type.typeDesc() + ": unknown field " + key.constKeyToCanonical());
    }
}
