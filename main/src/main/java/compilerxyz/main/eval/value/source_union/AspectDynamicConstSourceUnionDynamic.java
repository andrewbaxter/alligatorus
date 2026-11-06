package compilerxyz.main.eval.value.source_union;

import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.Type;
import compilerxyz.main.gen.AspectDynamicConst;

public record AspectDynamicConstSourceUnionDynamic(TypeSourceUnionDynamic type) implements AspectDynamicConst {

    @Override
    public Type aspectDynamicConstConstForm(ExprContext xx) {
        return new TypeSourceUnionConst(type);
    }
}
