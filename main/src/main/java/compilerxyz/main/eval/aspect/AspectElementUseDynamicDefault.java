package compilerxyz.main.eval.aspect;

import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.value.ValueDynamicSource;
import compilerxyz.main.gen.AspectElementUseDynamic;

public record AspectElementUseDynamicDefault(Type type) implements AspectElementUseDynamic {
    @Override
    public EResult<CodeValue> aspectElementUseDynamicElementUseDynamic(
            ExprContext xx, QExprId loc, ValueDynamicSource source, Code carry) {
        return EResult.ok(new CodeValue(carry, EvalOutcome.ofValue(DynUtil.valueFromSource(xx, type, source))));
    }
}
