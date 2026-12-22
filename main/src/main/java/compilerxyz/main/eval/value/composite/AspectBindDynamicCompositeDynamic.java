package compilerxyz.main.eval.value.composite;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.dynamic.BindSubDynamic;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.gen.AspectBindDynamic;
import compilerxyz.prelude.util.Opt;

public record AspectBindDynamicCompositeDynamic(TypeCompositeDynamic type) implements AspectBindDynamic {
    @Override
    public EResult<Opt<BindSubDynamic>> aspectBindDynamicBindDynamic(ExprContext xx, QExprId loc, CodeValue cv) {
        return switch (type.instantiate(xx, loc, cv)) {
            case EResult.Ok<CodeValue> result -> DynUtil.bindDynamicDefault(xx, loc, result.value());
            case EResult.Failed<CodeValue> result -> result.failedReerr();
        };
    }
}
