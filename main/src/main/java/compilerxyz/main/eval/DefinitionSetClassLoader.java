package compilerxyz.main.eval;

import compilerxyz.main.eval.dynamic.CompositeClassEmitter;
import compilerxyz.main.eval.dynamic.JavaClassCompiled;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.langhelp.GlobalContext;
import compilerxyz.prelude.util.IList;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import compilerxyz.prelude.util.TOrderedMap;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

public final class DefinitionSetClassLoader extends ClassLoader {

    private final GlobalContext gx;
    private final TList<DefinitionSetClassLoader> dependencyLoaders;
    private final TMap<String, byte[]> pendingBytecode = new TMap<>();
    private final TMap<String, TOrderedMap<String, Object>> pendingExternals = new TMap<>();
    private final TMap<String, IList<QExprId>> pendingLocs = new TMap<>();

    public DefinitionSetClassLoader(
            GlobalContext gx, ClassLoader parent, TList<DefinitionSetClassLoader> dependencyLoaders) {
        super(parent);
        this.gx = gx;
        this.dependencyLoaders = dependencyLoaders;
    }

    public void registerClass(String binaryName, byte[] bytecode) {
        if (gx.captureBytecode) {
            gx.capturedBytecode.put(binaryName, bytecode);
        }
        pendingBytecode.put(binaryName, bytecode);
    }

    public void registerCompiled(String binaryName, JavaClassCompiled compiled) {
        if (gx.captureBytecode) {
            gx.capturedCompiled.put(binaryName, compiled);
        }
        registerClass(binaryName, compiled.bytecode());
        pendingLocs.put(binaryName, compiled.locs());
        for (var companion : compiled.companions()) {
            registerClass(companion.binaryName(), companion.bytecode());
            pendingLocs.put(companion.binaryName(), companion.locs());
        }
    }

    public void registerExternals(String binaryName, TOrderedMap<String, Object> staticFieldValues) {
        pendingExternals.put(binaryName, staticFieldValues);
    }

    public Opt<QExprId> locate(StackTraceElement frame) {
        if (pendingBytecode.getOpt(frame.getClassName()).optIsNone()) {
            for (var dep : dependencyLoaders) {
                var found = dep.locate(frame);
                if (found.optIsSome()) return found;
            }
            return Opt.none();
        }
        var locsOpt = pendingLocs.getOpt(frame.getClassName());
        if (locsOpt.optIsNone()) return Opt.none();
        var locs = locsOpt.optUnwrap();
        var line = frame.getLineNumber();
        if (line < 1 || line > locs.size()) return Opt.none();
        return Opt.some(locs.get(line - 1));
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
        synchronized (getClassLoadingLock(name)) {
            var loaded = findLoadedClass(name);
            if (loaded != null) return loaded;
            if (pendingBytecode.getOpt(name).optIsSome() || name.startsWith(CompositeClassEmitter.BINARY_NAME_PREFIX)) {
                var found = findClass(name);
                if (resolve) resolveClass(found);
                return found;
            }
        }
        return super.loadClass(name, resolve);
    }

    @Override
    protected Class<?> findClass(String name) throws ClassNotFoundException {
        var bytesOpt = pendingBytecode.getOpt(name);
        if (bytesOpt.optIsSome()) {
            var bytes = bytesOpt.optUnwrap();
            var defined = defineClass(name, bytes, 0, bytes.length);
            var externalsOpt = pendingExternals.getOpt(name);
            if (externalsOpt.optIsSome()) {
                var externals = externalsOpt.optUnwrap();
                for (var entry : externals.entrySet()) {
                    Field field;
                    try {
                        field = defined.getDeclaredField(entry.getKey());
                    } catch (NoSuchFieldException e) {
                        throw new AssertionError(
                                "External field " + entry.getKey() + " not declared on generated class " + name, e);
                    }
                    if (!Modifier.isStatic(field.getModifiers())) {
                        throw new AssertionError("External field " + entry.getKey() + " must be static");
                    }
                    field.setAccessible(true);
                    try {
                        field.set(null, entry.getValue());
                    } catch (IllegalAccessException e) {
                        throw new AssertionError(e);
                    }
                }
            }
            return defined;
        }
        if (name.startsWith(CompositeClassEmitter.BINARY_NAME_PREFIX)) {
            var rest = name.substring(CompositeClassEmitter.BINARY_NAME_PREFIX.length());
            int i = 0;
            while (i < rest.length() && Character.isDigit(rest.charAt(i))) i++;
            if (i == 0) {
                throw new IllegalArgumentException("CompositeClassEmitter::decodeBinaryName: missing arity: " + name);
            }
            var arity = Integer.parseInt(rest.substring(0, i));
            var slotDescs = new TList<JavaDataDescriptor>(arity);
            while (i < rest.length()) {
                if (rest.charAt(i) != '#') {
                    throw new IllegalArgumentException(
                            "CompositeClassEmitter::decodeBinaryName: expected run marker at " + i + ": " + name);
                }
                int countStart = ++i;
                while (i < rest.length() && Character.isDigit(rest.charAt(i))) i++;
                if (i == countStart || i >= rest.length()) {
                    throw new IllegalArgumentException(
                            "CompositeClassEmitter::decodeBinaryName: malformed run at " + countStart + ": " + name);
                }
                var count = Integer.parseInt(rest.substring(countStart, i));
                var storage = JavaDataDescriptor.fromStorageTag(rest.charAt(i));
                i++;
                for (int k = 0; k < count; k++) slotDescs.add(storage);
            }
            if (slotDescs.size() != arity) {
                throw new IllegalArgumentException("CompositeClassEmitter::decodeBinaryName: arity "
                        + arity
                        + " does not match "
                        + slotDescs.size()
                        + " slots: "
                        + name);
            }
            registerCompiled(name, CompositeClassEmitter.emitCompiled(name, slotDescs));
            return findClass(name);
        }
        for (var dep : dependencyLoaders) {
            if (dep.owns(name)) return dep.loadClass(name);
        }
        throw new ClassNotFoundException(name);
    }

    private boolean owns(String name) {
        if (pendingBytecode.getOpt(name).optIsSome()) return true;
        for (var dep : dependencyLoaders) {
            if (dep.owns(name)) return true;
        }
        return false;
    }
}
