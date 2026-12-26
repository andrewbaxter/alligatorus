package compilerxyz.main.eval.value.array;

import compilerxyz.main.eval.BindingId;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.binding.BindingIteratorIndexed;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.value.ValueDynamic;
import compilerxyz.main.gen.AspectDropDynamic;
import compilerxyz.main.gen.GenAspectDropDynamic;
import compilerxyz.prelude.util.MustCast;

public record AspectDropDynamicArrayDynamic<T extends Type>(TypeArrayDynamic<T> type) implements AspectDropDynamic {

    @Override
    public EResult<CodeValue> aspectDropDynamicDrop(ExprContext xx, QExprId loc, CodeValue cv) {
        var erb = new Erb(loc);
        var elemDropOpt = erb.mustEr(GenAspectDropDynamic.get(xx, loc, type.elementType));
        if (elemDropOpt.optIsNone()) return erb.failed();
        var elemDrop = elemDropOpt.optUnwrap();
        var vd = MustCast.mustCast(ValueDynamic.class, cv.value().optUnwrap().valueUnderlying());
        var slots = new BindingIteratorIndexed(new BindingId(), new BindingId());
        var elementLoad = new JavaBytecodeBuilder(loc);
        var element = type.loopElement(xx, elementLoad, slots);
        var elementLoadCode = elementLoad.code();
        var elementCv = DynUtil.regToValue(xx, new JavaBytecodeBuilder(loc).code(), element, type.elementType);
        var elemDropCodeOpt = erb.mustEr(elemDrop.aspectDropDynamicDrop(xx, loc, elementCv));
        if (elemDropCodeOpt.optIsNone()) return erb.failed();
        var b = new JavaBytecodeBuilder(loc);
        var loopOpt = erb.mustEr(type.foreach(
                xx,
                loc,
                b,
                DynUtil.sourceReg(xx, b, vd),
                slots,
                elementLoadCode,
                elemDropCodeOpt.optUnwrap().code()));
        if (loopOpt.optIsNone()) return erb.failed();
        return EResult.ok(new CodeValue(loopOpt.optUnwrap().code(), EvalOutcome.NO_VALUE));
    }
}
