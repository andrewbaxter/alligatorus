package compilerxyz.main.eval.value.composite;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.value.ValueDynamicSource;
import compilerxyz.prelude.util.IOrderedMap;

public sealed interface CompositeSource {
    record Parts(IOrderedMap<ConstKey, EResult<CodeValue>> parts) implements CompositeSource {}

    record Whole(ValueDynamicSource source) implements CompositeSource {}
}
