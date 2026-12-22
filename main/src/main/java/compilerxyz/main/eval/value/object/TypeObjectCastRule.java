package compilerxyz.main.eval.value.object;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.eval.dynamic.CodeDynamicReg;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.EvalRootEmitter;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaStaticMethodRef;
import compilerxyz.main.eval.dynamic.TargetDynamic;

public sealed interface TypeObjectCastRule {

    boolean typeObjectCastRuleMatches(ExprContext xx, Type destType);

    EResult<CodeValue> typeObjectCastRuleApply(ExprContext xx, QExprId loc, CodeValue cv, Type destType);

    record RestampToIdentity(Unique identity) implements TypeObjectCastRule {
        @Override
        public boolean typeObjectCastRuleMatches(ExprContext xx, Type destType) {
            return destType.typeAspect(xx, identity).optIsSome();
        }

        @Override
        public EResult<CodeValue> typeObjectCastRuleApply(ExprContext xx, QExprId loc, CodeValue cv, Type destType) {
            return DynUtil.consumeThenRestamp(xx, loc, cv, destType);
        }
    }

    record InvokeStaticWithContextByDestIdentity(Unique identity, JavaStaticMethodRef method)
            implements TypeObjectCastRule {
        @Override
        public boolean typeObjectCastRuleMatches(ExprContext xx, Type destType) {
            return destType.typeAspect(xx, identity).optIsSome();
        }

        @Override
        public EResult<CodeValue> typeObjectCastRuleApply(ExprContext xx, QExprId loc, CodeValue cv, Type destType) {
            CodeDynamicReg source;
            switch (DynUtil.valueReg(xx, loc, cv)) {
                case EResult.Ok<CodeDynamicReg> result -> source = result.value();
                case EResult.Failed<CodeDynamicReg> result -> {
                    return result.failedReerr();
                }
            }
            var b = new JavaBytecodeBuilder(loc);
            var xxReg = b.getStatic(
                    TargetDynamic.evalRootOf(xx),
                    EvalRootEmitter.EXPR_CONTEXT_FIELD,
                    EvalRootEmitter.DESC_EXPR_CONTEXT);
            var out = b.invokeStatic(method, xxReg, b.reg(source));
            return EResult.ok(DynUtil.regToValue(xx, b.code(), out, destType));
        }
    }
}
