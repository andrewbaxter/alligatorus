package compilerxyz.main.eval.value.composite;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.gen.AspectField;
import compilerxyz.main.gen.GenAspectNumericConst;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;

public record AspectFieldCompositeDynamic(TypeCompositeDynamic type) implements AspectField {
    @Override
    public EResult<CodeValue> aspectFieldField(ExprContext xx, QExprId loc, CodeValue value, CodeValue key) {
        if (key.value().optIsNone()) return EResult.err(loc, type.typeDesc() + ": key has no compile-time value");
        var keyValue = key.value().optUnwrap();
        return switch (type.kind()) {
            case RECORD -> {
                var erb = new Erb(loc);
                var ck = erb.mustRes(Eval.extractConstKey(xx, keyValue));
                if (ck.optIsNone()) yield EResult.errs(erb.errors());
                yield type.accessOrDrop(xx, loc, value, Opt.some(ck.optUnwrap()));
            }
            case TUPLE -> {
                var numeric = GenAspectNumericConst.getMaybe(xx, keyValue.valueType());
                if (numeric.optIsNone())
                    yield EResult.err(loc, type.typeDesc() + ": index must be a compile-time number");
                var index = numeric.optUnwrap().aspectNumericConstGet(keyValue).longValue();
                if (index < 0 || index >= type.fields().size()) {
                    yield EResult.err(loc, type.typeDesc() + ": index " + index + " out of range");
                }
                yield type.accessOrDrop(xx, loc, value, Opt.some(new ConstKey.Uint(index)));
            }
        };
    }

    @Override
    public Opt<Type> aspectFieldTypeOpt(ExprContext xx, ConstKey key) {
        return type.fields().getOpt(key).optMap(TypeCompositeDynamic::fieldType);
    }

    @Override
    public TList<ConstKey> aspectFieldKeys(ExprContext xx) {
        var out = new TList<ConstKey>(type.fields().size());
        out.addAll(type.fields().keys());
        return out;
    }
}
