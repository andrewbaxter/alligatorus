package compilerxyz.main.eval.value;

import compilerxyz.main.artifact.ArtifactExporter;
import compilerxyz.main.eval.BindingId;
import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.EvalContext;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.External;
import compilerxyz.main.eval.ExternalHost;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.aspect.AspectArtifactObjectConst;
import compilerxyz.main.eval.dynamic.CodeDynamicReg;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaBytecodeReg;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JvmSort;
import compilerxyz.main.gen.GenAspectDynamicBoxed;
import compilerxyz.main.gen.GenAspectLift;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;

public final class ConstHost {
    private ConstHost() {}

    public static <K, V> TOrderedMap<K, V> hostMap(TList<K> keys, TList<V> values) {
        var out = ConstHost.<K, V>hostMap(keys.size());
        for (int i = 0; i < keys.size(); i++) out.put(keys.get(i), values.get(i));
        return out;
    }

    public static <K, V> TOrderedMap<K, V> hostMap(int capacity) {
        return new TOrderedMap<>(capacity);
    }

    public static Opt<JavaDataDescriptor> packedDescriptor(ExprContext xx, Type elementType) {
        var dynamic = TypeForms.dynamicForm(xx, elementType);
        if (GenAspectDynamicBoxed.getMaybe(xx, dynamic).optIsNone()) return Opt.none();
        return Opt.some(JvmSort.descriptor(xx, dynamic));
    }

    public static AspectArtifactObjectConst artifactAspect(
            ExprContext xx,
            TList<Type> elementTypes,
            Function<TList<JavaDataDescriptor>, ArtifactExporter> packed,
            Supplier<ArtifactExporter> unpacked) {
        var descriptors = new TList<JavaDataDescriptor>(elementTypes.size());
        for (var elementType : elementTypes) {
            switch (packedDescriptor(xx, elementType)) {
                case Opt.Some<JavaDataDescriptor> opt -> descriptors.add(opt.value());
                case Opt.None<JavaDataDescriptor> opt -> {
                    return new AspectArtifactObjectConst(unpacked.get());
                }
            }
        }
        return new AspectArtifactObjectConst(packed.apply(descriptors));
    }

    public static EResult<CodeValue> loadExternal(
            ExprContext xx, QExprId loc, CodeValue cv, Type dynamicType, ExternalHost host) {
        return loadExternalThen(xx, loc, cv, dynamicType, host, (b, loaded) -> loaded);
    }

    public static EResult<CodeValue> loadDataCopy(
            ExprContext xx,
            QExprId loc,
            CodeValue cv,
            Type dynamicType,
            Object data,
            BiFunction<JavaBytecodeBuilder, JavaBytecodeReg, JavaBytecodeReg> copy) {
        return loadExternalThen(xx, loc, cv, dynamicType, new ExternalHost.Data(data), copy);
    }

    private static EResult<CodeValue> loadExternalThen(
            ExprContext xx,
            QExprId loc,
            CodeValue cv,
            Type dynamicType,
            ExternalHost host,
            BiFunction<JavaBytecodeBuilder, JavaBytecodeReg, JavaBytecodeReg> then) {
        if (cv.value().optIsNone()) {
            return EResult.err(loc, dynamicType.typeDesc() + "::toDynamic: CodeValue has no compile-time value");
        }
        var b = new JavaBytecodeBuilder(loc);
        var carryRes = b.addCode(loc, cv.code());
        if (carryRes.optIsSome()) return EResult.errs(carryRes.optUnwrap());
        var loaded = b.external(EvalContext.ExternalEntry.of(xx, new BindingId(), dynamicType, new External(host)));
        return EResult.ok(DynUtil.regToValue(b.code(), then.apply(b, loaded), dynamicType));
    }

    public static EResult<CodeValue> elementDynamic(ExprContext xx, QExprId loc, Type dynamicType, Object data) {
        var erb = new Erb(loc);
        var liftOpt = erb.mustEr(GenAspectLift.get(xx, loc, dynamicType));
        if (liftOpt.optIsNone()) return erb.failed();
        var constOpt = erb.mustEr(liftOpt.optUnwrap().aspectLiftLift(xx, loc, data));
        if (constOpt.optIsNone()) return erb.failed();
        var constCv = new CodeValue(Code.none(loc), EvalOutcome.ofValue(constOpt.optUnwrap()));
        var convertedOpt = erb.mustEr(Eval.typecheckConvert(xx, loc, dynamicType, constCv));
        if (convertedOpt.optIsNone()) return erb.failed();
        return DynUtil.materializeValue(xx, loc, convertedOpt.optUnwrap());
    }

    public static EResult<CodeDynamicReg> elementRegister(ExprContext xx, QExprId loc, Type dynamicType, Object data) {
        return switch (elementDynamic(xx, loc, dynamicType, data)) {
            case EResult.Ok<CodeValue> result -> DynUtil.valueReg(xx, loc, result.value());
            case EResult.Failed<CodeValue> result -> result.failedReerr();
        };
    }
}
