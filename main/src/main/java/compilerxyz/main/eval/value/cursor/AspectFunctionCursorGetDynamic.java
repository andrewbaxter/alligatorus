package compilerxyz.main.eval.value.cursor;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.gen.AspectFunction;
import compilerxyz.main.gen.GenCodegenDescriptors;
import compilerxyz.prelude.util.Opt;

public record AspectFunctionCursorGetDynamic(TypeCursorGetDynamic type) implements AspectFunction {
    @Override
    public EResult<CodeValue> aspectFunctionCall(ExprContext xx, QExprId loc, CodeValue self, CodeValue argument) {
        var selfRes = DynUtil.valueReg(xx, loc, self);
        if (selfRes.hasErrors()) return selfRes.reerr();
        var cursorType = type.cursorType();
        var b = new JavaBytecodeBuilder(loc);
        var cursor = b.reg(selfRes.requireValue("get receiver"));
        var element =
                switch (cursorType.kind()) {
                    case TypeCursorDynamic.Kind.OfList l -> {
                        var listType = l.list();
                        var source = b.invokeVirtual(GenCodegenDescriptors.DYN_CURSOR_INDEXED_SOURCE, cursor);
                        var list = b.checkcast(listType.storeDescriptor(), source);
                        var position = b.invokeVirtual(GenCodegenDescriptors.DYN_CURSOR_INDEXED_POSITION, cursor);
                        var raw =
                                b.invokeVirtual(listType.storeName, "get", listType.getDescriptor(xx), list, position);
                        yield listType.elementDecode(xx, b, raw);
                    }
                    case TypeCursorDynamic.Kind.OfArray a -> {
                        var source = b.invokeVirtual(GenCodegenDescriptors.DYN_CURSOR_INDEXED_SOURCE, cursor);
                        var array = b.checkcast(a.array().descriptor(xx), source);
                        var position = b.invokeVirtual(GenCodegenDescriptors.DYN_CURSOR_INDEXED_POSITION, cursor);
                        yield a.array().element(xx, b, array, position);
                    }
                    case TypeCursorDynamic.Kind.OfMap m -> {
                        var raw = b.invokeVirtual(GenCodegenDescriptors.DYN_CURSOR_ITERATOR_CURRENT, cursor);
                        yield m.map().entryDecode().elementDecode(b, raw);
                    }
                };
        return DynUtil.elementUse(xx, loc, cursorType.elementType(), element, b);
    }

    @Override
    public Opt<Type> aspectFunctionExceptionType(ExprContext xx, QExprId loc, CodeValue self) {
        return Opt.none();
    }
}
