package compilerxyz.main.gen;

import static compilerxyz.prelude.util.MustCast.mustCast;

import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EvalContext;
import compilerxyz.main.eval.Expr;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.DynPanic;
import compilerxyz.main.eval.dynamic.DynRuntime;
import compilerxyz.main.eval.expr.StagedExprCell;
import compilerxyz.main.eval.value.empty.ValueEmpty;
import compilerxyz.main.eval.value.source_interface.InterfaceCell;
import compilerxyz.main.eval.value.source_object.SourceDataMethodData;
import compilerxyz.main.eval.value.source_object.SourceObjectInterfaceImplData;
import compilerxyz.main.eval.value.source_object.TypeSourceObjectDynamic;
import compilerxyz.main.eval.value.source_object_new.TypeSourceObjectNewDynamic;
import compilerxyz.prelude.annotations.BuiltinCallSite;
import compilerxyz.prelude.annotations.BuiltinEvalContext;
import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.annotations.BuiltinKeyOrigin;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;

@BuiltinFull(uniqueId = 6347L)
public final class SourceObjectBuilder {
    private final TypeSourceObjectDynamic object;

    public final Type type;

    public final Value new_;

    public SourceObjectBuilder(TypeSourceObjectDynamic type) {
        this.object = type;
        this.type = type;
        this.new_ = new ValueEmpty(new TypeSourceObjectNewDynamic(type));
    }

    @BuiltinEvalContext
    @BuiltinCallSite
    public void impl(EvalContext vx, QExprId site, Type inner, Opt<String> description) {
        this.object.set.requireOpen("implement the object '" + this.object.name.optUnwrapOr("(unnamed)") + "'");
        if (this.object.underlyingType.optIsSome()) {
            throw new DynPanic("Object already has an impl");
        }
        this.object.underlyingType = Opt.some(inner);
        this.object.description = description;
        this.object.mutated(DynRuntime.freshUnique(vx, site));
    }

    @BuiltinEvalContext
    @BuiltinCallSite
    @BuiltinKeyOrigin
    public SourceObjectMethodResult func(EvalContext vx, QExprId site, Opt<QExprId> keyOrigin, ConstKey name) {
        var dtData = this.object;
        dtData.set.requireOpen("add the method " + name.constKeyToCanonical() + " to the object '"
                + dtData.name.optUnwrapOr("(unnamed)") + "'");
        var method = new SourceDataMethodData(name, "_" + dtData.methods.size(), site, keyOrigin);
        dtData.methods.add(method);
        dtData.mutated(DynRuntime.freshUnique(vx, site));
        vx.ix.trace.fieldDef(site, dtData.identity, name, keyOrigin);
        return new SourceObjectMethodResult(method, dtData.set);
    }

    @BuiltinEvalContext
    @BuiltinCallSite
    public void implInterface(
            EvalContext vx, QExprId site, InterfaceCell ifaceRef, TOrderedMap<ConstKey, StagedExprCell> record) {
        this.object.set.requireOpen(
                "implement an interface on the object '" + this.object.name.optUnwrapOr("(unnamed)") + "'");
        var impls = new TOrderedMap<ConstKey, Expr>();
        for (var entry : record.entrySet()) {
            impls.put(entry.getKey(), mustCast(Expr.class, entry.getValue().value()));
        }
        var names = new TList<ConstKey>();
        var problems = new TList<String>();
        for (var key : ifaceRef.methodKeys()) {
            if (impls.getOpt(key).optIsNone()) {
                problems.add("Missing implementation for interface method " + key.constKeyToCanonical());
            }
            names.add(key);
        }
        for (var key : impls.keySet()) {
            if (!names.contains(key)) {
                problems.add("Implementation of a method not on the interface: " + key.constKeyToCanonical());
            }
        }
        if (!problems.isEmpty()) {
            throw new DynPanic(String.join("\n", problems));
        }
        ifaceRef.markImplemented();
        this.object.interfaceImpls.add(new SourceObjectInterfaceImplData(ifaceRef, impls, site));
        this.object.mutated(DynRuntime.freshUnique(vx, site));
    }
}
