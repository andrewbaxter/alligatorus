package compilerxyz.main.eval;

import compilerxyz.main.eval.value.unique.TypeUniqueDynamic;

public sealed interface Unique {
    record Builtin(long id) implements Unique {}

    record Source(CreationId creation) implements Unique {}

    static Type dynamicType() {
        return new TypeUniqueDynamic();
    }
}
