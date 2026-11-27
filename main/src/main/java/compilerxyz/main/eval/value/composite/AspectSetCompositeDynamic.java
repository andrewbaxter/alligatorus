package compilerxyz.main.eval.value.composite;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.value.ValueDynamic;
import compilerxyz.main.eval.value.record.AspectSetRecord;
import compilerxyz.main.gen.AspectSet;

public record AspectSetCompositeDynamic(TypeCompositeDynamic type) implements AspectSet {

    @Override
    public EResult<CodeValue> aspectSetSet(ExprContext xx, QExprId loc, CodeValue base, CodeValue value) {
        return switch (base.value().optUnwrap()) {
            case ValueDynamic baseValue -> DynUtil.dynamicSet(xx, loc, base, value);
            case ValueCompositeDynamic baseValue -> AspectSetRecord.setFieldwise(xx, loc, base, value);
            default ->
                throw new IllegalStateException("AspectSetCompositeDynamic: expected a composite value, got "
                        + base.value().optUnwrap().getClass());
        };
    }
}
