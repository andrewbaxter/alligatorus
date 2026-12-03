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
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JavaInternalName;
import compilerxyz.main.eval.dynamic.JavaMethodDescriptor;
import compilerxyz.main.eval.value.string.TypeStringDynamic;
import compilerxyz.main.gen.AspectFunction;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;

public final class AspectFunctionListJoinDynamic implements AspectFunction {
    public static final AspectFunctionListJoinDynamic INSTANCE = new AspectFunctionListJoinDynamic();

    private AspectFunctionListJoinDynamic() {}

    @Override
    public EResult<CodeValue> aspectFunctionCall(ExprContext xx, QExprId loc, CodeValue self, CodeValue argument) {
        var sepType = new TypeStringDynamic();
        var erb = new Erb(loc);
        var convertedOpt = erb.mustEr(Eval.typecheckConvert(xx, loc, sepType, argument));
        if (convertedOpt.optIsNone()) return erb.failed();
        var converted = convertedOpt.optUnwrap();
        var argOpt = erb.mustEr(DynUtil.materialize(xx, loc, converted));
        if (argOpt.optIsNone()) return erb.failed();
        var selfOpt = erb.mustEr(DynUtil.valueReg(xx, loc, self));
        if (selfOpt.optIsNone()) return erb.failed();
        var stringName = JavaInternalName.fromClass(String.class);
        var charSeqDesc = JavaDataDescriptor.fromInternalName(JavaInternalName.fromClass(CharSequence.class));
        var iterableDesc = JavaDataDescriptor.fromInternalName(JavaInternalName.fromClass(Iterable.class));
        var stringDesc = JavaDataDescriptor.fromClass(String.class);
        var joinDesc = JavaMethodDescriptor.fromParts(stringDesc, TList.of(charSeqDesc, iterableDesc));
        var b = new JavaBytecodeBuilder(loc);
        var sep = b.reg(argOpt.optUnwrap());
        var list = b.reg(selfOpt.optUnwrap());
        var out = b.invokeStatic(stringName, "join", joinDesc, sep, list);
        return EResult.ok(DynUtil.regToValue(xx, b.code(), out, sepType));
    }

    @Override
    public Opt<Type> aspectFunctionExceptionType(ExprContext xx, QExprId loc, CodeValue self) {
        return Opt.none();
    }
}
