package compilerxyz.lint.reach;

import compilerxyz.prelude.util.IList;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import spoon.reflect.code.CtCatch;
import spoon.reflect.code.CtCatchVariable;
import spoon.reflect.code.CtInvocation;
import spoon.reflect.code.CtStatement;
import spoon.reflect.code.CtThrow;
import spoon.reflect.declaration.CtElement;
import spoon.reflect.declaration.CtType;
import spoon.reflect.reference.CtExecutableReference;
import spoon.reflect.reference.CtTypeReference;

public final class ReflectionChecks {

    static final IList<String> COMPILER_PACKAGES = IList.of("compilerxyz.main", "compilerxyz.prelude");

    private static final IList<String> CLASS_QUERIES = IList.of("isInstance", "isAssignableFrom");
    private static final IList<String> REFLECTIVE_EXCEPTIONS =
            IList.of("java.lang.ClassCastException", "java.lang.ReflectiveOperationException");

    private final List<ConventionChecks.Finding> findings = new ArrayList<>();
    private final Set<String> seen = new HashSet<>();
    private final Set<String> generatedFiles;

    public ReflectionChecks(Set<String> generatedFiles) {
        this.generatedFiles = generatedFiles;
    }

    static boolean inCompilerPackage(CtElement e) {
        CtType<?> type = e instanceof CtType<?> t ? t : e.getParent(CtType.class);
        if (type == null) return false;
        var pkg = type.getTopLevelType().getPackage();
        if (pkg == null) return false;
        String qn = pkg.getQualifiedName();
        for (String prefix : COMPILER_PACKAGES) {
            if (qn.equals(prefix) || qn.startsWith(prefix + ".")) return true;
        }
        return false;
    }

    public List<ConventionChecks.Finding> run(ModelIndex index) {
        for (CtInvocation<?> inv : index.invocations) {
            CtExecutableReference<?> ex = inv.getExecutable();
            if (ex == null || !inCompilerPackage(inv)) continue;
            String name = ex.getSimpleName();
            CtTypeReference<?> owner = ex.getDeclaringType();
            String ownerQn = owner == null ? "" : owner.getQualifiedName();
            if ("java.lang.Class".equals(ownerQn) && CLASS_QUERIES.contains(name)) {
                report(
                        "NoReflectiveQuery",
                        inv,
                        "'Class." + name + "' answers a runtime-shape question; the compiler knows the type"
                                + " (blind-cast with MustCast) or discriminates a sealed type or a tagged OpenUnion.");
            }
            CtTypeReference<?> ret = ex.getType();
            if ("getClass".equals(name)
                    && ex.getParameters().isEmpty()
                    && ret != null
                    && "java.lang.Class".equals(ret.getQualifiedName())) {
                report(
                        "NoReflectiveQuery",
                        inv,
                        "'getClass()' exposes a runtime shape; name the type in messages and discriminate values"
                                + " through sealed switches or tags.");
            }
        }
        for (CtCatchVariable<?> cv : index.catchVariables) {
            if (!inCompilerPackage(cv)) continue;
            List<CtTypeReference<?>> types = cv.getMultiTypes();
            if (types.isEmpty() && cv.getType() != null) types = List.of(cv.getType());
            boolean reflective = false;
            for (CtTypeReference<?> t : types) {
                for (String qn : REFLECTIVE_EXCEPTIONS) {
                    if (qn.equals(t.getQualifiedName())
                            || t.isSubtypeOf(t.getFactory().Type().createReference(qn))) {
                        reflective = true;
                    }
                }
            }
            if (!reflective) continue;
            CtCatch c = cv.getParent(CtCatch.class);
            if (c == null || c.getBody() == null) continue;
            List<CtStatement> body = c.getBody().getStatements();
            if (!body.isEmpty() && body.get(body.size() - 1) instanceof CtThrow) continue;
            report(
                    "NoReflectiveCatchDecision",
                    c,
                    "catching a reflective failure to continue turns reflection into a decision; a failed cast or"
                            + " lookup is a compiler fault — rethrow it as a panic.");
        }
        return findings;
    }

    private void report(String check, CtElement e, String message) {
        var pos = e.getPosition();
        if (pos == null || !pos.isValidPosition() || pos.getFile() == null) return;
        String abs = pos.getFile().toPath().toAbsolutePath().normalize().toString();
        if (generatedFiles.contains(abs)) return;
        if (!seen.add(check + "|" + pos.getFile().getPath() + "|" + pos.getLine() + "|" + pos.getColumn())) return;
        findings.add(new ConventionChecks.Finding(check, pos.getFile().getPath(), pos.getLine(), message));
    }
}
