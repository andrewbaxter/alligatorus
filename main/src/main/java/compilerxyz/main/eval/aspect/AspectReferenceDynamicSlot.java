package compilerxyz.main.eval.aspect;

import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.ReferenceKind;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.gen.AspectReference;

public record AspectReferenceDynamicSlot(Type type) implements AspectReference {
    @Override
    public Type aspectReferenceRefType(ExprContext xx, ReferenceKind kind) {
        return type;
    }

    @Override
    public boolean aspectReferenceIsPlace(ExprContext xx, CodeValue cv) {
        return DynUtil.referenceIsPlace(xx, cv);
    }

    @Override
    public EResult<CodeValue> aspectReferenceMake(ExprContext xx, QExprId loc, CodeValue cv, ReferenceKind kind) {
        return DynUtil.referenceMake(xx, loc, cv);
    }

    @Override
    public EResult<CodeValue> aspectReferenceRead(ExprContext xx, QExprId loc, CodeValue cv) {
        return DynUtil.referenceRead(xx, loc, cv);
    }

    @Override
    public EResult<Code> aspectReferenceWrite(ExprContext xx, QExprId loc, CodeValue cv, CodeValue value) {
        return DynUtil.referenceWrite(xx, loc, cv, value);
    }

    @Override
    public EResult<CodeValue> aspectReferenceMaterialize(
            ExprContext xx, QExprId loc, CodeValue cv, ReferenceKind kind) {
        return switch (kind) {
            case ReferenceKind.Ref referenceKind -> DynUtil.referenceMaterialize(xx, loc, cv);
            case ReferenceKind.Mut referenceKind ->
                EResult.err(
                        loc,
                        "the dynamic target cannot keep a mutable reference to a " + type.typeDesc()
                                + " place: the value lives in its slot, a kept reference would be an independent copy");
        };
    }
}
