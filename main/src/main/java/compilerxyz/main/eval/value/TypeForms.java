package compilerxyz.main.eval.value;

import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.aspect.AspectLookup;
import compilerxyz.main.eval.value.composite.TypeCompositeDynamic;
import compilerxyz.main.gen.GenAspectConstDynamic;
import compilerxyz.main.gen.GenAspectDynamic;
import compilerxyz.main.gen.GenAspectDynamicConst;
import compilerxyz.main.gen.GenTrivialIdentityAspects;

public final class TypeForms {
    private TypeForms() {}

    public static Type constForm(ExprContext xx, Type type) {
        var aspect = GenAspectDynamicConst.getMaybe(xx, type);
        return aspect.optIsSome() ? aspect.optUnwrap().aspectDynamicConstConstForm(xx) : type;
    }

    public static Type registerForm(ExprContext xx, Type type) {
        if (GenAspectDynamic.getMaybe(xx, type).optIsSome()) return type;
        var dynamic = dynamicForm(xx, type);
        if (AspectLookup.getMaybe(
                        xx,
                        dynamic,
                        GenTrivialIdentityAspects.TYPE_COMPOSITE_DYNAMIC_IDENTITY,
                        TypeCompositeDynamic.class)
                .optIsSome()) {
            return dynamic;
        }
        return type;
    }

    public static Type dynamicForm(ExprContext xx, Type type) {
        var aspect = GenAspectConstDynamic.getMaybe(xx, type);
        return aspect.optIsSome() ? aspect.optUnwrap().aspectConstDynamicDynamicForm(xx) : type;
    }
}
