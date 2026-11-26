package compilerxyz.main.eval.value.cursor;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.CodeDynamicReg;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.gen.AspectFunction;
import compilerxyz.main.gen.GenCodegenDescriptors;
import compilerxyz.prelude.util.Opt;

public record AspectFunctionCursorGetDynamic(TypeCursorGetDynamic type) implements AspectFunction {
    @Override
    public EResult<CodeValue> aspectFunctionCall(ExprContext xx, QExprId loc, CodeValue self, CodeValue argument) {
        CodeDynamicReg selfDyn;
        switch (DynUtil.valueReg(xx, loc, self)) {
            case EResult.Ok<CodeDynamicReg> result -> selfDyn = result.value();
            case EResult.Failed<CodeDynamicReg> result -> {
                return result.failedReerr();
            }
        }
        var cursorType = type.cursorType();
        var b = new JavaBytecodeBuilder(loc);
        var cursor = b.reg(selfDyn);
        var element =
                switch (cursorType.kind()) {
                    case TypeCursorDynamic.Kind.OfList kind -> {
                        var listType = kind.list();
                        var source = b.invokeVirtual(GenCodegenDescriptors.DYN_CURSOR_INDEXED_SOURCE, cursor);
                        var list = b.checkcast(listType.storeDescriptor(), source);
                        var position = b.invokeVirtual(GenCodegenDescriptors.DYN_CURSOR_INDEXED_POSITION, cursor);
                        var raw =
                                b.invokeVirtual(listType.storeName, "get", listType.getDescriptor(xx), list, position);
                        yield listType.elementDecode(xx, b, raw);
                    }
                    case TypeCursorDynamic.Kind.OfArray kind -> {
                        var source = b.invokeVirtual(GenCodegenDescriptors.DYN_CURSOR_INDEXED_SOURCE, cursor);
                        var array = b.checkcast(kind.array().descriptor(xx), source);
                        var position = b.invokeVirtual(GenCodegenDescriptors.DYN_CURSOR_INDEXED_POSITION, cursor);
                        yield kind.array().element(xx, b, array, position);
                    }
                    case TypeCursorDynamic.Kind.OfMap kind -> {
                        var raw = b.invokeVirtual(GenCodegenDescriptors.DYN_CURSOR_ITERATOR_CURRENT, cursor);
                        yield kind.map().entryDecode().elementDecode(b, raw);
                    }
                };
        return DynUtil.elementUse(xx, loc, cursorType.elementType(), element, b);
    }

    @Override
    public Opt<Type> aspectFunctionExceptionType(ExprContext xx, QExprId loc, CodeValue self) {
        return Opt.none();
    }
}
