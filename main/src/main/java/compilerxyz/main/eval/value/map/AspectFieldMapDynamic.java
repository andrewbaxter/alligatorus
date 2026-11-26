package compilerxyz.main.eval.value.map;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.value.map.TypeMapDynamic.FieldSpec;
import compilerxyz.main.gen.AspectField;

public record AspectFieldMapDynamic<K extends Type, V extends Type>(TypeMapDynamic<K, V> type) implements AspectField {

    @Override
    public EResult<CodeValue> aspectFieldField(ExprContext xx, QExprId loc, CodeValue self, ConstKey key) {
        var ck = key;
        var specOpt = type.fieldSpecs().getOpt(ck);
        if (specOpt.optIsSome()) {
            var spec = specOpt.optUnwrap();
            return switch (spec) {
                case FieldSpec.GetFn fieldSpec -> {
                    if (DynUtil.runtimeValue(self).optIsNone()) {
                        yield EResult.err(loc, "TypeMapDynamic::field: fn receiver has no dynamic source");
                    }
                    yield EResult.ok(DynUtil.methodRefOn(self, fieldSpec.type()));
                }
                case FieldSpec.HasFn fieldSpec -> {
                    if (DynUtil.runtimeValue(self).optIsNone()) {
                        yield EResult.err(loc, "TypeMapDynamic::field: fn receiver has no dynamic source");
                    }
                    yield EResult.ok(DynUtil.methodRefOn(self, fieldSpec.type()));
                }
                case FieldSpec.PutFn fieldSpec -> {
                    if (DynUtil.runtimeValue(self).optIsNone()) {
                        yield EResult.err(loc, "TypeMapDynamic::field: fn receiver has no dynamic source");
                    }
                    yield EResult.ok(DynUtil.methodRefOn(self, fieldSpec.type()));
                }
                case FieldSpec.IterFn fieldSpec -> {
                    if (DynUtil.runtimeValue(self).optIsNone()) {
                        yield EResult.err(loc, "TypeMapDynamic::field: fn receiver has no dynamic source");
                    }
                    yield EResult.ok(DynUtil.methodRefOn(self, fieldSpec.type()));
                }
            };
        }
        return EResult.err(
                loc, "Field " + ck.constKeyToCanonical() + " not found on map (read an entry with map.get(key))");
    }
}
