package compilerxyz.main.eval.value.list;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.value.int_.TypeIntDynamic;
import compilerxyz.main.gen.AspectFunction;
import compilerxyz.prelude.util.Opt;

public record AspectFunctionListGetDynamic(TypeListGetDynamic type) implements AspectFunction {
    @Override
    public EResult<CodeValue> aspectFunctionCall(ExprContext xx, QExprId loc, CodeValue self, CodeValue argument) {
        var erb = new Erb(loc);
        var indexConvertedOpt = erb.mustEr(Eval.typecheckConvert(xx, loc, new TypeIntDynamic(), argument));
        if (indexConvertedOpt.optIsNone()) return erb.failed();
        var indexOpt = erb.mustEr(DynUtil.materialize(xx, loc, indexConvertedOpt.optUnwrap()));
        if (indexOpt.optIsNone()) return erb.failed();
        var selfOpt = erb.mustEr(DynUtil.valueReg(xx, loc, self));
        if (selfOpt.optIsNone()) return erb.failed();
        var listType = type.listType();
        var b = new JavaBytecodeBuilder(loc);
        var list = b.reg(selfOpt.optUnwrap());
        var index = b.reg(indexOpt.optUnwrap());
        var raw = b.invokeVirtual(listType.storeName, "get", listType.getDescriptor(xx), list, index);
        return DynUtil.elementUse(xx, loc, listType.elementType, listType.elementDecode(xx, b, raw), b);
    }

    @Override
    public Opt<Type> aspectFunctionExceptionType(ExprContext xx, QExprId loc, CodeValue self) {
        return Opt.none();
    }
}
