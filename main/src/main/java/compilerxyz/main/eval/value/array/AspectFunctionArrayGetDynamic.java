package compilerxyz.main.eval.value.array;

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

public record AspectFunctionArrayGetDynamic(TypeArrayGetDynamic type) implements AspectFunction {

    @Override
    public EResult<CodeValue> aspectFunctionCall(ExprContext xx, QExprId loc, CodeValue self, CodeValue argument) {
        var erb = new Erb(loc);
        var indexConvertedOpt = erb.mustEr(Eval.typecheckConvert(xx, loc, new TypeIntDynamic(), argument));
        if (indexConvertedOpt.optIsNone()) return erb.failed();
        var indexOpt = erb.mustEr(DynUtil.materialize(xx, loc, indexConvertedOpt.optUnwrap()));
        if (indexOpt.optIsNone()) return erb.failed();
        var selfOpt = erb.mustEr(DynUtil.valueReg(xx, loc, self));
        if (selfOpt.optIsNone()) return erb.failed();
        var b = new JavaBytecodeBuilder(loc);
        var array = b.reg(selfOpt.optUnwrap());
        var index = b.reg(indexOpt.optUnwrap());
        var out = type.arrayType().element(xx, b, array, index);
        return DynUtil.elementUse(xx, loc, type.arrayType().elementType, out, b);
    }

    @Override
    public Opt<Type> aspectFunctionExceptionType(ExprContext xx, QExprId loc, CodeValue self) {
        return Opt.none();
    }
}
