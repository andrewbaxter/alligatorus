package compilerxyz.main.eval.value.array;

import compilerxyz.main.eval.BindingId;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.JumpKey;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JvmSort;
import compilerxyz.main.eval.value.ConstHost;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.gen.AspectHostCopyDynamic;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.InsnNode;

public record AspectHostCopyDynamicArrayDynamic<T extends Type>(TypeArrayDynamic<T> type)
        implements AspectHostCopyDynamic {
    @Override
    public EResult<CodeValue> aspectHostCopyDynamicCopy(ExprContext xx, QExprId loc, CodeValue host) {
        var erb = new Erb(loc);
        var hostOpt = erb.mustEr(DynUtil.materialize(xx, loc, type, host));
        if (hostOpt.optIsNone()) return erb.failed();
        var elementType = TypeForms.registerForm(xx, type.elementType);
        var elementDesc = JvmSort.descriptor(xx, elementType);
        var arrayDesc = elementDesc.arrayOf();
        var sourceSlot = new BindingId();
        var outSlot = new BindingId();
        var indexSlot = new BindingId();
        var elementSlot = new BindingId();
        var elementLoad = new JavaBytecodeBuilder(loc);
        var elementCv = DynUtil.regToValue(elementLoad.code(), elementLoad.load(elementSlot, elementDesc), elementType);
        var copiedOpt = erb.mustEr(ConstHost.copy(xx, loc, elementType, elementCv));
        if (copiedOpt.optIsNone()) return erb.failed();
        var copiedRegOpt = erb.mustEr(DynUtil.materialize(xx, loc, elementType, copiedOpt.optUnwrap()));
        if (copiedRegOpt.optIsNone()) return erb.failed();
        var loopKey = new JumpKey();
        var doneKey = new JumpKey();
        var b = new JavaBytecodeBuilder(loc);
        b.store(sourceSlot, b.reg(hostOpt.optUnwrap()));
        b.store(
                outSlot,
                b.newArraySized(
                        elementDesc,
                        b.op(Opcodes.ARRAYLENGTH, JavaDataDescriptor.DESC_INT, b.load(sourceSlot, arrayDesc))));
        b.store(indexSlot, b.constInt(0));
        b.land(loopKey);
        var size = b.op(Opcodes.ARRAYLENGTH, JavaDataDescriptor.DESC_INT, b.load(sourceSlot, arrayDesc));
        b.branch(Opcodes.IF_ICMPGE, doneKey, b.load(indexSlot, JavaDataDescriptor.DESC_INT), size);
        b.store(
                elementSlot,
                b.op(
                        elementDesc.arrayLoadOpcode(),
                        elementDesc,
                        b.load(sourceSlot, arrayDesc),
                        b.load(indexSlot, JavaDataDescriptor.DESC_INT)));
        var copied = b.reg(copiedRegOpt.optUnwrap());
        b.nodeVoid(
                new InsnNode(elementDesc.arrayStoreOpcode()),
                b.load(outSlot, arrayDesc),
                b.load(indexSlot, JavaDataDescriptor.DESC_INT),
                copied);
        b.store(
                indexSlot,
                b.op(
                        Opcodes.IADD,
                        JavaDataDescriptor.DESC_INT,
                        b.load(indexSlot, JavaDataDescriptor.DESC_INT),
                        b.constInt(1)));
        b.jump(loopKey);
        b.land(doneKey);
        return EResult.ok(DynUtil.regToValue(b.code(), b.load(outSlot, arrayDesc), type));
    }
}
