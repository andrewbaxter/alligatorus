package compilerxyz.main.eval.value.string;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.builtin.BuiltinBodies;
import compilerxyz.main.eval.dynamic.CodeDynamicReg;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JavaInternalName;
import compilerxyz.main.eval.dynamic.JavaMethodDescriptor;
import compilerxyz.main.eval.value.array.TypeArrayDynamic;
import compilerxyz.main.eval.value.byte_.TypeByteDynamic;
import compilerxyz.main.gen.GenTrivialIdentityAspects;
import compilerxyz.prelude.util.TList;

final class StringCastBytes {
    private StringCastBytes() {}

    static boolean canCast(ExprContext xx, Type destType) {
        return destType.typeAspect(xx, GenTrivialIdentityAspects.TYPE_LIST_BYTE_DYNAMIC_IDENTITY)
                        .optIsSome()
                || destType.typeAspect(xx, GenTrivialIdentityAspects.TYPE_LIST_UBYTE_DYNAMIC_IDENTITY)
                        .optIsSome();
    }

    static EResult<CodeValue> cast(ExprContext xx, QExprId loc, CodeValue cv, Type destType) {
        CodeDynamicReg stringDyn;
        switch (DynUtil.materialize(xx, loc, new TypeStringDynamic(), cv)) {
            case EResult.Ok<CodeDynamicReg> result -> stringDyn = result.value();
            case EResult.Failed<CodeDynamicReg> result -> {
                return result.failedReerr();
            }
        }
        var stringDesc = JavaDataDescriptor.fromClass(String.class);
        var b = new JavaBytecodeBuilder(loc);
        var string = b.checkcast(stringDesc, b.reg(stringDyn));
        var bytes = b.invokeStatic(
                JavaInternalName.fromClass(BuiltinBodies.class),
                "strUtf8",
                JavaMethodDescriptor.fromParts(JavaDataDescriptor.fromClass(byte[].class), TList.of(stringDesc)),
                string);
        return destType.typeCastFrom(
                xx, loc, DynUtil.regToValue(xx, b.code(), bytes, new TypeArrayDynamic<>(new TypeByteDynamic())));
    }
}
