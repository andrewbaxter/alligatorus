package compilerxyz.main.eval.value.list;

import compilerxyz.main.eval.BindingId;
import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.JumpKey;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.binding.BindingIteratorIndexed;
import compilerxyz.main.eval.dynamic.CodeDynamic;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JvmSort;
import compilerxyz.main.eval.value.ValueDynamic;
import compilerxyz.main.gen.AspectDropDynamic;
import compilerxyz.main.gen.GenAspectDropDynamic;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.TList;
import org.objectweb.asm.Opcodes;

public record AspectDropDynamicListDynamic<T extends Type>(TypeListDynamic<T> type) implements AspectDropDynamic {
    @Override
    public EResult<CodeValue> aspectDropDynamicDrop(ExprContext xx, QExprId loc, CodeValue cv) {
        var erb = new Erb(loc);
        var elemDropOpt = erb.mustEr(GenAspectDropDynamic.get(xx, loc, type.elementType));
        if (elemDropOpt.optIsNone()) return erb.failed();
        var elemDrop = elemDropOpt.optUnwrap();
        var vd = MustCast.mustCast(ValueDynamic.class, cv.value().optUnwrap().valueUnderlying());
        var elementSlot = new BindingId();
        var slots = new BindingIteratorIndexed(new BindingId(), new BindingId());
        var elementLoad = new JavaBytecodeBuilder(loc);
        var elementCv = DynUtil.regToValue(
                xx,
                elementLoad.code(),
                elementLoad.load(elementSlot, JvmSort.descriptor(xx, type.elementType)),
                type.elementType);
        var elemDropCodeOpt = erb.mustEr(elemDrop.aspectDropDynamicDrop(xx, loc, elementCv));
        if (elemDropCodeOpt.optIsNone()) return erb.failed();
        var bodyOpt = erb.mustEr(xx.target.targetSeq(
                loc,
                TList.of(
                        Code.target(CodeDynamic.MEMBER, elementLoad.code()),
                        elemDropCodeOpt.optUnwrap().code())));
        if (bodyOpt.optIsNone()) return erb.failed();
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
        var loopErrs = b.addCode(loc, bodyOpt.optUnwrap());
        if (loopErrs.optIsSome()) return EResult.errs(loopErrs.optUnwrap());
        var next = b.op(
                Opcodes.IADD,
                JavaDataDescriptor.DESC_INT,
                b.load(slots.indexSlot(), JavaDataDescriptor.DESC_INT),
                b.constInt(1));
        b.store(slots.indexSlot(), next);
        b.jump(loopKey);
        b.land(doneKey);
        return EResult.ok(new CodeValue(Code.target(CodeDynamic.MEMBER, b.code()), EvalOutcome.NO_VALUE));
    }
}
