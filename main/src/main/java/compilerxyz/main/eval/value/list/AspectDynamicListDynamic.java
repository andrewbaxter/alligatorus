package compilerxyz.main.eval.value.list;

import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.gen.AspectDynamic;

public record AspectDynamicListDynamic<T extends Type>(TypeListDynamic<T> type) implements AspectDynamic {

    @Override
    public JavaDataDescriptor aspectDynamicJvmClass(ExprContext xx) {
        return JavaDataDescriptor.fromInternalName(type.storeName);
    }
}
