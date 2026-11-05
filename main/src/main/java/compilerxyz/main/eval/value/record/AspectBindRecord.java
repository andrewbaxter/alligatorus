package compilerxyz.main.eval.value.record;

import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.gen.AspectBind;
import compilerxyz.main.gen.GenAspectBind;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;

public record AspectBindRecord(Record type) implements AspectBind {

    @Override
    public EResult<BindResult> aspectBindBind(ExprContext xx, QExprId loc, CodeValue cv) {
        var record = MustCast.mustCast(Record.class, cv.value().optUnwrap());
        var scope = new TOrderedMap<ConstKey, RecordScopeField>();
        var codes = new TList<Code>();
        codes.add(cv.code());
        for (var entry : record.fields()) {
            var key = entry.getKey();
            var result =
                    switch (entry.getValue()) {
                        case RecordField.EvalRes er -> er.result();
                        case RecordField.Dynamic d ->
                            throw new IllegalStateException("Record::bind: field '" + key.constKeyToCanonical()
                                    + "' of a record value has no value");
                    };
            if (result.hasErrors()) {
                scope.put(key, new RecordScopeField.Error(result.errorsOpt().optUnwrap()));
                continue;
            }
            var fieldCv = result.requireValue("Record::bind field");
            var bindRes = GenAspectBind.get(xx, loc, fieldCv.value().optUnwrap().valueType());
            if (bindRes.hasErrors()) {
                scope.put(key, new RecordScopeField.Error(bindRes.errorsOpt().optUnwrap()));
                continue;
            }
            var bound = bindRes.requireValue("Record::bind field aspect").aspectBindBind(xx, loc, fieldCv);
            if (bound.hasErrors()) {
                scope.put(key, new RecordScopeField.Error(bound.errorsOpt().optUnwrap()));
                continue;
            }
            var binding = bound.requireValue("Record::bind field binding");
            codes.add(binding.code());
            scope.put(key, new RecordScopeField.Scope(binding.binding()));
        }
        var code = xx.target.targetSeq(loc, codes);
        if (code.hasErrors()) return code.reerr();
        return EResult.ok(new BindResult(code.requireValue("Record::bind code"), new BindingRecord(scope)));
    }
}
