package compilerxyz.main.eval.value.option;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.CodeDynamicReg;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaBytecodeReg;
import compilerxyz.main.eval.value.ConstHost;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.gen.GenOptions;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;

public record ConvertOptionConst<T extends Type>(TypeOptionConst<T> type) {
    public EResult<CodeValue> convertToDynamic(ExprContext xx, QExprId loc, CodeValue cv) {
        if (cv.value().optIsNone()) {
            return EResult.err(loc, type.typeDesc() + "::toDynamic: CodeValue has no compile-time value");
        }
        var dynamic = GenOptions.optionDynamic(xx, TypeForms.dynamicForm(xx, type.elementType));
        var elementType = TypeForms.registerForm(xx, dynamic.optionDynamicElementType());
        var data = MustCast.mustCast(ValueObjectConst.class, cv.value().optUnwrap())
                .data();
        Opt<Object> payload =
                switch (dynamic) {
                    case TypeOptionSpecializedDynamic<?> optionDynamic ->
                        MustCast.mustCast(OptionStore.class, data).optionStoreBoxed();
                    case TypeOptionDynamic<?> optionDynamic -> {
                        var opt = MustCast.mustCast(Opt.class, data);
                        yield opt.optIsSome() ? Opt.some(opt.optUnwrap()) : Opt.none();
                    }
                };
        var b = new JavaBytecodeBuilder(loc);
        var carryRes = b.addCode(loc, cv.code());
        if (carryRes.optIsSome()) return EResult.errs(carryRes.optUnwrap());
        Opt<JavaBytecodeReg> payloadReg = Opt.none();
        if (payload.optIsSome()) {
            CodeDynamicReg payloadDyn;
            switch (ConstHost.elementRegister(xx, loc, elementType, payload.optUnwrap())) {
                case EResult.Ok<CodeDynamicReg> result -> payloadDyn = result.value();
                case EResult.Failed<CodeDynamicReg> result -> {
                    return result.failedReerr();
                }
            }
            payloadReg = Opt.some(b.reg(payloadDyn));
        }
        var made = dynamic.optionDynamicConstruct(xx, loc, payloadReg);
        return EResult.ok(DynUtil.regToValue(b.code(), b.reg(made), dynamic));
    }
}
