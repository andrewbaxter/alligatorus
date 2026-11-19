package compilerxyz.main.tests;

import static compilerxyz.main.tests.T0130DropThrowTest.dynTrue;
import static compilerxyz.main.tests.T0130DropThrowTest.messages;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.SourceId;
import compilerxyz.main.eval.dynamic.CodeDynamic;
import compilerxyz.main.eval.dynamic.CodeLoc;
import compilerxyz.main.eval.dynamic.JavaBytecode;
import compilerxyz.main.eval.dynamic.JavaBytecodeInsn;
import compilerxyz.main.eval.dynamic.JavaBytecodeInsnBody;
import compilerxyz.main.eval.dynamic.JavaBytecodeLocTable;
import compilerxyz.main.eval.dynamic.JavaBytecodeRenderRefs;
import compilerxyz.main.eval.dynamic.JavaBytecodeReturn;
import compilerxyz.main.eval.dynamic.JavaBytecodeSequence;
import compilerxyz.main.eval.dynamic.JavaInternalName;
import compilerxyz.main.eval.dynamic.JavaMethodDescriptor;
import compilerxyz.main.eval.dynamic.JvmConstants;
import compilerxyz.main.langhelp.Compile;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Arrays;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;

public final class T0240SplitDeterminismTest {
    private static final JavaInternalName OWNER =
            JavaInternalName.of("compilerxyz/main/tests/T0240SplitDeterminismGenerated");
    private static final int LIVE = 24;
    private static final int MANY = 2500;
    private static final int COMPILES = 4;

    private static CodeDynamic code(JavaBytecode bytecode) {
        return new CodeDynamic(CodeLoc.Infallible.INSTANCE, bytecode);
    }

    private static JavaBytecodeInsn nop() {
        return new JavaBytecodeInsn(TList.of(), Opt.none(), new JavaBytecodeInsnBody.Op(Opcodes.NOP));
    }

    private static CodeDynamic located(long expr) {
        return new CodeDynamic(new CodeLoc.Some(new QExprId(new SourceId(1), Opt.some(expr), Opt.none())), nop());
    }

    @Test
    public void test00000LastChunkEndsInDeadCodeWithSeveralLines() throws Throwable {
        var nops = new JavaBytecodeSequence();
        for (int i = 0; i < 70000; i++) nops.add(code(nop()));
        var body = new JavaBytecodeSequence()
                .add(code(nops))
                .add(code(new JavaBytecodeReturn(Opt.none())))
                .add(located(1))
                .add(located(2))
                .add(located(3));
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
                "split trailing lines");
        cw.visitEnd();
        var lookup = MethodHandles.lookup().defineHiddenClass(cw.toByteArray(), true);
        assertTrue(Arrays.stream(lookup.lookupClass().getDeclaredMethods())
                .anyMatch(m -> m.getName().equals("run$1")));
        lookup.findStatic(lookup.lookupClass(), "run", MethodType.methodType(void.class))
                .invoke();
    }

    private static SourceExpr dynLong(TestMb mb, int value) {
        return mb.as(mb.num(value), mb.typesLong());
    }

    private static SourceExpr log(TestMb mb, SourceExpr text) {
        return mb.call(mb.log(), text);
    }

    private static TMap<String, SourceModule> liveAcrossChunks() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var body = new TList<SourceExpr>();
        for (int i = 0; i < LIVE; i++) {
            body.add(mb.bind("x" + i, e.ifElse(dynTrue(mb), dynLong(mb, i), dynLong(mb, -i))));
        }
        for (int k = 0; k < 2; k++) {
            var arm = new TList<SourceExpr>();
            for (int i = 0; i < MANY; i++) arm.add(log(mb, e.cat(e.dstr("a"), e.toStr(dynLong(mb, i)))));
            arm.add(mb.return_("arm" + k, dynLong(mb, k)));
            body.add(mb.bind("y" + k, e.ifElse(dynTrue(mb), mb.labeled("arm" + k, mb.seq(arm)), dynLong(mb, -k))));
        }
        var tried = new TList<SourceExpr>();
        for (int i = 0; i < MANY; i++) tried.add(log(mb, e.cat(e.dstr("t"), e.toStr(dynLong(mb, i)))));
        tried.add(mb.throw_(e.cat(e.dstr("boom"), e.toStr(e.v("x0")))));
        var handler = new TList<SourceExpr>();
        handler.add(log(mb, mb.scopeUse("err")));
        for (int i = 0; i < LIVE; i++) handler.add(log(mb, e.toStr(e.v("x" + i))));
        body.add(mb.tryCatchFinally(
                mb.seq(tried), Opt.some(new TestMb.Catch("err", mb.typesString(), mb.seq(handler))), Opt.none()));
        for (int k = 0; k < 2; k++) body.add(log(mb, e.toStr(e.v("y" + k))));
        var modules = new TMap<String, SourceModule>();
        modules.put("main", new SourceModule.V1(body));
        return modules;
    }

    @Test
    public void test00100ParallelCompilesRenderIdenticalBytecode() throws Exception {
        var pool = Executors.newFixedThreadPool(COMPILES);
        try {
            var futures = new TList<Future<Compile.CompileResult>>();
            for (int i = 0; i < COMPILES; i++) {
                futures.add(pool.submit(() -> Helpers.compileCaptured(liveAcrossChunks())));
            }
            var results = new TList<Compile.CompileResult>();
            for (var future : futures) results.add(future.get());
            results.add(Helpers.compileCaptured(liveAcrossChunks()));
            var first = results.get(0);
            var expected = new TList<String>();
            for (int k = 0; k < 2; k++) {
                for (int i = 0; i < MANY; i++) expected.add("a" + i);
            }
            for (int i = 0; i < MANY; i++) expected.add("t" + i);
            expected.add("boom0");
            for (int i = 0; i < LIVE; i++) expected.add(Integer.toString(i));
            expected.add("0");
            expected.add("1");
            assertIterableEquals(expected, messages(first));
            assertTrue(first.bytecode().keySet().stream()
                    .anyMatch(name -> Helpers.disassembled(first, name).contains("$1(I[Ljava/lang/Object;[J)I")));
            for (var other : results) {
                assertIterableEquals(first.bytecode().keySet(), other.bytecode().keySet());
                for (var name : first.bytecode().keySet()) {
                    assertArrayEquals(
                            first.bytecode().getOpt(name).optUnwrap(),
                            other.bytecode().getOpt(name).optUnwrap(),
                            name);
                }
            }
            assertEquals(COMPILES + 1, results.size());
        } finally {
            pool.shutdown();
        }
    }
}
