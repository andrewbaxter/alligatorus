package compilerxyz.main.eval.value.cursor;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.CodeDynamicReg;
import compilerxyz.main.eval.dynamic.DynCursorIndexed;
import compilerxyz.main.eval.dynamic.DynCursorIterator;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JavaInternalName;
import compilerxyz.main.eval.dynamic.JavaMethodDescriptor;
import compilerxyz.main.eval.dynamic.JvmConstants;
import compilerxyz.main.gen.AspectFunction;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;
import java.util.Iterator;
import java.util.Set;

public record AspectFunctionIterDynamic(TypeIterDynamic type) implements AspectFunction {
    private static final JavaInternalName INDEXED = JavaInternalName.fromClass(DynCursorIndexed.class);
    private static final JavaInternalName ITERATOR_CURSOR = JavaInternalName.fromClass(DynCursorIterator.class);
    private static final JavaInternalName MAP = JavaInternalName.fromClass(TOrderedMap.class);
    private static final JavaInternalName SET = JavaInternalName.fromClass(Set.class);
    private static final JavaInternalName ITERATOR = JavaInternalName.fromClass(Iterator.class);
    private static final JavaMethodDescriptor ENTRY_SET =
            JavaMethodDescriptor.fromParts(JavaDataDescriptor.fromJVMName(SET), TList.of());
    private static final JavaMethodDescriptor ITER =
            JavaMethodDescriptor.fromParts(JavaDataDescriptor.fromJVMName(ITERATOR), TList.of());
    private static final JavaMethodDescriptor INDEXED_CTOR =
            JavaMethodDescriptor.fromConstructorParts(TList.of(JvmConstants.DESC_OBJECT));
    private static final JavaMethodDescriptor ITERATOR_CTOR =
            JavaMethodDescriptor.fromConstructorParts(TList.of(JavaDataDescriptor.fromJVMName(ITERATOR)));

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
        var container = b.reg(selfDyn);
        var cursor =
                switch (cursorType.kind()) {
                    case TypeCursorDynamic.Kind.OfList kind -> b.newInstance(INDEXED, INDEXED_CTOR, container);
                    case TypeCursorDynamic.Kind.OfArray kind -> b.newInstance(INDEXED, INDEXED_CTOR, container);
                    case TypeCursorDynamic.Kind.OfMap kind -> {
                        var entries = b.invokeVirtual(MAP, "entrySet", ENTRY_SET, container);
                        var iterator = b.invokeInterface(SET, "iterator", ITER, entries);
                        yield b.newInstance(ITERATOR_CURSOR, ITERATOR_CTOR, iterator);
                    }
                };
        return EResult.ok(DynUtil.regToValue(b.code(), cursor, cursorType));
    }

    @Override
    public Opt<Type> aspectFunctionExceptionType(ExprContext xx, QExprId loc, CodeValue self) {
        return Opt.none();
    }
}
