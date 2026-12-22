package compilerxyz.main.eval.value.eresult;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.CodeDynamicReg;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.value.eresult.TypeEResultVariantConstructorDynamic.Kind;
import compilerxyz.main.eval.value.list.TypeListDynamic;
import compilerxyz.main.eval.value.record.Record;
import compilerxyz.main.eval.value.record.RecordField;
import compilerxyz.main.eval.value.string.TypeStringDynamic;
import compilerxyz.main.gen.AspectFunction;
import compilerxyz.main.gen.GenCodegenDescriptors;
import compilerxyz.main.gen.GenExprErr;
import compilerxyz.main.gen.GenQExprId;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;

public record AspectFunctionEResultVariantConstructorDynamic(TypeEResultVariantConstructorDynamic type)
        implements AspectFunction {

    @Override
    public EResult<CodeValue> aspectFunctionCall(ExprContext xx, QExprId loc, CodeValue self, CodeValue argument) {
        var erb = new Erb(loc);
        Type resultType = new TypeEResultDynamic(type.elementType());
        if (type.kind() == Kind.OK) {
            var convertedOpt = erb.mustErCv(Eval.typecheckConvert(xx, loc, type.elementType(), argument));
            if (convertedOpt.optIsNone()) return EResult.errs(erb.errors());
            CodeDynamicReg inner;
            switch (DynUtil.materialize(xx, loc, convertedOpt.optUnwrap())) {
                case EResult.Ok<CodeDynamicReg> result -> inner = result.value();
                case EResult.Failed<CodeDynamicReg> result -> {
                    return result.failedReerr();
                }
            }
            var b = new JavaBytecodeBuilder(loc);
            var out = b.invokeStatic(GenCodegenDescriptors.E_RESULT_OK, b.reg(inner));
            return EResult.ok(DynUtil.regToValue(xx, b.code(), out, resultType));
        }
        if (type.kind() == Kind.ERRS) {
            var errsArgType = TypeListDynamic.ofObject(GenExprErr.dynamicType());
            var convertedErrsOpt = erb.mustErCv(Eval.typecheckConvert(xx, loc, errsArgType, argument));
            if (convertedErrsOpt.optIsNone()) return EResult.errs(erb.errors());
            CodeDynamicReg list;
            switch (DynUtil.materialize(xx, loc, convertedErrsOpt.optUnwrap())) {
                case EResult.Ok<CodeDynamicReg> result -> list = result.value();
                case EResult.Failed<CodeDynamicReg> result -> {
                    return result.failedReerr();
                }
            }
            var b = new JavaBytecodeBuilder(loc);
            var out = b.invokeStatic(GenCodegenDescriptors.E_RESULT_ERRS, b.reg(list));
            return EResult.ok(DynUtil.regToValue(xx, b.code(), out, resultType));
        }
        var argTupleType = Record.positional(TList.of(
                new RecordField.Dynamic(GenQExprId.dynamicType()), new RecordField.Dynamic(new TypeStringDynamic())));
        var convertedOpt = erb.mustErCv(Eval.typecheckConvert(xx, loc, argTupleType, argument));
        if (convertedOpt.optIsNone()) return EResult.errs(erb.errors());
        DynUtil.Positional positional;
        switch (DynUtil.destructurePositional(xx, loc, argTupleType, convertedOpt.optUnwrap())) {
            case EResult.Ok<DynUtil.Positional> result -> positional = result.value();
            case EResult.Failed<DynUtil.Positional> result -> {
                return result.failedReerr();
            }
        }
        var slots = positional.args();
        if (slots.size() != 2) {
            throw new AssertionError(
                    "TypeEResultVariantConstructorDynamic::call err: expected 2 slots, got " + slots.size());
        }
        var b = new JavaBytecodeBuilder(loc);
        var carryAdd = b.addCode(loc, positional.carry());
        if (carryAdd.optIsSome()) return EResult.errs(carryAdd.optUnwrap());
        var locReg = b.reg(slots.get(0));
        var msgReg = b.reg(slots.get(1));
        var out = b.invokeStatic(GenCodegenDescriptors.E_RESULT_ERR, locReg, msgReg);
        return EResult.ok(DynUtil.regToValue(xx, b.code(), out, resultType));
    }

    @Override
    public Opt<Type> aspectFunctionExceptionType(ExprContext xx, QExprId loc, CodeValue self) {
        return Opt.none();
    }
}
