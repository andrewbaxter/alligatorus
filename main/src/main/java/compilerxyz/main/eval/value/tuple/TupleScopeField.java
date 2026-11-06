package compilerxyz.main.eval.value.tuple;

import compilerxyz.main.gen.Binding;

public sealed interface TupleScopeField {
    record Scope(Binding binding) implements TupleScopeField {}
}
