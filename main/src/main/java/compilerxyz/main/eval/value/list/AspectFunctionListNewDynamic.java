package compilerxyz.main.eval.value.list;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.gen.AspectFunction;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;

public record AspectFunctionListNewDynamic(TypeListNewDynamic type) implements AspectFunction {

    @Override
    public EResult<CodeValue> aspectFunctionCall(ExprContext xx, QExprId loc, CodeValue self, CodeValue argument) {
        if (argument.value().optIsNone()) {
            return EResult.err(loc, "TypeListNewDynamic::call: argument has no compile-time value");
        }
        var argValue = argument.value().optUnwrap();
        var dynamicElements = new TList<CodeValue>();
        var erb = new Erb(loc);
        var elementsOpt = erb.mustEr(Eval.recordElements(xx, loc, argValue, "list.new (the elements)"));
        if (elementsOpt.optIsNone()) return erb.failed();
        for (var elemRes : elementsOpt.optUnwrap()) {
            var elemOpt = erb.mustEr(elemRes);
            if (elemOpt.optIsNone()) continue;
            var dynOpt = erb.mustEr(type.elementToDynamic(xx, loc, elemOpt.optUnwrap()));
            if (dynOpt.optIsSome()) dynamicElements.add(dynOpt.optUnwrap());
        }
        if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
        var b = new JavaBytecodeBuilder(loc);
        var selfRes = b.addCode(loc, self.code());
        if (selfRes.optIsSome()) return EResult.errs(selfRes.optUnwrap());
        var carryAdd = b.addCode(loc, argument.code());
        if (carryAdd.optIsSome()) return EResult.errs(carryAdd.optUnwrap());
        var madeOpt = erb.mustEr(type.listType().emitNew(xx, loc, dynamicElements));
        if (madeOpt.optIsNone()) return erb.failed();
        return EResult.ok(DynUtil.regToValue(xx, b.code(), b.reg(madeOpt.optUnwrap()), type.listType()));
    }

    @Override
    public Opt<Type> aspectFunctionExceptionType(ExprContext xx, QExprId loc, CodeValue self) {
        return Opt.none();
    }
}
