package compilerxyz.main.eval.value.list;

import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.gen.AspectListConst;
import compilerxyz.main.gen.GenAspectLift;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.TList;

public record AspectListConstListConst<T extends Type>(TypeListConst<T> type) implements AspectListConst {

    @Override
    public Type aspectListConstElementType(Value value) {
        return type.elementType;
    }

    @Override
    public EResult<TList<Value>> aspectListConstElements(ExprContext xx, QExprId loc, Value value) {
        var hosts = TypeListConst.hostElements(
                MustCast.mustCast(ValueObjectConst.class, value).data());
        var liftRes = GenAspectLift.get(xx, loc, type.elementType);
        if (liftRes.hasErrors()) return liftRes.reerr();
        var lift = liftRes.requireValue("TypeListConst::elements lift aspect");
        var out = new TList<Value>(hosts.size());
        var erb = new Erb(loc);
        for (var host : hosts) {
            var elementOpt = erb.mustEr(lift.aspectLiftLift(xx, loc, host));
            if (elementOpt.optIsSome()) out.add(elementOpt.optUnwrap());
        }
        if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
        return EResult.ok(out);
    }
}
