package compilerxyz.main.eval.value.source;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.ImportRun;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.eval.value.record.Record;
import compilerxyz.main.eval.value.record.RecordField;
import compilerxyz.main.gen.AspectFunction;
import compilerxyz.main.gen.GenAspectRecord;
import compilerxyz.main.gen.GenTrivialIdentityAspects;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.IOrderedMap;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;
import java.util.ArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public record AspectFunctionImport(TypeImport type) implements AspectFunction {

    @Override
    public EResult<CodeValue> aspectFunctionCall(ExprContext xx, QExprId loc, CodeValue self, CodeValue argument) {
        if (argument.value().optIsNone()) {
            return EResult.err(loc, "import: argument must have a compile-time value");
        }
        var argValue = argument.value().optUnwrap();
        var recordAspectOpt = GenAspectRecord.getMaybe(xx, argValue.valueType());
        if (recordAspectOpt.optIsNone()) {
            return EResult.err(loc, "import: argument must be a record of source specs");
        }
        var takenFields = recordAspectOpt.optUnwrap().aspectRecordTakeFields(xx, loc, argValue);
        var erb = new Erb(loc);
        var specs = new TOrderedMap<ConstKey, SourceSpecValue>();
        for (var entry : takenFields.entrySet()) {
            var key = entry.getKey();
            var fieldRes = entry.getValue();
            if (fieldRes.hasErrors()) {
                fieldRes.drainInto(erb.errors());
                continue;
            }
            var fieldCv = fieldRes.requireValue("import field");
            if (fieldCv.value().optIsNone()
                    || fieldCv.value()
                            .optUnwrap()
                            .valueType()
                            .typeAspect(xx, GenTrivialIdentityAspects.TYPE_SOURCE_SPEC_IDENTITY)
                            .optIsNone()) {
                erb.errPush("import: entry '" + key.constKeyToCanonical() + "' is not a source spec");
                continue;
            }
            var specValue = MustCast.mustCast(
                    SourceSpecValue.class,
                    MustCast.mustCast(ValueObjectConst.class, fieldCv.value().optUnwrap())
                            .data());
            specs.put(key, specValue);
        }
        if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
        var keys = new TList<ConstKey>(specs.size());
        keys.addAll(specs.keySet());
        var outcomes = new TList<EResult<ImportRun.SpecOutcome>>(keys.size());
        if (keys.size() <= 1) {
            for (var key : keys)
                outcomes.add(ImportRun.compileOne(xx, loc, specs.getOpt(key).optUnwrap()));
        } else {
            var pool = Executors.newFixedThreadPool(Math.min(keys.size(), 16));
            try {
                var futures = new ArrayList<Future<EResult<ImportRun.SpecOutcome>>>(keys.size());
                for (var key : keys) {
                    var spec = specs.getOpt(key).optUnwrap();
                    futures.add(pool.submit(() -> ImportRun.compileOne(xx, loc, spec)));
                }
                for (var future : futures) {
                    try {
                        outcomes.add(future.get());
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new RuntimeException("import: interrupted", e);
                    } catch (ExecutionException e) {
                        var cause = e.getCause();
                        throw cause instanceof RuntimeException re
                                ? re
                                : new RuntimeException("import task failed", cause);
                    }
                }
            } finally {
                pool.shutdown();
            }
        }
        var fields = new TOrderedMap<ConstKey, RecordField>();
        for (var i = 0; i < keys.size(); i++) {
            var key = keys.get(i);
            var outcomeRes = outcomes.get(i);
            if (outcomeRes.hasErrors()) {
                outcomeRes.drainInto(erb.errors());
                continue;
            }
            var outcome = outcomeRes.requireValue("import outcome");
            var valueRes = ImportRun.outcomeValue(xx, loc, outcome);
            if (valueRes.hasErrors()) {
                valueRes.drainInto(erb.errors());
                continue;
            }
            fields.put(key, new RecordField.EvalRes(EResult.ok(valueRes.requireValue("import value"))));
        }
        if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
        Value resultRecord = new Record(IOrderedMap.from(fields));
        return EResult.ok(new CodeValue(argument.code(), EvalOutcome.ofValue(resultRecord)));
    }

    @Override
    public Opt<Type> aspectFunctionExceptionType(ExprContext xx, QExprId loc, CodeValue self) {
        return Opt.none();
    }
}
