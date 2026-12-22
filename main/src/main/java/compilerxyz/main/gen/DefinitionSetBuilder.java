package compilerxyz.main.gen;

import compilerxyz.main.eval.DefinitionSet;
import compilerxyz.main.eval.EvalContext;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Scope;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.DynException;
import compilerxyz.main.eval.dynamic.DynPanic;
import compilerxyz.main.eval.dynamic.DynRuntime;
import compilerxyz.main.eval.dynamic.TargetDynamic;
import compilerxyz.main.eval.value.source_function.SourceFunctionData;
import compilerxyz.main.eval.value.source_function.TypeSourceFunctionConst;
import compilerxyz.main.eval.value.source_interface.InterfaceBuilding;
import compilerxyz.main.eval.value.source_interface.InterfaceCell;
import compilerxyz.main.eval.value.source_interface.TypeSourceInterfaceDynamic;
import compilerxyz.main.eval.value.source_macro.SourceMacroData;
import compilerxyz.main.eval.value.source_macro.TypeSourceMacroConst;
import compilerxyz.main.eval.value.source_object.TypeSourceObjectDynamic;
import compilerxyz.main.eval.value.source_record.TypeSourceRecordDynamic;
import compilerxyz.main.eval.value.source_union.TypeSourceUnionDynamic;
import compilerxyz.prelude.annotations.BuiltinCallSite;
import compilerxyz.prelude.annotations.BuiltinEvalContext;
import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.util.Opt;

@BuiltinFull(uniqueId = 6341L)
public final class DefinitionSetBuilder {
    public final DefinitionSet inner;

    public DefinitionSetBuilder(DefinitionSet inner) {
        this.inner = inner;
    }

    @BuiltinEvalContext
    @BuiltinCallSite
    public SourceFuncResult func(EvalContext vx, QExprId site, String name) {
        this.inner.requireOpen("define the function '" + name + "'");
        var data = new SourceFunctionData(
                name, this.inner, DynRuntime.freshUnique(vx, site), "_" + this.inner.functions.size(), site);
        this.inner.functions.add(data);
        return new SourceFuncResult(new TypeSourceFunctionConst(data));
    }

    @BuiltinEvalContext
    @BuiltinCallSite
    public SourceMacroResult constFunc(EvalContext vx, QExprId site, String name) {
        this.inner.requireOpen("define the const function '" + name + "'");
        var function = new SourceFunctionData(
                name, this.inner, DynRuntime.freshUnique(vx, site), "_" + this.inner.functions.size(), site);
        this.inner.functions.add(function);
        return new SourceMacroResult(
                new TypeSourceMacroConst(new SourceMacroData(DynRuntime.freshUnique(vx, site), function)));
    }

    @BuiltinEvalContext
    @BuiltinCallSite
    public SourceObjectBuilder object(EvalContext vx, QExprId site, String name) {
        this.inner.requireOpen("define the object '" + name + "'");
        var identity = DynRuntime.freshUnique(vx, site);
        var data = new TypeSourceObjectDynamic(
                this.inner.defSetId,
                name,
                identity,
                DynRuntime.freshUnique(vx, site),
                this.inner,
                "SourceObject$" + setNameSuffix() + this.inner.objects.size());
        this.inner.objects.add(data);
        return new SourceObjectBuilder(data);
    }

    @BuiltinEvalContext
    @BuiltinCallSite
    public SourceRecordBuilder record(EvalContext vx, QExprId site, String name) {
        this.inner.requireOpen("define the record '" + name + "'");
        var data =
                new TypeSourceRecordDynamic(DynRuntime.freshUnique(vx, site), DynRuntime.freshUnique(vx, site), name);
        data.set = Opt.some(this.inner);
        this.inner.records.add(data);
        return new SourceRecordBuilder(data, this.inner);
    }

    @BuiltinEvalContext
    @BuiltinCallSite
    public SourceUnionBuilder union(EvalContext vx, QExprId site) {
        this.inner.requireOpen("define a union");
        var identity = DynRuntime.freshUnique(vx, site);
        var data = new TypeSourceUnionDynamic(
                this.inner,
                identity,
                DynRuntime.freshUnique(vx, site),
                "SourceUnion$" + setNameSuffix() + this.inner.unions.size());
        this.inner.unions.add(data);
        return new SourceUnionBuilder(data);
    }

    @BuiltinEvalContext
    @BuiltinCallSite
    public SourceInterfaceResult interface_(EvalContext vx, QExprId site) {
        this.inner.requireOpen("define an interface");
        var identity = DynRuntime.freshUnique(vx, site);
        var iface = new InterfaceCell(
                Opt.some(this.inner),
                identity,
                DynRuntime.freshUnique(vx, site),
                "compilerxyz.main.eval.gen.Interface$" + setNameSuffix() + this.inner.interfaces.size(),
                new InterfaceCell.State.Building(new InterfaceBuilding()));
        this.inner.interfaces.add(iface);
        return new SourceInterfaceResult(new TypeSourceInterfaceDynamic(iface), this.inner);
    }

    private String setNameSuffix() {
        return this.inner.defSetId.creation().creationIdMangle() + "_";
    }

    @BuiltinEvalContext
    public void finish(EvalContext vx) throws DynException {
        switch (this.inner.finish(builderContext(vx))) {
            case DefinitionSet.FinishOutcome.Done outcome -> {}
            case DefinitionSet.FinishOutcome.Incomplete outcome ->
                throw new DynPanic(String.join("\n", outcome.problems()));
            case DefinitionSet.FinishOutcome.Failed outcome -> throw new DynException(outcome.errors());
        }
    }

    public static ExprContext builderContext(EvalContext vx) {
        var builderVx = EvalContext.evalContextSibling(vx);
        return new ExprContext(
                new Scope(builderVx),
                new TargetDynamic(Opt.none()),
                builderVx,
                vx.ix.compileConfig,
                Opt.none(),
                Opt.none());
    }

    static void requireArgBindable(ExprContext xx, Type arg, String what) {
        var recordOpt = GenAspectRecord.getMaybe(xx, arg);
        if (recordOpt.optIsSome()) {
            for (var entry : recordOpt.optUnwrap().aspectRecordFieldTypes().entrySet()) {
                if (GenAspectInitialBind.getMaybe(xx, entry.getValue()).optIsNone()) {
                    throw new DynPanic(what + ": arg record field '"
                            + entry.getKey().constKeyToCanonical() + "' type "
                            + entry.getValue().typeDesc()
                            + " cannot be bound dynamically");
                }
            }
        } else if (GenAspectInitialBind.getMaybe(xx, arg).optIsNone()) {
            throw new DynPanic(what + ": arg type " + arg.typeDesc() + " cannot be bound dynamically");
        }
    }
}
