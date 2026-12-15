package compilerxyz.main.eval;

import compilerxyz.main.artifact.ArtifactExporter;
import compilerxyz.main.eval.aspect.Aspect;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.annotations.BuiltinPath;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;

@BuiltinFull(uniqueId = 2002L, scopeId = 3002)
@BuiltinPath("eval.type")
public interface Type {
    Opt<ArtifactExporter> typeArtifactExporter(ExprContext xx);

    boolean typeIsEqual(ExprContext xx, Type other);

    boolean typeCanCastFrom(ExprContext xx, QExprId loc, Type sourceType);

    EResult<CodeValue> typeCastFrom(ExprContext xx, QExprId loc, CodeValue cv);

    boolean typeCanCastTo(ExprContext xx, QExprId loc, Type destType);

    EResult<CodeValue> typeCastTo(ExprContext xx, QExprId loc, CodeValue cv, Type destType);

    String typeDesc();

    Opt<Aspect> typeAspect(ExprContext xx, Unique key);

    EResult<Type> typeMerge(ExprContext xx, QExprId loc, TList<Type> others);

    Type typeUnderlying(ExprContext xx);

    Value typeValueOfUnderlying(ExprContext xx, Value underlying);

    static EResult<Type> typeMergeDefault(ExprContext xx, QExprId loc, Type self, TList<Type> others) {
        if (others.isEmpty()) return EResult.err(loc, "type_merge_default: no other types to merge with");
        var all = new TList<Type>(others.size() + 1);
        all.add(self);
        all.addAll(others);
        for (int i = 0; i < all.size(); i++) {
            var candidate = all.get(i);
            boolean accepts = true;
            for (int j = 0; j < all.size() && accepts; j++) {
                if (j == i) continue;
                var other = all.get(j);
                accepts = other.typeCanCastTo(xx, loc, candidate) || candidate.typeCanCastFrom(xx, loc, other);
            }
            if (accepts) return EResult.ok(candidate);
        }
        var descs = new StringBuilder();
        for (int i = 0; i < all.size(); i++) {
            if (i > 0) descs.append(", ");
            descs.append(all.get(i).typeDesc());
        }
        return EResult.err(loc, "Incompatible types: no type accepts every other: " + descs);
    }
}
