package compilerxyz.main.gen;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.aspect.Aspect;
import compilerxyz.prelude.annotations.BuiltinFull;

@BuiltinFull(uniqueId = 1122L, identityId = 4122L)
public interface AspectFieldTypeValue extends Aspect {
    EResult<CodeValue> aspectFieldTypeValueField(ExprContext xx, QExprId loc, CodeValue typeValue, ConstKey key);
}
