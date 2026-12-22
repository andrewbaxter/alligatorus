package compilerxyz.main.eval.value.composite;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.value.record.AspectSetRecord;
import compilerxyz.main.gen.AspectSet;
import compilerxyz.prelude.util.MustCast;

public record AspectSetCompositeDynamic(TypeCompositeDynamic type) implements AspectSet {

    @Override
    public EResult<CodeValue> aspectSetSet(ExprContext xx, QExprId loc, CodeValue base, CodeValue value) {
        return switch (MustCast.mustCast(
                        ValueCompositeDynamic.class, base.value().optUnwrap())
                .source()) {
            case CompositeSource.Whole compositeSource -> DynUtil.dynamicSet(xx, loc, base, value);
            case CompositeSource.Parts compositeSource -> AspectSetRecord.setFieldwise(xx, loc, base, value);
        };
    }
}
