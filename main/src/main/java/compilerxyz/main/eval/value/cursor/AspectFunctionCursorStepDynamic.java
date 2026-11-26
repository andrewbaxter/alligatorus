package compilerxyz.main.eval.value.cursor;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.CodeDynamicReg;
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
        CodeDynamicReg selfDyn;
        switch (DynUtil.valueReg(xx, loc, self)) {
            case EResult.Ok<CodeDynamicReg> result -> selfDyn = result.value();
            case EResult.Failed<CodeDynamicReg> result -> {
                return result.failedReerr();
            }
        }
        var b = new JavaBytecodeBuilder(loc);
        var cursor = b.reg(selfDyn);
        var stepped =
                switch (type.cursorType().kind()) {
                    case TypeCursorDynamic.Kind.OfList kind -> {
                        var listType = kind.list();
                        var source = b.invokeVirtual(GenCodegenDescriptors.DYN_CURSOR_INDEXED_SOURCE, cursor);
                        var list = b.checkcast(listType.storeDescriptor(), source);
                        var size = b.invokeVirtual(listType.storeName, "size", TypeListDynamic.SIZE_DESCRIPTOR, list);
                        yield b.invokeVirtual(GenCodegenDescriptors.DYN_CURSOR_INDEXED_STEP, cursor, size);
                    }
                    case TypeCursorDynamic.Kind.OfArray kind -> {
                        var source = b.invokeVirtual(GenCodegenDescriptors.DYN_CURSOR_INDEXED_SOURCE, cursor);
                        var array = b.checkcast(kind.array().descriptor(xx), source);
                        var size = b.op(Opcodes.ARRAYLENGTH, JavaDataDescriptor.DESC_INT, array);
                        yield b.invokeVirtual(GenCodegenDescriptors.DYN_CURSOR_INDEXED_STEP, cursor, size);
                    }
                    case TypeCursorDynamic.Kind.OfMap kind ->
                        b.invokeVirtual(GenCodegenDescriptors.DYN_CURSOR_ITERATOR_STEP, cursor);
                };
        return EResult.ok(DynUtil.regToValue(b.code(), stepped, new TypeBoolDynamic()));
    }

    @Override
    public Opt<Type> aspectFunctionExceptionType(ExprContext xx, QExprId loc, CodeValue self) {
        return Opt.none();
    }
}
