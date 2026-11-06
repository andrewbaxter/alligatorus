package compilerxyz.main.eval.value.composite;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.gen.AspectTuple;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.TList;

public record AspectTupleCompositeDynamic(TypeCompositeDynamic type) implements AspectTuple {
    @Override
    public TList<Type> aspectTupleElementTypes() {
        var out = new TList<Type>(type.fields().size());
        for (var entry : type.fields()) out.add(TypeCompositeDynamic.fieldType(entry.getValue()));
        return out;
    }

    @Override
    public TList<EResult<CodeValue>> aspectTupleTakeElements(ExprContext xx, QExprId loc, Value value) {
        var out = new TList<EResult<CodeValue>>(type.fields().size());
        out.addAll(type.takeParts(xx, loc, value).values());
        return out;
    }
}
