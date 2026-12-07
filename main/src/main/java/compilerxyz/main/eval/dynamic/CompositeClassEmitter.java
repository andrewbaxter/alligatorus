package compilerxyz.main.eval.dynamic;

import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.Type;
import compilerxyz.prelude.util.TList;
import org.objectweb.asm.Opcodes;

public final class CompositeClassEmitter {
    private CompositeClassEmitter() {}

    public static final String BINARY_NAME_PREFIX = "compilerxyz.main.eval.gen.Composite$";

    public static String slotFieldName(int slotIndex) {
        return "_" + slotIndex;
    }

    public static JavaDataDescriptor slotDescriptor(ExprContext xx, Type t) {
        return JvmSort.descriptor(xx, t);
    }

    public static JavaDataDescriptor slotStorage(JavaDataDescriptor valueDesc) {
        return valueDesc.isReference() ? JvmConstants.DESC_OBJECT : valueDesc;
    }

    public static JavaBytecodeReg slotRead(
            JavaBytecodeBuilder b,
            JavaInternalName klass,
            String fieldName,
            JavaDataDescriptor valueDesc,
            JavaBytecodeReg base) {
        var stored = b.getField(klass, fieldName, slotStorage(valueDesc), base);
        return valueDesc.isReference() ? b.checkcast(valueDesc, stored) : stored;
    }

    public static void slotWrite(
            JavaBytecodeBuilder b,
            JavaInternalName klass,
            String fieldName,
            JavaDataDescriptor valueDesc,
            JavaBytecodeReg base,
            JavaBytecodeReg value) {
        b.putField(klass, fieldName, slotStorage(valueDesc), base, value);
    }

    public static Object slotGet(Class<?> klass, int slotIndex, Object host) {
        try {
            return klass.getField(slotFieldName(slotIndex)).get(host);
        } catch (NoSuchFieldException | IllegalAccessException e) {
            throw new AssertionError(
                    "CompositeClassEmitter: cannot read slot " + slotIndex + " of " + klass.getName(), e);
        }
    }

    public static Object construct(ExprContext xx, TList<Type> sortedTypes, Object[] slotValues) {
        var klass = getOrEmit(xx, sortedTypes);
        try {
            var obj = klass.getConstructor().newInstance();
            for (int i = 0; i < slotValues.length; i++) {
                klass.getField(slotFieldName(i)).set(obj, slotValues[i]);
            }
            return obj;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("CompositeClassEmitter: " + klass.getName() + " construction failed", e);
        }
    }

    public static String binaryName(TList<JavaDataDescriptor> slotDescs) {
        var sb = new StringBuilder(BINARY_NAME_PREFIX);
        sb.append(slotDescs.size());
        int runStart = 0;
        for (int i = 1; i <= slotDescs.size(); i++) {
            if (i < slotDescs.size() && slotDescs.get(i).equals(slotDescs.get(runStart))) continue;
            sb.append('#').append(i - runStart).append(slotDescs.get(runStart).storageTag());
            runStart = i;
        }
        return sb.toString();
    }

    public static Class<?> getOrEmit(ExprContext xx, TList<Type> sortedTypes) {
        if (sortedTypes.isEmpty()) return CompositeUnit.class;
        var slotDescs = new TList<JavaDataDescriptor>(sortedTypes.size());
        for (var t : sortedTypes) slotDescs.add(slotStorage(slotDescriptor(xx, t)));
        var binaryName = binaryName(slotDescs);
        var dynamic = xx.vx.ix.dynamic;
        var cache = dynamic.compositeCache;
        var existing = cache.get(binaryName);
        if (existing != null) {
            return existing;
        }

        var loader = dynamic.classLoaderOrCreate(new TList<>());
        loader.registerCompiled(binaryName, emitCompiled(binaryName, slotDescs));
        Class<?> defined;
        try {
            defined = Class.forName(binaryName, true, loader);
        } catch (ClassNotFoundException e) {
            throw new AssertionError("CompositeClassEmitter: freshly-registered class not loadable: " + binaryName, e);
        }
        cache.put(binaryName, defined);
        return defined;
    }

    public static JavaClassCompiled emitCompiled(String binaryName, TList<JavaDataDescriptor> slotDescs) {
        var ownName = JavaInternalName.of(binaryName.replace('.', '/'));
        var out = new JavaClassOutput(
                ownName,
                Opcodes.V11,
                Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL | Opcodes.ACC_SUPER,
                JvmConstants.INTNAME_OBJECT,
                TList.of());
        for (int i = 0; i < slotDescs.size(); i++) {
            out.declareField(Opcodes.ACC_PUBLIC, slotFieldName(i), slotDescs.get(i));
        }
        var b = new JavaBytecodeBuilder(CodeLoc.Infallible.INSTANCE);
        var self = b.loadIndexed(0, JavaDataDescriptor.fromInternalName(ownName));
        b.invokeSpecialVoid(JvmConstants.INTNAME_OBJECT, "<init>", JavaMethodDescriptor.VOID_NOARGS, self);
        b.retVoid();
        var seq = new JavaBytecodeSequence();
        seq.add(b.code());
        JavaBytecodeUtils.renderIndexed(
                seq, out, Opcodes.ACC_PUBLIC, "<init>", JavaMethodDescriptor.VOID_NOARGS, binaryName + ".<init>");
        return out.compiled();
    }
}
