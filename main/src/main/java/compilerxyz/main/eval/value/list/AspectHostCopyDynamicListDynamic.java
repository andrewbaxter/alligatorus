package compilerxyz.main.eval.value.list;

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
import compilerxyz.main.eval.dynamic.JavaMethodDescriptor;
import compilerxyz.main.eval.value.ConstHost;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.gen.AspectHostCopyDynamic;
import compilerxyz.prelude.util.TList;
import org.objectweb.asm.Opcodes;

public record AspectHostCopyDynamicListDynamic<T extends Type>(TypeListDynamic<T> type)
        implements AspectHostCopyDynamic {
    @Override
    public EResult<CodeValue> aspectHostCopyDynamicCopy(ExprContext xx, QExprId loc, CodeValue host) {
        var erb = new Erb(loc);
        var hostOpt = erb.mustEr(DynUtil.materialize(xx, loc, type, host));
        if (hostOpt.optIsNone()) return erb.failed();
        var elementType = TypeForms.registerForm(xx, type.elementType);
        var elementDesc = type.elementDescriptor(xx);
        var storeDesc = type.storeDescriptor();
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
        b.store(outSlot, b.newInstance(type.storeName, JavaMethodDescriptor.fromConstructorParts(TList.of())));
        b.store(indexSlot, b.constInt(0));
        b.land(loopKey);
        var size =
                b.invokeVirtual(type.storeName, "size", TypeListDynamic.SIZE_DESCRIPTOR, b.load(sourceSlot, storeDesc));
        b.branch(Opcodes.IF_ICMPGE, doneKey, b.load(indexSlot, JavaDataDescriptor.DESC_INT), size);
        var raw = b.invokeVirtual(
                type.storeName,
                "get",
                type.getDescriptor(xx),
                b.load(sourceSlot, storeDesc),
                b.load(indexSlot, JavaDataDescriptor.DESC_INT));
        b.store(elementSlot, type.elementDecode(xx, b, raw));
        var copied = b.reg(copiedRegOpt.optUnwrap());
        b.invokeVirtualVoid(type.storeName, "add", type.addDescriptor(xx), b.load(outSlot, storeDesc), copied);
        b.store(
                indexSlot,
                b.op(
                        Opcodes.IADD,
                        JavaDataDescriptor.DESC_INT,
                        b.load(indexSlot, JavaDataDescriptor.DESC_INT),
                        b.constInt(1)));
        b.jump(loopKey);
        b.land(doneKey);
        return EResult.ok(DynUtil.regToValue(b.code(), b.load(outSlot, storeDesc), type));
    }
}
