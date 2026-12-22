package compilerxyz.main.eval;

import compilerxyz.main.eval.value.source_function.SourceFunctionData;

public sealed interface CompileConfigEntry {
    CompileConfigId compileConfigEntryParent();

    record ImportOverride(CompileConfigId parent, DefinitionSet set, SourceFunctionData function)
            implements CompileConfigEntry {
        @Override
        public CompileConfigId compileConfigEntryParent() {
            return parent;
        }
    }

    record MetadataSupplementer(
            CompileConfigId parent, DefinitionSet set, SourceFunctionData function, String supplementer)
            implements CompileConfigEntry {
        @Override
        public CompileConfigId compileConfigEntryParent() {
            return parent;
        }
    }
}
