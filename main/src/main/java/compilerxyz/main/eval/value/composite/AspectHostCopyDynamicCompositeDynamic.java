package compilerxyz.main.eval.value.composite;

import compilerxyz.main.eval.BindingId;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.dynamic.CodeDynamicReg;
import compilerxyz.main.eval.dynamic.CompositeClassEmitter;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JavaMethodDescriptor;
import compilerxyz.main.eval.value.ConstHost;
import compilerxyz.main.gen.AspectHostCopyDynamic;
import compilerxyz.prelude.util.TList;

public record AspectHostCopyDynamicCompositeDynamic(TypeCompositeDynamic type) implements AspectHostCopyDynamic {
    @Override
    public EResult<CodeValue> aspectHostCopyDynamicCopy(ExprContext xx, QExprId loc, CodeValue host) {
        var erb = new Erb(loc);
        var hostOpt = erb.mustEr(DynUtil.materialize(xx, loc, type, host));
        if (hostOpt.optIsNone()) return erb.failed();
        var klass = type.klass(xx);
        var desc = JavaDataDescriptor.fromInternalName(klass);
        var sortedTypes = type.slotSort(xx).sortedTypes();
        var sourceSlot = new BindingId();
        var outSlot = new BindingId();
        var copies = new TList<CodeDynamicReg>(sortedTypes.size());
        for (int i = 0; i < sortedTypes.size(); i++) {
            var slotType = sortedTypes.get(i);
            var access = new JavaBytecodeBuilder(loc);
            var part = CompositeClassEmitter.slotRead(
                    access,
                    klass,
                    CompositeClassEmitter.slotFieldName(i),
                    CompositeClassEmitter.slotDescriptor(xx, slotType),
                    access.load(sourceSlot, desc));
            var copiedOpt =
                    erb.mustEr(ConstHost.copy(xx, loc, slotType, DynUtil.regToValue(access.code(), part, slotType)));
            if (copiedOpt.optIsNone()) continue;
            var copiedRegOpt = erb.mustEr(DynUtil.materialize(xx, loc, slotType, copiedOpt.optUnwrap()));
            if (copiedRegOpt.optIsSome()) copies.add(copiedRegOpt.optUnwrap());
        }
        if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
        var b = new JavaBytecodeBuilder(loc);
        b.store(sourceSlot, b.reg(hostOpt.optUnwrap()));
        b.store(outSlot, b.newInstance(klass, JavaMethodDescriptor.VOID_NOARGS, new TList<>()));
        for (int i = 0; i < sortedTypes.size(); i++) {
            var copied = b.reg(copies.get(i));
            CompositeClassEmitter.slotWrite(
                    b,
                    klass,
                    CompositeClassEmitter.slotFieldName(i),
                    CompositeClassEmitter.slotDescriptor(xx, sortedTypes.get(i)),
                    b.load(outSlot, desc),
                    copied);
        }
        return EResult.ok(DynUtil.regToValue(b.code(), b.load(outSlot, desc), type));
    }
}
