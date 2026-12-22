package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import compilerxyz.main.eval.JumpKey;
import compilerxyz.main.eval.dynamic.CodeDynamic;
import compilerxyz.main.eval.dynamic.CodeLoc;
import compilerxyz.main.eval.dynamic.JavaBytecode;
import compilerxyz.main.eval.dynamic.JavaBytecodeGuarded;
import compilerxyz.main.eval.dynamic.JavaBytecodeInsn;
import compilerxyz.main.eval.dynamic.JavaBytecodeInsnBody;
import compilerxyz.main.eval.dynamic.JavaBytecodeJump;
import compilerxyz.main.eval.dynamic.JavaBytecodeLand;
import compilerxyz.main.eval.dynamic.JavaBytecodeReg;
import compilerxyz.main.eval.dynamic.JavaBytecodeRenderRefs;
import compilerxyz.main.eval.dynamic.JavaBytecodeSequence;
import compilerxyz.main.eval.dynamic.JavaBytecodeThrow;
import compilerxyz.main.eval.dynamic.JavaClassOutput;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JavaInternalName;
import compilerxyz.main.eval.dynamic.JavaMethodDescriptor;
import compilerxyz.main.eval.dynamic.JvmConstants;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.Opcodes;

public final class T0275SplitJumpIntoHandlerTest {
    private static final JavaInternalName OWNER =
            JavaInternalName.of("compilerxyz/main/tests/T0275SplitJumpIntoHandlerGenerated");
    private static final JavaInternalName FAILURE = JavaInternalName.fromClass(ArithmeticException.class);
    private static final JavaDataDescriptor DESC_THROWABLE =
            JavaDataDescriptor.fromInternalName(JavaInternalName.fromClass(Throwable.class));

    private static CodeDynamic code(JavaBytecode bytecode) {
        return new CodeDynamic(CodeLoc.Infallible.INSTANCE, bytecode);
    }

    private static CodeDynamic nops(int count) {
        var seq = new JavaBytecodeSequence();
        for (int i = 0; i < count; i++) {
            seq.add(code(new JavaBytecodeInsn(TList.of(), Opt.none(), new JavaBytecodeInsnBody.Op(Opcodes.NOP))));
        }
        return code(seq);
    }

    private static void runExpectingFailure(boolean outerRangeCrossesChunks) throws Throwable {
        var outer = new JumpKey();
        var cleanup = new JumpKey();
        var start = new JumpKey();
        var o = new JavaBytecodeReg(DESC_THROWABLE);
        var c = new JavaBytecodeReg(DESC_THROWABLE);
        var body = new JavaBytecodeSequence()
                .add(code(new JavaBytecodeJump(start)))
                .add(code(new JavaBytecodeLand(outer, TList.of(o))))
                .add(code(new JavaBytecodeThrow(o)))
                .add(code(new JavaBytecodeLand(start)));
        if (outerRangeCrossesChunks) {
            body.add(code(new JavaBytecodeGuarded(outer, nops(70000))));
        } else {
            body.add(code(new JavaBytecodeGuarded(outer, nops(10)))).add(nops(70000));
        }
        var failure = new JavaBytecodeReg(JavaDataDescriptor.fromInternalName(FAILURE));
        var raise = new JavaBytecodeSequence()
                .add(code(new JavaBytecodeInsn(
                        TList.of(),
                        Opt.some(failure),
                        new JavaBytecodeInsnBody.New(FAILURE, JavaMethodDescriptor.VOID_NOARGS))))
                .add(code(new JavaBytecodeThrow(failure)));
        body.add(code(new JavaBytecodeGuarded(cleanup, code(raise))))
                .add(code(new JavaBytecodeLand(cleanup, TList.of(c))))
                .add(code(new JavaBytecodeJump(outer, TList.of(c))));
        var out = new JavaClassOutput(
                OWNER, Opcodes.V21, Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL, JvmConstants.INTNAME_OBJECT, TList.of());
        body.render(
                out,
                Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
                "run",
                JavaMethodDescriptor.VOID_NOARGS,
                TList.of(),
                new JavaBytecodeRenderRefs(OWNER, "x"),
                "split jump into handler " + outerRangeCrossesChunks);
        var lookup = MethodHandles.lookup().defineHiddenClass(out.compiled().bytecode(), true);
        assertTrue(Arrays.stream(lookup.lookupClass().getDeclaredMethods())
                .anyMatch(m -> m.getName().equals("run$1")));
        var run = lookup.findStatic(lookup.lookupClass(), "run", MethodType.methodType(void.class));
        var thrown = assertThrows(Throwable.class, run::invoke);
        assertEquals(ArithmeticException.class, thrown.getClass());
    }

    @Test
    public void test00000JumpIntoHandlerOfAnotherChunkWhoseRangeCrossesChunks() throws Throwable {
        runExpectingFailure(true);
    }

    @Test
    public void test00001JumpIntoHandlerOfAnotherChunkWhoseRangeStaysInItsChunk() throws Throwable {
        runExpectingFailure(false);
    }
}
