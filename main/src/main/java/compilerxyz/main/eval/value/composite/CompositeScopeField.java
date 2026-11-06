package compilerxyz.main.eval.value.composite;

import compilerxyz.main.eval.Type;
import compilerxyz.main.gen.Binding;

public sealed interface CompositeScopeField {
    record Slot(Type type) implements CompositeScopeField {}

    record Scope(Binding binding) implements CompositeScopeField {}
}
