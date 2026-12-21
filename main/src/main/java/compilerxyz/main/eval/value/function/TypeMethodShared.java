package compilerxyz.main.eval.value.function;

import compilerxyz.main.eval.BindingId;
import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.EvalContext;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.External;
import compilerxyz.main.eval.ExternalHost;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.EvalRootEmitter;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaBytecodeReg;
import compilerxyz.main.eval.dynamic.JavaInternalName;
import compilerxyz.main.eval.dynamic.JavaMethodDescriptor;
import compilerxyz.main.gen.GenOptions;
import compilerxyz.main.gen.GenQExprId;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import org.objectweb.asm.Opcodes;

public final class TypeMethodShared {
    private TypeMethodShared() {}

    public static EResult<CodeValue> callDynamic(
            ExprContext xx,
            QExprId loc,
            CodeValue self,
            CodeValue argument,
            Type argType,
            Opt<Type> ret,
            JavaInternalName klass,
            String methodName,
            JavaMethodDescriptor descriptor,
            boolean isInterface,
            boolean needsEvalContext,
            boolean needsCallSite,
            boolean needsKeyOrigin) {
        var erb = new Erb(loc);
        var receiverDynOpt = erb.mustEr(DynUtil.valueReg(xx, loc, self));
        Opt<DynUtil.Positional> positionalOpt;
        if (DynUtil.zeroArgSignature(xx, argType)) {
            positionalOpt = Opt.some(new DynUtil.Positional(Code.none(loc), new TList<>()));
        } else {
            var convertedOpt = erb.mustEr(Eval.typecheckConvert(xx, loc, argType, argument));
            positionalOpt = convertedOpt.optIsSome()
                    ? erb.mustEr(DynUtil.destructurePositional(xx, loc, argType, convertedOpt.optUnwrap()))
                    : Opt.none();
        }
        if (receiverDynOpt.optIsNone() || positionalOpt.optIsNone()) return erb.failed();
        var b = new JavaBytecodeBuilder(loc);
        var regs = new TList<JavaBytecodeReg>();
        regs.add(b.reg(receiverDynOpt.optUnwrap()));
        if (needsEvalContext) {
            regs.add(b.reg(EvalRootEmitter.loadEvalContext(loc, xx)));
        }
        if (needsCallSite) {
            regs.add(b.external(EvalContext.ExternalEntry.of(
                    xx, new BindingId(), GenQExprId.dynamicType(), new External(new ExternalHost.Loc(loc)))));
        }
        if (needsKeyOrigin) {
            regs.add(b.external(EvalContext.ExternalEntry.of(
                    xx,
                    new BindingId(),
                    GenOptions.optionDynamic(xx, GenQExprId.dynamicType()),
                    new External(new ExternalHost.Origin(DynUtil.keyOrigin(xx, argType, argument))))));
        }
        var positional = positionalOpt.optUnwrap();
        var carryAdd = b.addCode(loc, positional.carry());
        if (carryAdd.optIsSome()) return EResult.errs(carryAdd.optUnwrap());
        var args = positional.args();
        var paramDescs = descriptor.argumentDescriptors();
        var paramOffset = (needsEvalContext ? 1 : 0) + (needsCallSite ? 1 : 0) + (needsKeyOrigin ? 1 : 0);
        for (int i = 0; i < args.size(); i++) {
            var reg = b.reg(args.get(i));
            var pi = i + paramOffset;
            if (pi < paramDescs.size()) {
                var expected = paramDescs.get(pi);
                reg = b.checkcastNarrow(expected, reg);
            }
            regs.add(reg);
        }
        var out = b.invoke(
                isInterface ? Opcodes.INVOKEINTERFACE : Opcodes.INVOKEVIRTUAL,
                klass,
                methodName,
                descriptor,
                isInterface,
                regs);
        if (ret.optIsNone() || out.optIsNone()) {
            return EResult.ok(new CodeValue(Code.target(b.code()), EvalOutcome.NO_VALUE));
        }
        return DynUtil.registerValue(xx, loc, b.code(), out.optUnwrap(), ret.optUnwrap());
    }
}
