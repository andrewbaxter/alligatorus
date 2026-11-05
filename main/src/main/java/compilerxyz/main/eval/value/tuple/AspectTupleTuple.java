package compilerxyz.main.eval.value.tuple;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.gen.AspectTuple;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.TList;

public record AspectTupleTuple(Tuple type) implements AspectTuple {

    @Override
    public TList<Type> aspectTupleElementTypes() {
        var out = new TList<Type>(type.elements().size());
        for (var e : type.elements()) {
            var elementType = Tuple.tupleElementType(e);
            if (elementType.optIsNone()) {
                throw new IllegalStateException("Tuple::elementTypes: held element has no value");
            }
            out.add(elementType.optUnwrap());
        }
        return out;
    }

    @Override
    public TList<EResult<CodeValue>> aspectTupleTakeElements(ExprContext xx, QExprId loc, Value value) {
        var t = MustCast.mustCast(Tuple.class, value);
        var out = new TList<EResult<CodeValue>>(t.elements().size());
        for (var e : t.elements()) {
            TupleElement.EvalRes r;
            switch (e) {
                case TupleElement.EvalRes res -> r = res;
                case TupleElement.Dynamic d ->
                    throw new IllegalStateException("Tuple::takeElements: slot is not EvalRes-form");
            }
            out.add(r.result());
        }
        return out;
    }
}
