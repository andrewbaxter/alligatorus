package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import compilerxyz.main.eval.dynamic.CodeDynamic;
import compilerxyz.main.eval.dynamic.CodeLoc;
import compilerxyz.main.eval.dynamic.JavaBytecode;
import compilerxyz.main.eval.dynamic.JavaBytecodeInsn;
import compilerxyz.main.eval.dynamic.JavaBytecodeInsnBody;
import compilerxyz.main.eval.dynamic.JavaBytecodePendingStack;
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
import org.objectweb.asm.tree.LdcInsnNode;

public final class T0242SplitStackDemotionTest {
    private static final JavaInternalName OWNER =
            JavaInternalName.of("compilerxyz/main/tests/T0242SplitStackDemotionGenerated");

    private static CodeDynamic code(JavaBytecode bytecode) {
        return new CodeDynamic(CodeLoc.Infallible.INSTANCE, bytecode);
    }

    private static JavaBytecodeReg ldc(JavaBytecodeSequence seq, JavaDataDescriptor desc, Object value) {
        var out = new JavaBytecodeReg(desc);
        seq.add(code(new JavaBytecodeInsn(
                TList.of(), Opt.some(out), new JavaBytecodeInsnBody.Node(new LdcInsnNode(value), true))));
        return out;
    }

    private static JavaBytecodeReg op(JavaBytecodeSequence seq, int opcode, TList<JavaBytecodeReg> args) {
        var out = new JavaBytecodeReg(JavaDataDescriptor.DESC_LONG);
        seq.add(code(new JavaBytecodeInsn(args, Opt.some(out), new JavaBytecodeInsnBody.Op(opcode))));
        return out;
    }

    @Test
    public void test00000PendingValuesConsumedOldestFirst() throws Throwable {
        int n = 150_000;
        var body = new JavaBytecodeSequence();
        var values = new TList<JavaBytecodeReg>(n);
        long expected = 0;
        for (int i = 0; i < n; i++) {
            values.add(op(body, Opcodes.I2L, TList.of(ldc(body, JavaDataDescriptor.DESC_INT, 40000 + i % 1000))));
            expected += 40000 + i % 1000;
        }
        var acc = ldc(body, JavaDataDescriptor.DESC_LONG, 0L);
        for (var value : values) acc = op(body, Opcodes.LADD, TList.of(acc, value));
        body.add(code(new JavaBytecodeReturn(Opt.some(acc))));
        var out = new JavaClassOutput(
                OWNER, Opcodes.V21, Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL, JvmConstants.INTNAME_OBJECT, TList.of());
        body.render(
                out,
                Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
                "run",
                JavaMethodDescriptor.fromParts(JavaDataDescriptor.DESC_LONG, TList.of()),
                TList.of(),
                new JavaBytecodeRenderRefs(OWNER, "x"),
                "stack demotion");
        var compiled = out.compiled();
        var lookup = MethodHandles.lookup();
        for (var companion : compiled.companions()) lookup.defineClass(companion.bytecode());
        var main = lookup.defineClass(compiled.bytecode());
        long sum = (long) lookup.findStatic(main, "run", MethodType.methodType(long.class))
                .invoke();
        assertEquals(expected, sum);
    }

    @Test
    public void test00100OldestFirstDemotionKeepsLinksShort() {
        int n = 150_000;
        var stack = new JavaBytecodePendingStack();
        var regs = new TList<JavaBytecodeReg>(n);
        for (int i = 0; i < n; i++) {
            var reg = new JavaBytecodeReg(JavaDataDescriptor.DESC_LONG);
            regs.add(reg);
            stack.pendingPush(reg);
        }
        for (int i = 0; i < n - 1; i++) {
            stack.pendingRemove(regs.get(i).key);
            assertEquals(n - 1 - i, stack.pendingSize());
            assertEquals(n - 1, stack.pendingTop());
            assertTrue(stack.pendingLinkDepth(i) <= 2);
            assertEquals(-1, stack.pendingLiveBelow(i));
            assertEquals(1, stack.pendingLinkDepth(i));
        }
        stack.pendingPopTop();
        assertTrue(stack.pendingIsEmpty());
    }
}
