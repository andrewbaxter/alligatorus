package compilerxyz.main.eval.value.source_interface;

import compilerxyz.main.eval.CallRecords;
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
import compilerxyz.main.eval.dynamic.JavaBytecodeReg;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.gen.AspectFunction;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import org.objectweb.asm.Opcodes;

public record AspectFunctionInterfaceMethodDynamic(TypeInterfaceMethodDynamic type) implements AspectFunction {

    @Override
    public EResult<CodeValue> aspectFunctionCall(ExprContext xx, QExprId loc, CodeValue self, CodeValue argument) {
        var method = type.method();
        CallRecords.called(xx, method);
        var argType = method.argType;
        var retType = method.retType;
        var ifaceInternalName = type.iface().internalName();

        var erb = new Erb(loc);
        var splitOpt = erb.mustEr(DynUtil.methodRefSplitArgument(
                xx, loc, argType, argument, "interface method " + method.key.constKeyToCanonical() + ""));
        if (splitOpt.optIsNone()) return erb.failed();
        var split = splitOpt.optUnwrap();
        var ifaceType = new TypeSourceInterfaceDynamic(type.iface());
        var receiverOpt = erb.mustEr(Eval.typecheckConvert(xx, loc, ifaceType, split.receiver()));
        Opt<CodeDynamicReg> receiverDynOpt = Opt.none();
        if (receiverOpt.optIsSome()) {
            receiverDynOpt = erb.mustEr(DynUtil.materialize(xx, loc, receiverOpt.optUnwrap()));
        }
        Opt<DynUtil.Positional> positionalOpt = Opt.none();
        if (DynUtil.zeroArgSignature(xx, argType)) {
            positionalOpt = Opt.some(new DynUtil.Positional(Code.none(loc), new TList<>()));
        } else {
            var convertedOpt = erb.mustEr(Eval.typecheckConvert(xx, loc, argType, split.methodArgs()));
            if (convertedOpt.optIsSome()) {
                positionalOpt = erb.mustEr(DynUtil.destructurePositional(xx, loc, argType, convertedOpt.optUnwrap()));
            }
        }
        if (receiverDynOpt.optIsNone() || positionalOpt.optIsNone()) return erb.failed();
        var positional = positionalOpt.optUnwrap();

        var b = new JavaBytecodeBuilder(loc);
        if (type.iface().set.optIsSome()) b.defSet(type.iface().set.optUnwrap());
        var regs = new TList<JavaBytecodeReg>();
        regs.add(
                b.checkcast(JavaDataDescriptor.fromInternalName(ifaceInternalName), b.reg(receiverDynOpt.optUnwrap())));
        var carryAdd = b.addCode(loc, positional.carry());
        if (carryAdd.optIsSome()) return EResult.errs(carryAdd.optUnwrap());
        var paramDescs = method.jvmDescriptor.argumentDescriptors();
        var args = positional.args();
        for (int i = 0; i < args.size(); i++) {
            var reg = b.reg(args.get(i));
            var expected = paramDescs.get(i);
            reg = b.checkcastNarrow(expected, reg);
            regs.add(reg);
        }
        var out =
                b.invoke(Opcodes.INVOKEINTERFACE, ifaceInternalName, method.jvmName, method.jvmDescriptor, true, regs);
        if (retType.optIsNone() || out.optIsNone()) {
            return EResult.ok(new CodeValue(Code.target(CodeDynamic.MEMBER, b.code()), EvalOutcome.NO_VALUE));
        }
        return DynUtil.registerValue(xx, loc, b.code(), out.optUnwrap(), retType.optUnwrap());
    }

    @Override
    public Opt<Type> aspectFunctionExceptionType(ExprContext xx, QExprId loc, CodeValue self) {
        return type.method().exceptionType;
    }
}
