package compilerxyz.main.eval.value.map;

import compilerxyz.main.eval.BindingId;
import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.ExprErr;
import compilerxyz.main.eval.JumpKey;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.CodeDynamic;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JavaInternalName;
import compilerxyz.main.eval.dynamic.JavaMethodDescriptor;
import compilerxyz.main.eval.dynamic.JvmConstants;
import compilerxyz.main.eval.value.ValueDynamic;
import compilerxyz.main.gen.AspectDropDynamic;
import compilerxyz.main.gen.GenAspectDropDynamic;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;
import java.util.Map;
import java.util.Set;
import org.objectweb.asm.Opcodes;

public record AspectDropDynamicMapDynamic<K extends Type, V extends Type>(TypeMapDynamic<K, V> type)
        implements AspectDropDynamic {

    @Override
    public EResult<CodeValue> aspectDropDynamicDrop(ExprContext xx, QExprId loc, CodeValue cv) {
        var keyDropOpt = GenAspectDropDynamic.getMaybe(xx, type.keyType);
        var valDropOpt = GenAspectDropDynamic.getMaybe(xx, type.valueType);
        var vd = MustCast.mustCast(ValueDynamic.class, cv.value().optUnwrap().valueUnderlying());
        var entrySlot = new BindingId();
        var iteratorSlot = new BindingId();
        var entryClassName = JavaInternalName.fromClass(Map.Entry.class);
        var entryDesc = JavaDataDescriptor.fromInternalName(entryClassName);

        var body = new JavaBytecodeBuilder(loc);
        var dropErrors = new TList<ExprErr>();
        if (keyDropOpt.optIsSome()) {
            var access = new JavaBytecodeBuilder(loc);
            var key = TypeMapEntryDynamic.fieldReg(
                    xx,
                    access,
                    access.load(entrySlot, entryDesc),
                    type.entryType().keySpec());
            switch (keyDropOpt
                    .optUnwrap()
                    .aspectDropDynamicDrop(xx, loc, DynUtil.regToValue(xx, access.code(), key, type.keyType))) {
                case EResult.Ok<CodeValue> result -> {
                    body.add(access.code());
                    var r = body.addCode(loc, result.value().code());
                    if (r.optIsSome()) dropErrors.addAll(r.optUnwrap());
                }
                case EResult.Failed<CodeValue> result -> dropErrors.addAll(result.failedErrors());
            }
        }
        if (valDropOpt.optIsSome()) {
            var access = new JavaBytecodeBuilder(loc);
            var val = TypeMapEntryDynamic.fieldReg(
                    xx,
                    access,
                    access.load(entrySlot, entryDesc),
                    type.entryType().valueSpec());
            switch (valDropOpt
                    .optUnwrap()
                    .aspectDropDynamicDrop(xx, loc, DynUtil.regToValue(xx, access.code(), val, type.valueType))) {
                case EResult.Ok<CodeValue> result -> {
                    body.add(access.code());
                    var r = body.addCode(loc, result.value().code());
                    if (r.optIsSome()) dropErrors.addAll(r.optUnwrap());
                }
                case EResult.Failed<CodeValue> result -> dropErrors.addAll(result.failedErrors());
            }
        }
        if (!dropErrors.isEmpty()) return EResult.errs(dropErrors);

        var mapName = JavaInternalName.fromClass(TOrderedMap.class);
        var setName = JavaInternalName.fromClass(Set.class);
        var iteratorName = JvmConstants.INTNAME_ITERATOR;
        var entrySetMethod = JavaMethodDescriptor.fromParts(JavaDataDescriptor.fromJVMName(setName), TList.of());
        var iterMethod = JavaMethodDescriptor.fromParts(JavaDataDescriptor.fromJVMName(iteratorName), TList.of());
        var setup = new JavaBytecodeBuilder(loc);
        var entries = setup.invokeVirtual(mapName, "entrySet", entrySetMethod, DynUtil.sourceReg(xx, setup, vd));
        var iteratorSetup = setup.code(setup.invokeInterface(setName, "iterator", iterMethod, entries));

        var iteratorDesc = JavaDataDescriptor.fromJVMName(iteratorName);
        var loopKey = new JumpKey();
        var doneKey = new JumpKey();
        var b = new JavaBytecodeBuilder(loc);
        b.add(iteratorSetup.code());
        b.store(iteratorSlot, iteratorSetup.reg());
        b.land(loopKey);
        var hasNext = b.invokeInterface(
                iteratorName,
                "hasNext",
                JavaMethodDescriptor.fromParts(JavaDataDescriptor.DESC_BOOL, TList.of()),
                b.load(iteratorSlot, iteratorDesc));
        b.branch(Opcodes.IFEQ, doneKey, hasNext);
        var raw = b.invokeInterface(
                iteratorName,
                "next",
                JavaMethodDescriptor.fromParts(JvmConstants.DESC_OBJECT, TList.of()),
                b.load(iteratorSlot, iteratorDesc));
        b.store(entrySlot, type.entryDecode().elementDecode(b, raw));
        var bodyErrs = b.addCode(loc, Code.target(CodeDynamic.MEMBER, body.code()));
        if (bodyErrs.optIsSome()) return EResult.errs(bodyErrs.optUnwrap());
        b.jump(loopKey);
        b.land(doneKey);
        return EResult.ok(new CodeValue(Code.target(CodeDynamic.MEMBER, b.code()), EvalOutcome.NO_VALUE));
    }
}
