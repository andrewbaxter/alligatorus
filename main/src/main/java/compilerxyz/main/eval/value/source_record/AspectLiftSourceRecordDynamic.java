package compilerxyz.main.eval.value.source_record;

import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.value.composite.AspectLiftCompositeDynamic;
import compilerxyz.main.eval.value.composite.TypeCompositeDynamic;
import compilerxyz.main.gen.AspectLift;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.IOrderedMap;
import compilerxyz.prelude.util.TOrderedMap;

public record AspectLiftSourceRecordDynamic(TypeSourceRecordDynamic type, TypeCompositeDynamic composite)
        implements AspectLift {

    @Override
    public EResult<Value> aspectLiftLift(ExprContext xx, QExprId loc, Object externalHostValue) {
        return switch (AspectLiftCompositeDynamic.liftSlots(xx, loc, composite, externalHostValue)) {
            case EResult.Ok<TOrderedMap<ConstKey, Value>> result ->
                EResult.ok(
                        new ValueSourceRecordConst(new TypeSourceRecordConst(type), IOrderedMap.from(result.value())));
            case EResult.Failed<TOrderedMap<ConstKey, Value>> result -> result.failedReerr();
        };
    }
}
