package compilerxyz.main.eval.value.map;

import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.Type;
import compilerxyz.main.gen.AspectConstDynamic;

public record AspectConstDynamicMapConst<K extends Type, V extends Type>(TypeMapConst<K, V> type)
        implements AspectConstDynamic {

    @Override
    public Type aspectConstDynamicDynamicForm(ExprContext xx) {
        return type.dynamicPair(xx);
    }

    @Override
    public Type aspectConstDynamicRegisterForm(ExprContext xx) {
        return type;
    }
}
