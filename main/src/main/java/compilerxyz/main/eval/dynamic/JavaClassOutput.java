package compilerxyz.main.eval.dynamic;

import compilerxyz.main.eval.QExprId;
import compilerxyz.prelude.util.IList;
import compilerxyz.prelude.util.TList;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;

public final class JavaClassOutput {
    private static final int POOL_LIMIT = 65534;
    private static final int LOC_LIMIT = 65535;
    private static final int SCAFFOLD_RESERVE = 4096;

    static final class Target {
        final JavaInternalName name;
        final ClassWriter writer;
        final JavaBytecodeLocTable locTable = new JavaBytecodeLocTable();
        private final JavaClassPool pool;

        private Target(JavaInternalName name, ClassWriter writer) {
            this.name = name;
            this.writer = writer;
            this.pool = new JavaClassPool(name);
        }

        boolean fits(JavaClassPool method, TList<QExprId> locs, int reserve) {
            return pool.size() + pool.missing(method) + reserve <= POOL_LIMIT - SCAFFOLD_RESERVE
                    && locTable.size() + locTable.missing(locs) <= LOC_LIMIT - SCAFFOLD_RESERVE;
        }

        void place(JavaClassPool method) {
            pool.addAll(method);
        }
    }

    private final Target main;
    private final TList<Target> companions = new TList<>();

    public JavaClassOutput(JavaInternalName name, ClassWriter writer) {
        this.main = new Target(name, writer);
    }

    public JavaBytecodeLocTable locTable() {
        return main.locTable;
    }

    Target main() {
        return main;
    }

    Target chunkTarget(JavaClassPool method, TList<QExprId> locs, int mainReserve) {
        if (main.fits(method, locs, mainReserve)) return main;
        if (!companions.isEmpty()) {
            var last = companions.get(companions.size() - 1);
            if (last.fits(method, locs, 0)) return last;
        }
        var name = JavaInternalName.of(main.name.value() + "$" + Prefixes.COMPANION_PREFIX + companions.size());
        var writer = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS) {
            @Override
            protected String getCommonSuperClass(String type1, String type2) {
                return JvmConstants.INTNAME_OBJECT.value();
            }
        };
        writer.visit(
                Opcodes.V11,
                Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL | Opcodes.ACC_SUPER,
                name.value(),
                null,
                JvmConstants.INTNAME_OBJECT.value(),
                null);
        var companion = new Target(name, writer);
        if (!companion.fits(method, locs, 0)) {
            throw new IllegalStateException("method chunk exceeds the class limits of an empty companion class: "
                    + method.size() + " constant pool entries, " + locs.size() + " source locations");
        }
        companions.add(companion);
        return companion;
    }

    public JavaClassCompiled compiled() {
        main.writer.visitEnd();
        var out = new TList<JavaClassCompanion>(companions.size());
        for (var companion : companions) {
            companion.writer.visitEnd();
            out.add(new JavaClassCompanion(
                    companion.name.value().replace('/', '.'),
                    companion.writer.toByteArray(),
                    companion.locTable.locs()));
        }
        return new JavaClassCompiled(main.writer.toByteArray(), main.locTable.locs(), IList.from(out));
    }
}
