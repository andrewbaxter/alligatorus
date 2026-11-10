package compilerxyz.main.eval.value.list;

import compilerxyz.main.eval.BindingId;
import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.JumpKey;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.binding.BindingIteratorIndexed;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JvmSort;
import compilerxyz.main.gen.AspectDropDynamic;
import compilerxyz.main.gen.GenAspectDropDynamic;
import compilerxyz.prelude.util.TList;
import org.objectweb.asm.Opcodes;

public record AspectDropDynamicListDynamic<T extends Type>(TypeListDynamic<T> type) implements AspectDropDynamic {
    @Override
    public EResult<Code> aspectDropDynamicDrop(ExprContext xx, QExprId loc, CodeValue cv) {
        var elemDropRes = GenAspectDropDynamic.get(xx, loc, type.elementType);
        if (elemDropRes.hasErrors()) return elemDropRes.reerr();
        var elemDrop = elemDropRes.requireValue("TypeListDynamic::drop element AspectDropDynamic");
        var vdOpt = DynUtil.runtimeValue(cv);
        if (vdOpt.optIsNone()) {
            throw new IllegalStateException("TypeListDynamic::drop: a list register has no runtime value");
        }
        var vd = vdOpt.optUnwrap();
        var elementSlot = new BindingId();
        var slots = new BindingIteratorIndexed(new BindingId(), new BindingId());
        var elementLoad = new JavaBytecodeBuilder(loc);
        var elementCv = DynUtil.regToValue(
                elementLoad.code(),
                elementLoad.load(elementSlot, JvmSort.descriptor(xx, type.elementType)),
                type.elementType);
        var elemDropCodeRes = elemDrop.aspectDropDynamicDrop(xx, loc, elementCv);
        if (elemDropCodeRes.hasErrors()) return elemDropCodeRes.reerr();
        var bodyRes = xx.target.targetSeq(
                loc,
                TList.of(
                        Code.target(elementLoad.code()),
                        elemDropCodeRes.requireValue("TypeListDynamic::drop element drop")));
        if (bodyRes.hasErrors()) return bodyRes.reerr();
        var bind = new JavaBytecodeBuilder(loc);
        var list = bind.load(slots.baseSlot(), type.storeDescriptor());
        var index = bind.load(slots.indexSlot(), JavaDataDescriptor.DESC_INT);
        var raw = bind.invokeVirtual(type.storeName, "get", type.getDescriptor(xx), list, index);
        bind.store(elementSlot, type.elementDecode(xx, bind, raw));
        var b = new JavaBytecodeBuilder(loc);
        b.store(slots.baseSlot(), DynUtil.sourceReg(xx, b, vd));
        var loopKey = new JumpKey();
        var doneKey = new JumpKey();
        b.store(slots.indexSlot(), b.constInt(0));
        b.land(loopKey);
        var loopIndex = b.load(slots.indexSlot(), JavaDataDescriptor.DESC_INT);
        var loopList = b.load(slots.baseSlot(), type.storeDescriptor());
        var size = b.invokeVirtual(type.storeName, "size", TypeListDynamic.SIZE_DESCRIPTOR, loopList);
        b.branch(Opcodes.IF_ICMPGE, doneKey, loopIndex, size);
        b.add(bind.code());
        var loopErrs = b.addCode(loc, bodyRes.requireValue("body"));
        if (loopErrs.optIsSome()) return EResult.errs(loopErrs.optUnwrap());
        var next = b.op(
                Opcodes.IADD,
                JavaDataDescriptor.DESC_INT,
                b.load(slots.indexSlot(), JavaDataDescriptor.DESC_INT),
                b.constInt(1));
        b.store(slots.indexSlot(), next);
        b.jump(loopKey);
        b.land(doneKey);
        return EResult.ok(Code.target(b.code()));
    }
}
