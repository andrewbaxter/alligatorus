package compilerxyz.main.eval.value.option;

import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.gen.AspectDynamic;

public record AspectDynamicOptionSpecializedDynamic<T extends Type>(TypeOptionSpecializedDynamic<T> type)
        implements AspectDynamic {
    @Override
    public JavaDataDescriptor aspectDynamicJvmClass(ExprContext xx) {
        return type.storeDescriptor();
    }
}
