package compilerxyz.main.eval.value.constkey;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.gen.AspectOperatorBitNot;
import compilerxyz.main.gen.AspectOperatorNe;
import compilerxyz.main.gen.GenAspectOperatorBitNot;

public final class AspectOperatorNeConstkey implements AspectOperatorNe {
    public static final AspectOperatorNeConstkey INSTANCE = new AspectOperatorNeConstkey();

    private AspectOperatorNeConstkey() {}

    @Override
    public EResult<CodeValue> aspectOperatorNeNe(ExprContext xx, QExprId loc, CodeValue base, CodeValue reference) {
        CodeValue eq;
        switch (AspectOperatorEqConstkey.INSTANCE.aspectOperatorEqEq(xx, loc, base, reference)) {
            case EResult.Ok<CodeValue> result -> eq = result.value();
            case EResult.Failed<CodeValue> result -> {
                return result.failedReerr();
            }
        }
        AspectOperatorBitNot bitNot;
        switch (GenAspectOperatorBitNot.get(xx, loc, eq.value().optUnwrap().valueType())) {
            case EResult.Ok<AspectOperatorBitNot> result -> bitNot = result.value();
            case EResult.Failed<AspectOperatorBitNot> result -> {
                return result.failedReerr();
            }
        }
        return bitNot.aspectOperatorBitNotBitNot(xx, loc, eq);
    }
}
