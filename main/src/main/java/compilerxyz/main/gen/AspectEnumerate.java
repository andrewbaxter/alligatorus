package compilerxyz.main.gen;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.eval.aspect.Aspect;
import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.annotations.BuiltinPath;
import compilerxyz.prelude.util.Opt;

@BuiltinFull(uniqueId = 6612L, identityId = 4129L)
@BuiltinPath("eval.aspect_enumerate")
public interface AspectEnumerate extends Aspect {
    Unique aspectEnumerateTypeId();

    Opt<QExprId> aspectEnumerateDefinition(ConstKey key);

    EResult<Artifact> aspectEnumerateMetadata(ExprContext xx, QExprId loc);
}
