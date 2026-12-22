package compilerxyz.main.eval.dynamic;

import compilerxyz.main.eval.QExprId;
import compilerxyz.prelude.util.IList;
import compilerxyz.prelude.util.TList;
import org.objectweb.asm.Opcodes;

public final class JavaClassOutput {
    private final JavaClassOutputTarget main;
    private final int version;
    private final TList<JavaClassOutputTarget> companions = new TList<>();

    public JavaClassOutput(
            JavaInternalName name,
            int version,
            int access,
            JavaInternalName superName,
            TList<JavaInternalName> interfaces) {
        this.version = version;
        this.main = new JavaClassOutputTarget(name, version, access, superName, interfaces);
    }

    public JavaInternalName name() {
        return main.name;
    }

    JavaClassOutputTarget main() {
        return main;
    }

    public void declareField(int access, String fieldName, JavaDataDescriptor desc) {
        main.declareField(access, fieldName, desc);
    }

    public void permitSubclass(JavaInternalName subclass) {
        var pool = new JavaClassPool();
        pool.utf8("PermittedSubclasses");
        pool.classRef(subclass.value());
        main.place(pool, TList.of(), "permitted subclass " + subclass.value());
        main.writer.visitPermittedSubclass(subclass.value());
    }

    private JavaInternalName companionName(int index) {
        return JavaInternalName.of(main.name.value() + "$" + Prefixes.COMPANION_PREFIX + index);
    }

    TList<JavaInternalName> chunkOwnerCandidates(int chunks) {
        var out = new TList<JavaInternalName>(companions.size() + chunks);
        for (var companion : companions) out.add(companion.name);
        for (int i = 0; i < chunks; i++) out.add(companionName(companions.size() + i));
        return out;
    }

    JavaClassOutputTarget placeChunk(
            JavaClassPool chunk, TList<QExprId> locs, TList<JavaClassPool> mainDemand, String what) {
        var demand = new TList<JavaClassPool>(mainDemand.size() + 1);
        demand.add(chunk);
        demand.addAll(mainDemand);
        if (main.fits(demand, locs)) {
            main.place(chunk, locs, what);
            return main;
        }
        for (var companion : companions) {
            if (companion.fits(TList.of(chunk), locs)) {
                companion.place(chunk, locs, what);
                return companion;
            }
        }
        var companion = new JavaClassOutputTarget(
                companionName(companions.size()),
                version,
                Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL | Opcodes.ACC_SUPER,
                JvmConstants.INTNAME_OBJECT,
                TList.of());
        companion.place(chunk, locs, what);
        companions.add(companion);
        return companion;
    }

    public TList<Integer> poolModelSizes() {
        var out = new TList<Integer>(companions.size() + 1);
        out.add(main.poolModelSize());
        for (var companion : companions) out.add(companion.poolModelSize());
        return out;
    }

    public JavaClassCompiled compiled() {
        var mainBytes = main.bytes();
        var out = new TList<JavaClassCompanion>(companions.size());
        for (var companion : companions) {
            out.add(new JavaClassCompanion(
                    companion.name.value().replace('/', '.'), companion.bytes(), companion.locTable.locs()));
        }
        return new JavaClassCompiled(mainBytes, main.locTable.locs(), IList.from(out));
    }
}
