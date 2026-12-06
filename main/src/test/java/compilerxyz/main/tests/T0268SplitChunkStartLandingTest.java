package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;

import compilerxyz.main.eval.JumpKey;
import compilerxyz.main.eval.dynamic.CodeDynamic;
import compilerxyz.main.eval.dynamic.CodeLoc;
import compilerxyz.main.eval.dynamic.JavaBytecode;
import compilerxyz.main.eval.dynamic.JavaBytecodeInsn;
import compilerxyz.main.eval.dynamic.JavaBytecodeInsnBody;
import compilerxyz.main.eval.dynamic.JavaBytecodeJump;
import compilerxyz.main.eval.dynamic.JavaBytecodeLand;
import compilerxyz.main.eval.dynamic.JavaBytecodeReg;
import compilerxyz.main.eval.dynamic.JavaBytecodeRenderRefs;
import compilerxyz.main.eval.dynamic.JavaBytecodeReturn;
import compilerxyz.main.eval.dynamic.JavaBytecodeSequence;
import compilerxyz.main.eval.dynamic.JavaClassOutput;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JavaInternalName;
import compilerxyz.main.eval.dynamic.JavaMethodDescriptor;
import compilerxyz.main.eval.dynamic.JvmConstants;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.Opcodes;

public final class T0268SplitChunkStartLandingTest {
    private static final JavaInternalName OWNER =
            JavaInternalName.of("compilerxyz/main/tests/T0268SplitChunkStartLandingGenerated");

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
    public void test00000ChunkStartsAtLandingReachedOnlyFromItsOwnChunk() throws Throwable {
        for (int lead = 2120; lead <= 2140; lead++) {
            var l = new JumpKey();
            var m = new JumpKey();
            var after = new JumpKey();
            var p = new JavaBytecodeReg(JavaDataDescriptor.DESC_INT);
            var q = new JavaBytecodeReg(JavaDataDescriptor.DESC_INT);
            var five = new JavaBytecodeReg(JavaDataDescriptor.DESC_INT);
            var body = new JavaBytecodeSequence()
                    .add(nops(lead))
                    .add(code(new JavaBytecodeJump(m)))
                    .add(code(new JavaBytecodeLand(l, TList.of(p))))
                    .add(code(new JavaBytecodeJump(after, TList.of(p))))
                    .add(code(new JavaBytecodeLand(m)))
                    .add(code(new JavaBytecodeInsn(
                            TList.of(), Opt.some(five), new JavaBytecodeInsnBody.Op(Opcodes.ICONST_5))))
                    .add(code(new JavaBytecodeJump(l, TList.of(five))))
                    .add(code(new JavaBytecodeLand(after, TList.of(q))))
                    .add(nops(70000))
                    .add(code(new JavaBytecodeReturn(Opt.some(q))));
            var out = new JavaClassOutput(
                    OWNER,
                    Opcodes.V21,
                    Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL,
                    JvmConstants.INTNAME_OBJECT,
                    TList.of());
            body.render(
                    out,
                    Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
                    "run",
                    JavaMethodDescriptor.fromParts(JavaDataDescriptor.DESC_INT),
                    TList.of(),
                    new JavaBytecodeRenderRefs(OWNER, "x"),
                    "split chunk start landing " + lead);
            var lookup = MethodHandles.lookup().defineHiddenClass(out.compiled().bytecode(), true);
            assertEquals(
                    5,
                    (int) lookup.findStatic(lookup.lookupClass(), "run", MethodType.methodType(int.class))
                            .invoke(),
                    "lead " + lead);
        }
    }
}
