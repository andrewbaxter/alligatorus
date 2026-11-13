package compilerxyz.main.eval.value.map;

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
import compilerxyz.main.eval.dynamic.JavaInternalName;
import compilerxyz.main.eval.dynamic.JavaMethodDescriptor;
import compilerxyz.main.eval.dynamic.JvmConstants;
import compilerxyz.main.eval.value.ConstHost;
import compilerxyz.main.gen.AspectHostCopyDynamic;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;
import java.util.Map;
import java.util.Set;
import org.objectweb.asm.Opcodes;

public record AspectHostCopyDynamicMapDynamic<K extends Type, V extends Type>(TypeMapDynamic<K, V> type)
        implements AspectHostCopyDynamic {

    @Override
    public EResult<CodeValue> aspectHostCopyDynamicCopy(ExprContext xx, QExprId loc, CodeValue host) {
        var erb = new Erb(loc);
        var hostOpt = erb.mustEr(DynUtil.materialize(xx, loc, type, host));
        if (hostOpt.optIsNone()) return erb.failed();
        var entrySlot = new BindingId();
        var iteratorSlot = new BindingId();
        var outSlot = new BindingId();
        var keySlot = new BindingId();
        var entryDesc = JavaDataDescriptor.fromInternalName(JavaInternalName.fromClass(Map.Entry.class));
        var keyAccess = new JavaBytecodeBuilder(loc);
        var key = TypeMapEntryDynamic.fieldReg(
                xx,
                keyAccess,
                keyAccess.load(entrySlot, entryDesc),
                type.entryType().keySpec());
        var keyCopyOpt = erb.mustEr(
                ConstHost.copy(xx, loc, type.keyType, DynUtil.regToValue(keyAccess.code(), key, type.keyType)));
        var valueAccess = new JavaBytecodeBuilder(loc);
        var value = TypeMapEntryDynamic.fieldReg(
                xx,
                valueAccess,
                valueAccess.load(entrySlot, entryDesc),
                type.entryType().valueSpec());
        var valueCopyOpt = erb.mustEr(
                ConstHost.copy(xx, loc, type.valueType, DynUtil.regToValue(valueAccess.code(), value, type.valueType)));
        if (keyCopyOpt.optIsNone() || valueCopyOpt.optIsNone()) return erb.failed();
        var keyRegOpt = erb.mustEr(DynUtil.materialize(xx, loc, type.keyType, keyCopyOpt.optUnwrap()));
        var valueRegOpt = erb.mustEr(DynUtil.materialize(xx, loc, type.valueType, valueCopyOpt.optUnwrap()));
        if (keyRegOpt.optIsNone() || valueRegOpt.optIsNone()) return erb.failed();
        var mapName = JavaInternalName.fromClass(TOrderedMap.class);
        var mapDesc = JavaDataDescriptor.fromInternalName(mapName);
        var setName = JavaInternalName.fromClass(Set.class);
        var iteratorName = JvmConstants.INTNAME_ITERATOR;
        var iteratorDesc = JavaDataDescriptor.fromJVMName(iteratorName);
        var loopKey = new JumpKey();
        var doneKey = new JumpKey();
        var b = new JavaBytecodeBuilder(loc);
        var source = b.reg(hostOpt.optUnwrap());
        b.store(outSlot, b.newInstance(mapName, JavaMethodDescriptor.fromConstructorParts(TList.of())));
        var entries = b.invokeVirtual(
                mapName,
                "entrySet",
                JavaMethodDescriptor.fromParts(JavaDataDescriptor.fromJVMName(setName), TList.of()),
                source);
        b.store(
                iteratorSlot,
                b.invokeInterface(
                        setName, "iterator", JavaMethodDescriptor.fromParts(iteratorDesc, TList.of()), entries));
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
        b.store(keySlot, b.reg(keyRegOpt.optUnwrap()));
        var valueReg = b.reg(valueRegOpt.optUnwrap());
        b.invokeVirtualVoid(
                mapName,
                "put",
                JavaMethodDescriptor.fromParts(
                        JavaDataDescriptor.DESC_VOID, TList.of(JvmConstants.DESC_OBJECT, JvmConstants.DESC_OBJECT)),
                b.load(outSlot, mapDesc),
                b.load(keySlot, keyRegOpt.optUnwrap().reg().desc),
                valueReg);
        b.jump(loopKey);
        b.land(doneKey);
        return EResult.ok(DynUtil.regToValue(b.code(), b.load(outSlot, mapDesc), type));
    }
}
