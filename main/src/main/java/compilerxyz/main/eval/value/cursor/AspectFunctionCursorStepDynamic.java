package compilerxyz.main.eval.value.cursor;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.value.bool.TypeBoolDynamic;
import compilerxyz.main.eval.value.list.TypeListDynamic;
import compilerxyz.main.gen.AspectFunction;
import compilerxyz.main.gen.GenCodegenDescriptors;
import compilerxyz.prelude.util.Opt;
import org.objectweb.asm.Opcodes;

public record AspectFunctionCursorStepDynamic(TypeCursorStepDynamic type) implements AspectFunction {
    @Override
    public EResult<CodeValue> aspectFunctionCall(ExprContext xx, QExprId loc, CodeValue self, CodeValue argument) {
        var selfRes = DynUtil.valueReg(xx, loc, self);
        if (selfRes.hasErrors()) return selfRes.reerr();
        var b = new JavaBytecodeBuilder(loc);
        var cursor = b.reg(selfRes.requireValue("step receiver"));
        var stepped =
                switch (type.cursorType().kind()) {
                    case TypeCursorDynamic.Kind.OfList l -> {
                        var listType = l.list();
                        var source = b.invokeVirtual(GenCodegenDescriptors.DYN_CURSOR_INDEXED_SOURCE, cursor);
                        var list = b.checkcast(listType.storeDescriptor(), source);
                        var size = b.invokeVirtual(listType.storeName, "size", TypeListDynamic.SIZE_DESCRIPTOR, list);
                        yield b.invokeVirtual(GenCodegenDescriptors.DYN_CURSOR_INDEXED_STEP, cursor, size);
                    }
                    case TypeCursorDynamic.Kind.OfArray a -> {
                        var source = b.invokeVirtual(GenCodegenDescriptors.DYN_CURSOR_INDEXED_SOURCE, cursor);
                        var array = b.checkcast(a.array().descriptor(xx), source);
                        var size = b.op(Opcodes.ARRAYLENGTH, JavaDataDescriptor.DESC_INT, array);
                        yield b.invokeVirtual(GenCodegenDescriptors.DYN_CURSOR_INDEXED_STEP, cursor, size);
                    }
                    case TypeCursorDynamic.Kind.OfMap m ->
                        b.invokeVirtual(GenCodegenDescriptors.DYN_CURSOR_ITERATOR_STEP, cursor);
                };
        return EResult.ok(DynUtil.regToValue(b.code(), stepped, new TypeBoolDynamic()));
    }

    @Override
    public Opt<Type> aspectFunctionExceptionType(ExprContext xx, QExprId loc, CodeValue self) {
        return Opt.none();
    }
}
