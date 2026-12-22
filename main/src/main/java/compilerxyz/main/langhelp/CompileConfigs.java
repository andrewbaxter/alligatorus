package compilerxyz.main.langhelp;

import compilerxyz.main.eval.CompileConfigId;
import compilerxyz.main.eval.SourceId;

public interface CompileConfigs {
    CompileConfigId compileConfigsIntern(CompileConfigId parent, String key, SourceId minting);
}
