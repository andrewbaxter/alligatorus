package compilerxyz.main.tests;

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
import compilerxyz.main.eval.dynamic.JavaBytecodeLocTable;
import compilerxyz.main.eval.dynamic.JavaBytecodeReg;
import compilerxyz.main.eval.dynamic.JavaBytecodeRenderRefs;
import compilerxyz.main.eval.dynamic.JavaBytecodeReturn;
import compilerxyz.main.eval.dynamic.JavaBytecodeSequence;
import compilerxyz.main.eval.dynamic.JavaBytecodeThrow;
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
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;

public final class T0238SplitDeadHandlerPrefixTest {
    private static final JavaInternalName OWNER =
            JavaInternalName.of("compilerxyz/main/tests/T0238SplitDeadHandlerPrefixGenerated");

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

    @Test
    public void test00000ChunkCutInsideDeadCodeBeforeHandlerLanding() throws Throwable {
        var handler = new JumpKey();
        var after = new JumpKey();
        var exception =
                new JavaBytecodeReg(JavaDataDescriptor.fromInternalName(JavaInternalName.fromClass(Throwable.class)));
        var body = new JavaBytecodeSequence()
                .add(code(new JavaBytecodeGuarded(handler, nops(10))))
                .add(nops(2000))
                .add(code(new JavaBytecodeJump(after)))
                .add(nops(400))
                .add(code(new JavaBytecodeLand(handler, TList.of(exception))))
                .add(code(new JavaBytecodeThrow(exception)))
                .add(code(new JavaBytecodeLand(after)))
                .add(nops(70000))
                .add(code(new JavaBytecodeReturn(Opt.none())));
        var cw = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS);
        cw.visit(
                Opcodes.V21,
                Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL,
                OWNER.value(),
                null,
                JvmConstants.INTNAME_OBJECT.value(),
                null);
        body.render(
                cw,
                Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
                "run",
                JavaMethodDescriptor.VOID_NOARGS,
                TList.of(),
                new JavaBytecodeRenderRefs(OWNER, "x"),
                new JavaBytecodeLocTable(),
                "split dead handler prefix");
        cw.visitEnd();
        var lookup = MethodHandles.lookup().defineHiddenClass(cw.toByteArray(), true);
        assertTrue(Arrays.stream(lookup.lookupClass().getDeclaredMethods())
                .anyMatch(m -> m.getName().equals("run$1")));
        lookup.findStatic(lookup.lookupClass(), "run", MethodType.methodType(void.class))
                .invoke();
    }
}
