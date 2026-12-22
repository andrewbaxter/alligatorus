package compilerxyz.main.gen;

import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EvalContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.DynRuntime;
import compilerxyz.main.eval.value.empty.ValueEmpty;
import compilerxyz.main.eval.value.source_union.SourceUnionVariant;
import compilerxyz.main.eval.value.source_union.TypeSourceUnionDynamic;
import compilerxyz.main.eval.value.source_union_new.TypeSourceUnionNewDynamic;
import compilerxyz.prelude.annotations.BuiltinCallSite;
import compilerxyz.prelude.annotations.BuiltinEvalContext;
import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.annotations.BuiltinKeyOrigin;
import compilerxyz.prelude.annotations.BuiltinPath;
import compilerxyz.prelude.util.Opt;

@BuiltinFull(uniqueId = 6349L)
@BuiltinPath("types.definition_union")
public final class SourceUnionBuilder {
    private final TypeSourceUnionDynamic union;

    public final Type type;

    public SourceUnionBuilder(TypeSourceUnionDynamic type) {
        this.union = type;
        this.type = type;
    }

    @BuiltinEvalContext
    @BuiltinCallSite
    @BuiltinKeyOrigin
    public Value variant(EvalContext vx, QExprId site, Opt<QExprId> keyOrigin, ConstKey tag, Type typeRef) {
        this.union.set.requireOpen("add the union variant " + tag.constKeyToCanonical());
        var variantIndex = this.union.variants.size();
        this.union.variants.add(new SourceUnionVariant(tag, typeRef, keyOrigin));
        this.union.active.add(variantIndex);
        this.union.mutated(DynRuntime.freshUnique(vx, site));
        vx.ix.trace.fieldDef(site, this.union.identity, tag, keyOrigin);
        return new ValueEmpty(new TypeSourceUnionNewDynamic(this.union, variantIndex));
    }
}
