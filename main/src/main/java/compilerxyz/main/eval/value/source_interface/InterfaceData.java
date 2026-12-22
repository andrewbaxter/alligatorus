package compilerxyz.main.eval.value.source_interface;

import compilerxyz.main.artifact.ArtifactSupport;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.eval.value.function.TypeMethodDynamic;
import compilerxyz.main.eval.value.object.ObjectAspectSource;
import compilerxyz.main.eval.value.object.TypeObjectDynamic;
import compilerxyz.main.gen.GenType;
import compilerxyz.prelude.util.IList;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;

public final class InterfaceData {
    public static Type dynamicType() {
        return GenType.dynamicType();
    }

    public final Opt<String> description;
    public final boolean isAspect;
    public final Opt<Unique> aspectId;
    public final IList<InterfaceMethodData> methods;

    public final Opt<TypeObjectDynamic> builtinType;

    public InterfaceData(
            Opt<String> description,
            boolean isAspect,
            Opt<Unique> aspectId,
            IList<InterfaceMethodData> methods,
            Opt<TypeObjectDynamic> builtinType) {
        this.description = description;
        this.isAspect = isAspect;
        this.aspectId = aspectId;
        this.methods = methods;
        this.builtinType = builtinType;
    }

    public static InterfaceData ofBuiltinType(TypeObjectDynamic type) {
        var aspSrcOpt = type.aspectSource();
        if (aspSrcOpt.optIsNone()) {
            throw new IllegalStateException(type.typeDesc() + "::ofBuiltinType: missing aspect source");
        }
        ObjectAspectSource.Static staticSrc;
        switch (aspSrcOpt.optUnwrap()) {
            case ObjectAspectSource.Static objectAspectSource -> staticSrc = objectAspectSource;
            case ObjectAspectSource.FromInterfaceData objectAspectSource ->
                throw new IllegalStateException(type.typeDesc() + "::ofBuiltinType: missing static aspect source");
        }
        var methods = new TList<InterfaceMethodData>();
        for (var m : type.methods()) {
            var mt = MustCast.mustCast(TypeMethodDynamic.class, m.funcType());
            methods.add(new InterfaceMethodData(
                    new ConstKey.Str(m.langName()),
                    mt.arg(),
                    mt.ret(),
                    Opt.none(),
                    mt.methodName(),
                    mt.descriptor(),
                    Opt.none(),
                    Opt.none(),
                    new ArtifactSupport.ArtifactIdHolder()));
        }
        return new InterfaceData(
                Opt.some(type.typeDesc()),
                !staticSrc.identity().equals(staticSrc.id()),
                Opt.some(staticSrc.id()),
                IList.from(methods),
                Opt.some(type));
    }
}
