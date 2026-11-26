package compilerxyz.main.eval.value.record;

import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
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
        var erb = new Erb(loc);
        for (var entry : record.fields()) {
            var key = entry.getKey();
            var result =
                    switch (entry.getValue()) {
                        case RecordField.EvalRes recordField -> recordField.result();
                        case RecordField.Dynamic recordField ->
                            throw new IllegalStateException("Record::bind: field '" + key.constKeyToCanonical()
                                    + "' of a record value has no value");
                    };
            var fieldCv =
                    switch (result) {
                        case EResult.Ok<CodeValue> resultVariant -> resultVariant.value();
                        case EResult.Failed<CodeValue> resultVariant ->
                            throw new IllegalStateException("Record::bind field: " + resultVariant.failedErrors());
                    };
            var bindOpt = erb.mustEr(
                    GenAspectBind.get(xx, loc, fieldCv.value().optUnwrap().valueType()));
            if (bindOpt.optIsNone()) continue;
            var boundOpt = erb.mustEr(bindOpt.optUnwrap().aspectBindBind(xx, loc, fieldCv));
            if (boundOpt.optIsNone()) continue;
            var binding = boundOpt.optUnwrap();
            codes.add(binding.code());
            scope.put(key, new RecordScopeField.Scope(binding.binding()));
        }
        if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
        var codeOpt = erb.mustEr(xx.target.targetSeq(loc, codes));
        if (codeOpt.optIsNone()) return erb.failed();
        return EResult.ok(new BindResult(codeOpt.optUnwrap(), new BindingRecord(scope)));
    }
}
