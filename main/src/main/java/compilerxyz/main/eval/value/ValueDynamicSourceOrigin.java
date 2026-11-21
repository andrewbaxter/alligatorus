package compilerxyz.main.eval.value;

public sealed interface ValueDynamicSourceOrigin {
    record Temporary() implements ValueDynamicSourceOrigin {}

    record Reference() implements ValueDynamicSourceOrigin {}

    record Constant(Object value) implements ValueDynamicSourceOrigin {}
}
