package compilerxyz.main.eval.value.list;

import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.gen.AspectListConst;
import compilerxyz.main.gen.GenAspectLift;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.TList;

public record AspectListConstListConst<T extends Type>(TypeListConst<T> type) implements AspectListConst {

    @Override
    public Type aspectListConstElementType(ExprContext xx) {
        return TypeForms.constForm(xx, type.elementType);
    }

    @Override
    public EResult<TList<Value>> aspectListConstElements(ExprContext xx, QExprId loc, Value value) {
        var hosts = TypeListConst.hostElements(
                MustCast.mustCast(ValueObjectConst.class, value).data());
        var erb = new Erb(loc);
        var liftOpt = erb.mustEr(GenAspectLift.get(xx, loc, type.elementType));
        if (liftOpt.optIsNone()) return erb.failed();
        var lift = liftOpt.optUnwrap();
        var out = new TList<Value>(hosts.size());
        for (var host : hosts) {
            var elementOpt = erb.mustEr(lift.aspectLiftLift(xx, loc, host));
            if (elementOpt.optIsSome()) out.add(elementOpt.optUnwrap());
        }
        if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
        return EResult.ok(out);
    }
}
