package compilerxyz.main.eval.value.function;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.JumpKey;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaBytecodeReg;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JavaInternalName;
import compilerxyz.main.eval.value.eresult.TypeEResultDynamic;
import compilerxyz.main.gen.AspectFunction;
import compilerxyz.main.gen.GenCodegenDescriptors;
import compilerxyz.main.gen.GenQExprId;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import org.objectweb.asm.Opcodes;

public record AspectFunctionFunctionReinterpretConst(TypeFunctionReinterpretConst type) implements AspectFunction {

    @Override
    public EResult<CodeValue> aspectFunctionCall(ExprContext xx, QExprId loc, CodeValue self, CodeValue argument) {
        TList<CodeValue> elements;
        switch (ReinterpretArgs.elements(xx, loc, "reinterpret", "(loc, value, type)", argument)) {
            case EResult.Ok<TList<CodeValue>> result -> elements = result.value();
            case EResult.Failed<TList<CodeValue>> result -> {
                return result.failedReerr();
            }
        }
        var erb = new Erb(loc);
        var errLocOpt = erb.mustEr(DynUtil.materialize(xx, loc, GenQExprId.dynamicType(), elements.get(0)));
        var argsOpt = erb.mustEr(ReinterpretArgs.parse(xx, loc, "reinterpret", elements.get(1), elements.get(2)));
        if (errLocOpt.optIsNone() || argsOpt.optIsNone()) return erb.failed();
        var args = argsOpt.optUnwrap();
        var eresultDesc = JavaDataDescriptor.fromInternalName(JavaInternalName.fromClass(EResult.class));
        var b = new JavaBytecodeBuilder(loc);
        var argumentAdd = b.addCode(loc, argument.code());
        if (argumentAdd.optIsSome()) return EResult.errs(argumentAdd.optUnwrap());
        var errLoc = b.reg(errLocOpt.optUnwrap());
        var value = b.reg(args.value());
        var isTarget = b.instanceOf(args.targetJvmClass().internalName(), value);
        var mismatchKey = new JumpKey();
        var doneKey = new JumpKey();
        b.branch(Opcodes.IFEQ, mismatchKey, isTarget);
        var ok = b.invokeStatic(GenCodegenDescriptors.E_RESULT_OK, b.checkcast(args.targetJvmClass(), value));
        b.jump(doneKey, ok);
        b.land(mismatchKey);
        var err = b.invokeStatic(
                GenCodegenDescriptors.E_RESULT_ERR,
                errLoc,
                b.constString("reinterpret: value is not a " + args.targetType().typeDesc()));
        b.jump(doneKey, err);
        var out = new JavaBytecodeReg(eresultDesc);
        b.land(doneKey, out);
        return EResult.ok(DynUtil.regToValue(xx, b.code(), out, new TypeEResultDynamic<>(args.targetType())));
    }

    @Override
    public Opt<Type> aspectFunctionExceptionType(ExprContext xx, QExprId loc, CodeValue self) {
        return Opt.none();
    }
}
