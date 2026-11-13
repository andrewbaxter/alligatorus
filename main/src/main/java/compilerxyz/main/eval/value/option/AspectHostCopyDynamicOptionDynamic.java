package compilerxyz.main.eval.value.option;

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
import compilerxyz.prelude.util.Opt;
import org.objectweb.asm.Opcodes;

public record AspectHostCopyDynamicOptionDynamic<T extends Type>(TypeOptionDynamic<T> type)
        implements AspectHostCopyDynamic {
    @Override
    public EResult<CodeValue> aspectHostCopyDynamicCopy(ExprContext xx, QExprId loc, CodeValue host) {
        var erb = new Erb(loc);
        var hostOpt = erb.mustEr(DynUtil.materialize(xx, loc, type, host));
        if (hostOpt.optIsNone()) return erb.failed();
        var union = new AspectUnionOptionDynamic<>(type);
        var desc = JvmSort.descriptor(xx, type);
        var slot = new BindingId();
        var testLoad = new JavaBytecodeBuilder(loc);
        var isSomeOpt = erb.mustEr(union.aspectUnionTest(
                xx, loc, DynUtil.regToValue(testLoad.code(), testLoad.load(slot, desc), type), 0));
        var extractLoad = new JavaBytecodeBuilder(loc);
        var payloadOpt = erb.mustEr(union.aspectUnionExtract(
                xx, loc, DynUtil.regToValue(extractLoad.code(), extractLoad.load(slot, desc), type), 0));
        if (isSomeOpt.optIsNone() || payloadOpt.optIsNone()) return erb.failed();
        var elementType = TypeForms.registerForm(xx, type.elementType);
        var copiedOpt = erb.mustEr(ConstHost.copy(xx, loc, elementType, payloadOpt.optUnwrap()));
        if (copiedOpt.optIsNone()) return erb.failed();
        var isSomeRegOpt = erb.mustEr(DynUtil.materialize(xx, loc, isSomeOpt.optUnwrap()));
        var copiedRegOpt = erb.mustEr(DynUtil.materialize(xx, loc, elementType, copiedOpt.optUnwrap()));
        if (isSomeRegOpt.optIsNone() || copiedRegOpt.optIsNone()) return erb.failed();
        var doneKey = new JumpKey();
        var b = new JavaBytecodeBuilder(loc);
        b.store(slot, b.reg(hostOpt.optUnwrap()));
        b.branch(Opcodes.IFEQ, doneKey, b.reg(isSomeRegOpt.optUnwrap()));
        var made = type.optionDynamicConstruct(xx, loc, Opt.some(b.reg(copiedRegOpt.optUnwrap())));
        b.store(slot, b.reg(made));
        b.jump(doneKey);
        b.land(doneKey);
        return EResult.ok(DynUtil.regToValue(b.code(), b.load(slot, desc), type));
    }
}
