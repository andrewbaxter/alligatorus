package compilerxyz.main.eval.value.code;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.dynamic.CodeDynamicReg;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.gen.AspectGraftDynamic;
import compilerxyz.main.gen.GenCodeValue;
import compilerxyz.main.gen.GenCodegenDescriptors;

public final class AspectGraftDynamicCodeDynamic implements AspectGraftDynamic {
    public static final AspectGraftDynamicCodeDynamic INSTANCE = new AspectGraftDynamicCodeDynamic();

    private AspectGraftDynamicCodeDynamic() {}

    @Override
    public EResult<CodeValue> aspectGraftDynamicCodeValue(ExprContext xx, QExprId loc, CodeValue graft) {
        CodeDynamicReg codeReg;
        switch (DynUtil.materialize(xx, loc, graft)) {
            case EResult.Ok<CodeDynamicReg> result -> codeReg = result.value();
            case EResult.Failed<CodeDynamicReg> result -> {
                return result.failedReerr();
            }
        }
        var b = new JavaBytecodeBuilder(loc);
        var out = b.invokeStatic(GenCodegenDescriptors.DYN_RUNTIME_GRAFT_CODE, b.reg(codeReg));
        return EResult.ok(DynUtil.regToValue(xx, b.code(), out, GenCodeValue.dynamicType()));
    }
}
