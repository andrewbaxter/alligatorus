package compilerxyz.main.eval.value.eresult;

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
import compilerxyz.main.eval.dynamic.JvmSort;
import compilerxyz.main.eval.value.ConstHost;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.gen.AspectHostCopyDynamic;
import compilerxyz.main.gen.GenCodegenDescriptors;
import org.objectweb.asm.Opcodes;

public record AspectHostCopyDynamicEResultDynamic<T extends Type>(TypeEResultDynamic<T> type)
        implements AspectHostCopyDynamic {
    @Override
    public EResult<CodeValue> aspectHostCopyDynamicCopy(ExprContext xx, QExprId loc, CodeValue host) {
        var erb = new Erb(loc);
        var hostOpt = erb.mustEr(DynUtil.materialize(xx, loc, type, host));
        if (hostOpt.optIsNone()) return erb.failed();
        var union = new AspectUnionEResultDynamic<>(type);
        var desc = JvmSort.descriptor(xx, type);
        var slot = new BindingId();
        var testLoad = new JavaBytecodeBuilder(loc);
        var isOkOpt = erb.mustEr(union.aspectUnionTest(
                xx, loc, DynUtil.regToValue(testLoad.code(), testLoad.load(slot, desc), type), 0));
        var extractLoad = new JavaBytecodeBuilder(loc);
        var payloadOpt = erb.mustEr(union.aspectUnionExtract(
                xx, loc, DynUtil.regToValue(extractLoad.code(), extractLoad.load(slot, desc), type), 0));
        if (isOkOpt.optIsNone() || payloadOpt.optIsNone()) return erb.failed();
        var elementType = TypeForms.registerForm(xx, type.elementType);
        var copiedOpt = erb.mustEr(ConstHost.copy(xx, loc, elementType, payloadOpt.optUnwrap()));
        if (copiedOpt.optIsNone()) return erb.failed();
        var isOkRegOpt = erb.mustEr(DynUtil.materialize(xx, loc, isOkOpt.optUnwrap()));
        var copiedRegOpt = erb.mustEr(DynUtil.materialize(xx, loc, elementType, copiedOpt.optUnwrap()));
        if (isOkRegOpt.optIsNone() || copiedRegOpt.optIsNone()) return erb.failed();
        var doneKey = new JumpKey();
        var b = new JavaBytecodeBuilder(loc);
        b.store(slot, b.reg(hostOpt.optUnwrap()));
        b.branch(Opcodes.IFEQ, doneKey, b.reg(isOkRegOpt.optUnwrap()));
        b.store(slot, b.invokeStatic(GenCodegenDescriptors.E_RESULT_OK, b.reg(copiedRegOpt.optUnwrap())));
        b.jump(doneKey);
        b.land(doneKey);
        return EResult.ok(DynUtil.regToValue(b.code(), b.load(slot, desc), type));
    }
}
