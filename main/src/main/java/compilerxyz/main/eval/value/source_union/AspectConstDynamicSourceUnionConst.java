package compilerxyz.main.eval.value.source_union;

import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.Type;
import compilerxyz.main.gen.AspectConstDynamic;

public record AspectConstDynamicSourceUnionConst(TypeSourceUnionConst type) implements AspectConstDynamic {

    @Override
    public Type aspectConstDynamicDynamicForm(ExprContext xx) {
        return type.union;
    }

    @Override
    public Type aspectConstDynamicRegisterForm(ExprContext xx) {
        return type;
    }
}
