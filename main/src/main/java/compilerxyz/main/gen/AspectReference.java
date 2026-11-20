package compilerxyz.main.gen;

import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.ReferenceKind;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.aspect.Aspect;
import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.annotations.BuiltinPath;

@BuiltinFull(uniqueId = 1119L, identityId = 4119L)
@BuiltinPath("eval.aspect_reference")
public interface AspectReference extends Aspect {
    Type aspectReferenceRefType(ExprContext xx, ReferenceKind kind);

    boolean aspectReferenceIsPlace(ExprContext xx, CodeValue cv);

    EResult<CodeValue> aspectReferenceMake(ExprContext xx, QExprId loc, CodeValue cv, ReferenceKind kind);

    EResult<CodeValue> aspectReferenceRead(ExprContext xx, QExprId loc, CodeValue cv);

    EResult<Code> aspectReferenceWrite(ExprContext xx, QExprId loc, CodeValue cv, CodeValue value);

    EResult<CodeValue> aspectReferenceMaterialize(ExprContext xx, QExprId loc, CodeValue cv, ReferenceKind kind);
}
