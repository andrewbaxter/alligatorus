package compilerxyz.main.eval.value.option;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstEval;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.eval.value.record.Record;
import compilerxyz.main.gen.AspectLift;
import compilerxyz.main.gen.AspectUnionConst;
import compilerxyz.main.gen.GenAspectLift;
import compilerxyz.main.gen.GenOptions;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;

public record AspectUnionConstOptionConst<T extends Type>(TypeOptionConst<T> type) implements AspectUnionConst {

    private OptionDynamic optionDynamic(ExprContext xx) {
        return GenOptions.optionDynamic(xx, TypeForms.dynamicForm(xx, type.elementType));
    }

    private static Opt<Object> payload(OptionDynamic optionDynamic, Value value) {
        var host = MustCast.mustCast(ValueObjectConst.class, value).data();
        return switch (optionDynamic) {
            case TypeOptionSpecializedDynamic<?> dynamic ->
                MustCast.mustCast(OptionStore.class, host).optionStoreBoxed();
            case TypeOptionDynamic<?> dynamic -> {
                var opt = MustCast.mustCast(Opt.class, host);
                yield opt.optIsSome() ? Opt.some(opt.optUnwrap()) : Opt.none();
            }
        };
    }

    @Override
    public int aspectUnionConstVariant(ExprContext xx, Value value) {
        return payload(optionDynamic(xx), value).optIsSome() ? 0 : 1;
    }

    @Override
    public EResult<CodeValue> aspectUnionConstPayload(ExprContext xx, QExprId loc, Value value) {
        var optionDynamic = optionDynamic(xx);
        var payload = payload(optionDynamic, value);
        if (payload.optIsNone()) return ConstEval.lowerValue(xx, loc, Record.empty());
        var elementType = TypeForms.registerForm(xx, optionDynamic.optionDynamicElementType());
        return switch (GenAspectLift.get(xx, loc, elementType)) {
            case EResult.Ok<AspectLift> result ->
                switch (result.value().aspectLiftLift(xx, loc, payload.optUnwrap())) {
                    case EResult.Ok<Value> lifted -> ConstEval.lowerValue(xx, loc, lifted.value());
                    case EResult.Failed<Value> lifted -> lifted.failedReerr();
                };
            case EResult.Failed<AspectLift> result -> result.failedReerr();
        };
    }

    public boolean optionConstIsSome(ExprContext xx, Value value) {
        return payload(optionDynamic(xx), value).optIsSome();
    }
}
