package compilerxyz.main.eval.value.composite;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Type;

public sealed interface CompositeField {
    record Slot(Type type) implements CompositeField {}

    record Held(EResult<CodeValue> result) implements CompositeField {}
}
