package compilerxyz.main.eval.value.tuple;

import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.gen.AspectBind;
import compilerxyz.main.gen.GenAspectBind;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.TList;

public record AspectBindTuple(Tuple type) implements AspectBind {

    @Override
    public EResult<BindResult> aspectBindBind(ExprContext xx, QExprId loc, CodeValue cv) {
        var tuple = MustCast.mustCast(Tuple.class, cv.value().optUnwrap());
        var scope = new TList<TupleScopeField>(tuple.elements().size());
        var codes = new TList<Code>();
        codes.add(cv.code());
        for (int i = 0; i < tuple.elements().size(); i++) {
            var index = i;
            var result =
                    switch (tuple.elements().get(i)) {
                        case TupleElement.EvalRes er -> er.result();
                        case TupleElement.Dynamic d ->
                            throw new IllegalStateException(
                                    "Tuple::bind: element " + index + " of a tuple value has no value");
                    };
            if (result.hasErrors()) {
                scope.add(new TupleScopeField.Error(result.errorsOpt().optUnwrap()));
                continue;
            }
            var elementCv = result.requireValue("Tuple::bind element");
            var bindRes =
                    GenAspectBind.get(xx, loc, elementCv.value().optUnwrap().valueType());
            if (bindRes.hasErrors()) {
                scope.add(new TupleScopeField.Error(bindRes.errorsOpt().optUnwrap()));
                continue;
            }
            var bound = bindRes.requireValue("Tuple::bind element aspect").aspectBindBind(xx, loc, elementCv);
            if (bound.hasErrors()) {
                scope.add(new TupleScopeField.Error(bound.errorsOpt().optUnwrap()));
                continue;
            }
            var binding = bound.requireValue("Tuple::bind element binding");
            codes.add(binding.code());
            scope.add(new TupleScopeField.Scope(binding.binding()));
        }
        var code = xx.target.targetSeq(loc, codes);
        if (code.hasErrors()) return code.reerr();
        return EResult.ok(new BindResult(code.requireValue("Tuple::bind code"), new BindingTuple(scope)));
    }
}
