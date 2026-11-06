package compilerxyz.main.eval.value.record;

import compilerxyz.main.gen.Binding;

public sealed interface RecordScopeField {
    record Scope(Binding binding) implements RecordScopeField {}
}
