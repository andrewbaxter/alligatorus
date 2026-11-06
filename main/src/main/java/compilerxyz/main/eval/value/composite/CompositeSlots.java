package compilerxyz.main.eval.value.composite;

import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.Type;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;

public record CompositeSlots(TList<Type> sortedTypes, TMap<ConstKey, Integer> slotOfKey) {}
