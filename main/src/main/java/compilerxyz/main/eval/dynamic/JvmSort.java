package compilerxyz.main.eval.dynamic;

import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.value.hosted.TypeHostedConst;
import compilerxyz.main.gen.GenAspectDynamic;

public final class JvmSort {
    private JvmSort() {}

    public static JavaDataDescriptor descriptor(ExprContext xx, Type type) {
        return GenAspectDynamic.getMaybe(xx, TypeHostedConst.of(xx, type))
                .optUnwrap()
                .aspectDynamicJvmClass(xx);
    }
}
