package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.SourceId;
import compilerxyz.main.eval.dynamic.CodeDynamic;
import compilerxyz.main.eval.dynamic.CodeLoc;
import compilerxyz.main.eval.dynamic.JavaBytecode;
import compilerxyz.main.eval.dynamic.JavaBytecodeInsn;
import compilerxyz.main.eval.dynamic.JavaBytecodeInsnBody;
import compilerxyz.main.eval.dynamic.JavaBytecodeReg;
import compilerxyz.main.eval.dynamic.JavaBytecodeRenderRefs;
import compilerxyz.main.eval.dynamic.JavaBytecodeReturn;
import compilerxyz.main.eval.dynamic.JavaBytecodeSequence;
import compilerxyz.main.eval.dynamic.JavaClassCompiled;
import compilerxyz.main.eval.dynamic.JavaClassOutput;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JavaInternalName;
import compilerxyz.main.eval.dynamic.JavaMethodDescriptor;
import compilerxyz.main.eval.dynamic.JvmConstants;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.LdcInsnNode;

public final class T0247ClassPoolPlacementTest {
    private static final long BIG = 1_000_000_000_000L;
    private static final int FILL_METHODS = 32;
    private static final int FILL_CONSTANTS = 1000;
    private static final int LOC_LIMIT = 65535;
    private static final JavaMethodDescriptor LONG_NOARGS =
            JavaMethodDescriptor.fromParts(JavaDataDescriptor.DESC_LONG, TList.of());

    private static JavaInternalName owner(String test) {
        return JavaInternalName.of("compilerxyz/main/tests/T0247ClassPoolPlacementGenerated" + test);
    }

    private static JavaClassOutput newOutput(JavaInternalName owner) {
        return new JavaClassOutput(
                owner, Opcodes.V21, Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL, JvmConstants.INTNAME_OBJECT, TList.of());
    }

    private static CodeDynamic code(JavaBytecode bytecode) {
        return new CodeDynamic(CodeLoc.Infallible.INSTANCE, bytecode);
    }

    private static CodeLoc.Some loc(long expr) {
        return new CodeLoc.Some(new QExprId(new SourceId(1), Opt.some(expr), Opt.none()));
    }

    private static void render(JavaClassOutput out, JavaBytecodeSequence body, String name, JavaMethodDescriptor desc) {
        body.render(
                out,
                Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
                name,
                desc,
                TList.of(),
                new JavaBytecodeRenderRefs(out.name(), "x"),
                name);
    }

    private static long sumMethod(JavaClassOutput out, String name, long base, int count, Opt<Long> firstExpr) {
        var body = new JavaBytecodeSequence();
        var acc = new JavaBytecodeReg(JavaDataDescriptor.DESC_LONG);
        body.add(code(new JavaBytecodeInsn(
                TList.of(), Opt.some(acc), new JavaBytecodeInsnBody.Node(new LdcInsnNode(0L), true))));
        long expected = 0;
        for (int i = 0; i < count; i++) {
            var value = new JavaBytecodeReg(JavaDataDescriptor.DESC_LONG);
            var insn = new JavaBytecodeInsn(
                    TList.of(), Opt.some(value), new JavaBytecodeInsnBody.Node(new LdcInsnNode(base + i), true));
            body.add(firstExpr.optIsSome() ? new CodeDynamic(loc(firstExpr.optUnwrap() + i), insn) : code(insn));
            var sum = new JavaBytecodeReg(JavaDataDescriptor.DESC_LONG);
            body.add(code(new JavaBytecodeInsn(
                    TList.of(acc, value), Opt.some(sum), new JavaBytecodeInsnBody.Op(Opcodes.LADD))));
            acc = sum;
            expected += base + i;
        }
        body.add(code(new JavaBytecodeReturn(Opt.some(acc))));
        render(out, body, name, LONG_NOARGS);
        return expected;
    }

    private static long sumMethod(JavaClassOutput out, String name, long base, int count) {
        return sumMethod(out, name, base, count, Opt.none());
    }

    private static void locatedMethod(JavaClassOutput out, String name, long firstExpr, int count) {
        var body = new JavaBytecodeSequence();
        for (int i = 0; i < count; i++) {
            body.add(new CodeDynamic(
                    loc(firstExpr + i),
                    new JavaBytecodeInsn(TList.of(), Opt.none(), new JavaBytecodeInsnBody.Op(Opcodes.NOP))));
        }
        body.add(code(new JavaBytecodeReturn(Opt.none())));
        render(out, body, name, JavaMethodDescriptor.VOID_NOARGS);
    }

    private static void fillLocations(JavaClassOutput out) {
        locatedMethod(out, "locs0", 10_000_000, 40000);
        locatedMethod(out, "locs1", 20_000_000, LOC_LIMIT - 40000);
    }

    private static TMap<String, Long> fill(JavaClassOutput out) {
        var expected = new TMap<String, Long>();
        for (int j = 0; j < FILL_METHODS; j++) {
            var name = "m" + j;
            expected.put(name, sumMethod(out, name, BIG + (long) j * FILL_CONSTANTS, FILL_CONSTANTS));
        }
        return expected;
    }

    private record Loaded(MethodHandles.Lookup lookup, Class<?> main, TList<Class<?>> companions) {
        long invokeLong(String name) throws Throwable {
            return (long) lookup.findStatic(main, name, MethodType.methodType(long.class))
                    .invoke();
        }

        void invokeVoid(String name) throws Throwable {
            lookup.findStatic(main, name, MethodType.methodType(void.class)).invoke();
        }
    }

    private static int poolItems(byte[] bytecode) {
        return new ClassReader(bytecode).getItemCount() - 1;
    }

    private static JavaClassCompiled compiledWithinModel(JavaClassOutput out) {
        var compiled = out.compiled();
        var models = out.poolModelSizes();
        assertEquals(compiled.companions().size() + 1, models.size());
        int mainItems = poolItems(compiled.bytecode());
        assertTrue(mainItems > 0);
        assertTrue(mainItems <= models.get(0), "main pool " + mainItems + " modelled " + models.get(0));
        for (int i = 0; i < compiled.companions().size(); i++) {
            int items = poolItems(compiled.companions().get(i).bytecode());
            assertTrue(items > 0);
            assertTrue(
                    items <= models.get(i + 1), "companion " + i + " pool " + items + " modelled " + models.get(i + 1));
        }
        return compiled;
    }

    private static Loaded load(JavaClassCompiled compiled) throws IllegalAccessException {
        var lookup = MethodHandles.lookup();
        var companions = new TList<Class<?>>(compiled.companions().size());
        for (var companion : compiled.companions()) companions.add(lookup.defineClass(companion.bytecode()));
        return new Loaded(lookup, lookup.defineClass(compiled.bytecode()), companions);
    }

    private static TList<String> methodNames(Class<?> klass) {
        var out = new TList<String>();
        for (var method : klass.getDeclaredMethods()) out.add(method.getName());
        return out;
    }

    private static boolean has(TList<String> names, String name) {
        for (var candidate : names) {
            if (candidate.equals(name)) return true;
        }
        return false;
    }

    private static int chunkCount(TList<String> names, String method) {
        int out = 0;
        for (var candidate : names) {
            if (candidate.startsWith(method + "$")) out++;
        }
        return out;
    }

    @Test
    public void test00000ManyMethodsFillMainThenCompanions() throws Throwable {
        var out = newOutput(owner("Many"));
        int total = 40;
        var expected = new TMap<String, Long>();
        for (int j = 0; j < total; j++) {
            var name = "m" + j;
            expected.put(name, sumMethod(out, name, BIG + (long) j * FILL_CONSTANTS, FILL_CONSTANTS));
        }
        var compiled = compiledWithinModel(out);
        assertEquals(1, compiled.companions().size());
        var loaded = load(compiled);
        var mainNames = methodNames(loaded.main());
        var allNames = new TList<String>();
        allNames.addAll(mainNames);
        allNames.addAll(methodNames(loaded.companions().get(0)));
        for (int j = 0; j < total; j++) {
            var name = "m" + j;
            assertTrue(has(mainNames, name), name);
            assertEquals(j >= FILL_METHODS, chunkCount(allNames, name) > 0, name);
            assertEquals(expected.getOpt(name).optUnwrap(), loaded.invokeLong(name), name);
        }
    }

    @Test
    public void test00100SplitChunksOnCompanionsDriverOnFullMain() throws Throwable {
        var out = newOutput(owner("Driver"));
        var expected = fill(out);
        fillLocations(out);
        expected.put("big", sumMethod(out, "big", BIG * 3, 24000, Opt.some(1_000_000L)));
        var compiled = compiledWithinModel(out);
        assertEquals(LOC_LIMIT, compiled.locs().size());
        assertEquals(1, compiled.companions().size());
        var loaded = load(compiled);
        var mainNames = methodNames(loaded.main());
        assertEquals(FILL_METHODS + 3, mainNames.size());
        assertTrue(has(mainNames, "big"));
        assertEquals(0, chunkCount(mainNames, "big"));
        var companionNames = methodNames(loaded.companions().get(0));
        assertTrue(chunkCount(companionNames, "big") >= 2);
        assertEquals(chunkCount(companionNames, "big"), companionNames.size());
        loaded.invokeVoid("locs0");
        loaded.invokeVoid("locs1");
        for (var entry : expected.entrySet()) {
            assertEquals(entry.getValue(), loaded.invokeLong(entry.getKey()), entry.getKey());
        }
    }

    @Test
    public void test00200ChunkGoesToTheFirstCompanionItFits() throws Throwable {
        var out = newOutput(owner("FirstFit"));
        var expected = fill(out);
        expected.put("pad", sumMethod(out, "pad", BIG * 2, 550));
        fillLocations(out);
        locatedMethod(out, "big", 1_000_000, LOC_LIMIT);
        locatedMethod(out, "big2", 2_000_000, 1000);
        expected.put("tiny", sumMethod(out, "tiny", BIG * 3, 1200));
        var compiled = compiledWithinModel(out);
        assertEquals(LOC_LIMIT, compiled.locs().size());
        assertEquals(2, compiled.companions().size());
        assertEquals(LOC_LIMIT, compiled.companions().get(0).locs().size());
        var loaded = load(compiled);
        var mainNames = methodNames(loaded.main());
        var firstNames = methodNames(loaded.companions().get(0));
        var secondNames = methodNames(loaded.companions().get(1));
        assertEquals(0, chunkCount(mainNames, "big"));
        assertEquals(chunkCount(firstNames, "big") + chunkCount(firstNames, "tiny"), firstNames.size());
        assertEquals(chunkCount(secondNames, "big2"), secondNames.size());
        assertTrue(chunkCount(secondNames, "big2") > 0);
        assertTrue(has(mainNames, "tiny"));
        assertEquals(0, chunkCount(mainNames, "tiny"));
        assertTrue(chunkCount(firstNames, "tiny") >= 2);
        loaded.invokeVoid("locs0");
        loaded.invokeVoid("locs1");
        loaded.invokeVoid("big");
        loaded.invokeVoid("big2");
        for (var entry : expected.entrySet()) {
            assertEquals(entry.getValue(), loaded.invokeLong(entry.getKey()), entry.getKey());
        }
    }

    @Test
    public void test00250DriverThatDoesNotFitAFullMainFailsBeforeChunksSpill() {
        var out = newOutput(owner("FullDriver"));
        fill(out);
        boolean poolFull = false;
        for (int i = 0; !poolFull; i++) {
            try {
                out.declareField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "f" + i, JavaDataDescriptor.DESC_LONG);
            } catch (IllegalStateException full) {
                poolFull = true;
            }
        }
        var e = assertThrows(IllegalStateException.class, () -> sumMethod(out, "big", BIG * 3, 24000));
        var cause = String.valueOf(e.getCause());
        assertTrue(cause.contains("chunk driver of big does not fit the class limits"), cause);
        assertEquals(0, compiledWithinModel(out).companions().size());
    }

    @Test
    public void test00300FieldsCountAgainstThePool() {
        var out = newOutput(owner("Fields"));
        fill(out);
        assertThrows(IllegalStateException.class, () -> {
            for (int i = 0; i < 2000; i++) {
                out.declareField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "f" + i, JavaDataDescriptor.DESC_LONG);
            }
        });
    }
}
