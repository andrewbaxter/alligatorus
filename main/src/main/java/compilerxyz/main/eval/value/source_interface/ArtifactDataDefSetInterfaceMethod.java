package compilerxyz.main.eval.value.source_interface;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.eval.ArtifactExpr;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.StatementSite;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.safejson.SafeJsonSerializable;
import compilerxyz.prelude.util.Opt;

public sealed interface ArtifactDataDefSetInterfaceMethod extends SafeJsonSerializable {
    record Builtin(Unique iface, ConstKey key) implements ArtifactDataDefSetInterfaceMethod {}

    record User(
            Artifact iface,
            ConstKey key,
            String jvmName,
            Artifact argType,
            Opt<Artifact> retType,
            Opt<Artifact> exceptionType,
            StatementSite site,
            Opt<ArtifactExpr.ArtifactQExprId> keyLiteral,
            Artifact metadata)
            implements ArtifactDataDefSetInterfaceMethod {}
}
