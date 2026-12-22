package compilerxyz.main.gen;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.Unique;
import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.annotations.BuiltinPath;
import compilerxyz.prelude.util.Opt;

@BuiltinFull(uniqueId = 6614L)
@BuiltinPath("eval.supplement_input")
public final class SupplementInput {
    public final CodeValue value;
    public final Opt<Unique> identity;
    public final Opt<Unique> stateId;
    public final Opt<Artifact> metadata;

    public SupplementInput(CodeValue value, Opt<Unique> identity, Opt<Unique> stateId, Opt<Artifact> metadata) {
        this.value = value;
        this.identity = identity;
        this.stateId = stateId;
        this.metadata = metadata;
    }
}
