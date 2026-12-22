package compilerxyz.main.eval.value;

import compilerxyz.main.artifact.ArtifactExporter;
import compilerxyz.main.eval.BindingId;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.EvalContext;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.External;
import compilerxyz.main.eval.ExternalHost;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.aspect.AspectArtifactObjectConst;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JvmSort;
import compilerxyz.main.gen.GenAspectDynamicBoxed;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;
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

    public static AspectArtifactObjectConst artifactAspect(
            ExprContext xx,
            TList<Type> elementTypes,
            Function<TList<JavaDataDescriptor>, ArtifactExporter> packed,
            Supplier<ArtifactExporter> unpacked) {
        var descriptors = new TList<JavaDataDescriptor>(elementTypes.size());
        for (var elementType : elementTypes) {
            var dynamic = TypeForms.dynamicForm(xx, elementType);
            if (GenAspectDynamicBoxed.getMaybe(xx, dynamic).optIsNone()) {
                return new AspectArtifactObjectConst(unpacked.get());
            }
            descriptors.add(JvmSort.descriptor(xx, dynamic));
        }
        return new AspectArtifactObjectConst(packed.apply(descriptors));
    }

    public static EResult<CodeValue> loadExternal(
            ExprContext xx, QExprId loc, CodeValue cv, Type dynamicType, ExternalHost host) {
        if (cv.value().optIsNone()) {
            return EResult.err(loc, dynamicType.typeDesc() + "::toDynamic: CodeValue has no compile-time value");
        }
        var b = new JavaBytecodeBuilder(loc);
        var carryRes = b.addCode(loc, cv.code());
        if (carryRes.optIsSome()) return EResult.errs(carryRes.optUnwrap());
        var loaded = b.external(EvalContext.ExternalEntry.of(xx, new BindingId(), dynamicType, new External(host)));
        return EResult.ok(DynUtil.regToValue(xx, b.code(), loaded, dynamicType));
    }
}
