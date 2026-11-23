package compilerxyz.main.eval.dynamic;

import compilerxyz.main.eval.QExprId;
import compilerxyz.prelude.util.TList;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;

final class JavaClassOutputTarget {
    private static final int POOL_LIMIT = 65534;
    private static final int LOC_LIMIT = 65535;

    final JavaInternalName name;
    final ClassWriter writer;
    final JavaBytecodeLocTable locTable = new JavaBytecodeLocTable();
    private final JavaClassPool pool;

    JavaClassOutputTarget(
            JavaInternalName name,
            int version,
            int access,
            JavaInternalName superName,
            TList<JavaInternalName> interfaces) {
        this.name = name;
        this.writer = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS) {
            @Override
            protected String getCommonSuperClass(String type1, String type2) {
                return JvmConstants.INTNAME_OBJECT.value();
            }
        };
        var interfaceNames = new String[interfaces.size()];
        for (int i = 0; i < interfaceNames.length; i++)
            interfaceNames[i] = interfaces.get(i).value();
        writer.visit(
                version, access, name.value(), null, superName.value(), interfaces.isEmpty() ? null : interfaceNames);
        this.pool = new JavaClassPool(name, superName, interfaces);
    }

    boolean fits(TList<JavaClassPool> demand, TList<QExprId> locs) {
        return pool.size() + pool.missing(demand) <= POOL_LIMIT
                && locTable.size() + locTable.missing(locs) <= LOC_LIMIT;
    }

    void place(JavaClassPool demand, TList<QExprId> locs, String what) {
        if (!fits(TList.of(demand), locs)) {
            throw new IllegalStateException(what + " does not fit the class limits of " + name.value() + ": "
                    + pool.size() + " + " + demand.size() + " constant pool entries, " + locTable.size() + " + "
                    + locs.size() + " source locations");
        }
        pool.addAll(demand);
    }

    int poolModelSize() {
        return pool.size();
    }

    byte[] bytes() {
        writer.visitEnd();
        var bytes = writer.toByteArray();
        int actual = new ClassReader(bytes).getItemCount() - 1;
        if (actual > POOL_LIMIT) {
            throw new IllegalStateException("constant pool model under-counted " + name.value() + ": " + actual
                    + " entries written, " + pool.size() + " modelled, limit " + POOL_LIMIT);
        }
        return bytes;
    }

    void declareField(int access, String fieldName, JavaDataDescriptor desc) {
        place(JavaClassPool.ofField(fieldName, desc.value()), TList.of(), "field " + fieldName);
        writer.visitField(access, fieldName, desc.value(), null, null).visitEnd();
    }
}
