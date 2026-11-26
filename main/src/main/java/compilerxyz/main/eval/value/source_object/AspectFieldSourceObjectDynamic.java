package compilerxyz.main.eval.value.source_object;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JavaInternalName;
import compilerxyz.main.eval.dynamic.JavaMethodDescriptor;
import compilerxyz.main.eval.dynamic.JvmSort;
import compilerxyz.main.eval.value.ValueDynamic;
import compilerxyz.main.eval.value.function.FunctionParam;
import compilerxyz.main.eval.value.function.TypeSourceMethodDynamic;
import compilerxyz.main.eval.value.record.Record;
import compilerxyz.main.gen.AspectField;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;

public record AspectFieldSourceObjectDynamic(TypeSourceObjectDynamic type) implements AspectField {

    @Override
    public EResult<CodeValue> aspectFieldField(ExprContext xx, QExprId loc, CodeValue self, ConstKey key) {
        Opt<SourceDataMethodData> foundOpt = Opt.none();
        for (var m : type.methods) {
            if (key.equals(m.key)) {
                foundOpt = Opt.some(m);
                break;
            }
        }
        if (foundOpt.optIsNone()) {
            var names = new TList<String>();
            for (var m : type.methods) names.add(m.key.constKeyToCanonical());
            return EResult.err(
                    loc,
                    "TypeSourceObjectDynamic::field: field "
                            + key.constKeyToCanonical()
                            + " not found on object "
                            + type.typeDesc()
                            + " (methods: "
                            + names
                            + "; underlying-type Record fallback deferred)");
        }
        var found = foundOpt.optUnwrap();
        var retType = found.retType;
        var argType = found.argType.optUnwrapOr(Record.empty());
        var fieldName = found.jvmMethodName;
        var selfMethodVdOpt = DynUtil.runtimeValue(self);
        if (selfMethodVdOpt.optIsNone()) {
            return EResult.err(loc, "TypeSourceObjectDynamic::field: receiver is not a ValueDynamic");
        }
        var selfMethodVd = selfMethodVdOpt.optUnwrap();

        JavaDataDescriptor retJvmDesc;
        if (retType.optIsSome()) {
            retJvmDesc = JvmSort.descriptor(xx, retType.optUnwrap());
        } else {
            retJvmDesc = JavaDataDescriptor.DESC_VOID;
        }
        var slotsRes = DynUtil.argSignatureSlots(xx, argType);
        TList<DynUtil.ArgSignatureSlot> slots;
        switch (slotsRes) {
            case EResult.Ok<TList<DynUtil.ArgSignatureSlot>> result -> slots = result.value();
            case EResult.Failed<TList<DynUtil.ArgSignatureSlot>> result -> {
                return result.failedReerr();
            }
        }
        var argDescs = new TList<JavaDataDescriptor>(slots.size());
        for (var s : slots) argDescs.add(s.jvmDesc());
        var descObjObj = JavaMethodDescriptor.fromParts(retJvmDesc, argDescs);
        var objectInternalName = JavaInternalName.of(type.internalName());
        var fieldType = new TypeSourceMethodDynamic(
                type,
                TList.of(new FunctionParam("arg", argType)),
                retType,
                found.exceptionType,
                objectInternalName,
                fieldName,
                descObjObj,
                false,
                false,
                type.set != null ? Opt.some(type.set) : Opt.none());
        return EResult.ok(
                new CodeValue(self.code(), EvalOutcome.ofValue(new ValueDynamic(selfMethodVd.source(), fieldType))));
    }
}
