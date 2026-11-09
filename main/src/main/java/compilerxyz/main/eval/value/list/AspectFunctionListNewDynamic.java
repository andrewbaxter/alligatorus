package compilerxyz.main.eval.value.list;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.CodeDynamicReg;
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
        var dynamicElements = new TList<CodeDynamicReg>();
        var elementsRes = Eval.recordElements(xx, loc, argValue, "list.new (the elements)");
        if (elementsRes.hasErrors()) return elementsRes.reerr();
        for (var elemRes : elementsRes.requireValue("list.new elements")) {
            if (elemRes.hasErrors()) return elemRes.reerr();
            var dynRes = type.elementToDynamic(xx, loc, elemRes.requireValue("list.new element"));
            if (dynRes.hasErrors()) return dynRes.reerr();
            dynamicElements.add(dynRes.requireValue("elementToDynamic"));
        }
        var b = new JavaBytecodeBuilder(loc);
        var selfRes = b.addCode(loc, self.code());
        if (selfRes.optIsSome()) return EResult.errs(selfRes.optUnwrap());
        var carryAdd = b.addCode(loc, argument.code());
        if (carryAdd.optIsSome()) return EResult.errs(carryAdd.optUnwrap());
        var list = b.reg(type.listType().emitNew(xx, loc, dynamicElements));
        return EResult.ok(DynUtil.regToValue(b.code(), list, type.listType()));
    }

    @Override
    public Opt<Type> aspectFunctionExceptionType(ExprContext xx, QExprId loc, CodeValue self) {
        return Opt.none();
    }
}
