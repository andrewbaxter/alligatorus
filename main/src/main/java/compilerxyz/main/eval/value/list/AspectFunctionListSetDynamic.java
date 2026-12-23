package compilerxyz.main.eval.value.list;

import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.CodeDynamic;
import compilerxyz.main.eval.dynamic.CodeDynamicReg;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JavaMethodDescriptor;
import compilerxyz.main.eval.value.int_.TypeIntDynamic;
import compilerxyz.main.gen.AspectFunction;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;

public record AspectFunctionListSetDynamic(TypeListSetDynamic type) implements AspectFunction {
    @Override
    public EResult<CodeValue> aspectFunctionCall(ExprContext xx, QExprId loc, CodeValue self, CodeValue argument) {
        if (argument.value().optIsNone()) {
            return EResult.err(loc, "TypeListSetDynamic::call: argument has no compile-time value");
        }
        var argValue = argument.value().optUnwrap();
        var erb = new Erb(loc);
        var partsOpt = erb.mustEr(Eval.recordParts(xx, loc, argValue, 2, "list.set (index, value)"));
        if (partsOpt.optIsNone()) return erb.failed();
        var parts = partsOpt.optUnwrap();
        var indexConvertedOpt = erb.mustEr(Eval.typecheckConvert(xx, loc, new TypeIntDynamic(), parts.get(0)));
        Opt<CodeDynamicReg> indexDynOpt = indexConvertedOpt.optIsNone()
                ? Opt.none()
                : erb.mustEr(DynUtil.materialize(xx, loc, indexConvertedOpt.optUnwrap()));
        var listType = type.listType();
        var valueConvertedOpt = erb.mustEr(Eval.typecheckConvert(xx, loc, listType.elementType, parts.get(1)));
        Opt<CodeDynamicReg> valueDynOpt = valueConvertedOpt.optIsNone()
                ? Opt.none()
                : erb.mustEr(DynUtil.materialize(xx, loc, valueConvertedOpt.optUnwrap()));
        var selfOpt = erb.mustEr(DynUtil.valueReg(xx, loc, self));
        if (indexDynOpt.optIsNone() || valueDynOpt.optIsNone() || selfOpt.optIsNone()) return erb.failed();
        var b = new JavaBytecodeBuilder(loc);
        var list = b.reg(selfOpt.optUnwrap());
        var argumentAdd = b.addCode(loc, argument.code());
        if (argumentAdd.optIsSome()) return EResult.errs(argumentAdd.optUnwrap());
        var index = b.reg(indexDynOpt.optUnwrap());
        var value = b.reg(valueDynOpt.optUnwrap());
        var setDesc = JavaMethodDescriptor.fromParts(
                JavaDataDescriptor.DESC_VOID, TList.of(JavaDataDescriptor.DESC_INT, listType.slotDescriptor(xx)));
        b.invokeVirtualVoid(listType.storeName, "set", setDesc, list, index, value);
        return EResult.ok(new CodeValue(Code.target(CodeDynamic.MEMBER, b.code()), EvalOutcome.NO_VALUE));
    }

    @Override
    public Opt<Type> aspectFunctionExceptionType(ExprContext xx, QExprId loc, CodeValue self) {
        return Opt.none();
    }
}
