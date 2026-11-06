package compilerxyz.main.eval;

import compilerxyz.main.eval.value.source_function.SourceFunctionData;

public record ImportOverride(ImportStateId parent, DefinitionSet set, SourceFunctionData function) {}
