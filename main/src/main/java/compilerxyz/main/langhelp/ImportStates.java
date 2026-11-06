package compilerxyz.main.langhelp;

import compilerxyz.main.eval.ImportStateId;
import compilerxyz.main.eval.SourceId;

public interface ImportStates {
    ImportStateId importStatesIntern(ImportStateId parent, String key, SourceId minting);
}
