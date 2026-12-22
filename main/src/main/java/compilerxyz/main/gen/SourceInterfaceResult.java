package compilerxyz.main.gen;

import compilerxyz.main.eval.CallRecords;
import compilerxyz.main.eval.ConstEval;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.DefinitionSet;
import compilerxyz.main.eval.EvalContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.eval.dynamic.DynPanic;
import compilerxyz.main.eval.dynamic.DynRuntime;
import compilerxyz.main.eval.value.source_interface.InterfaceMethodBuilding;
import compilerxyz.main.eval.value.source_interface.InterfaceMethodData;
import compilerxyz.main.eval.value.source_interface.TypeSourceInterfaceDynamic;
import compilerxyz.prelude.annotations.BuiltinCallSite;
import compilerxyz.prelude.annotations.BuiltinEvalContext;
import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.annotations.BuiltinKeyOrigin;
import compilerxyz.prelude.util.Opt;

@BuiltinFull(uniqueId = 6346L)
public final class SourceInterfaceResult {
    public final TypeSourceInterfaceDynamic type;

    private final DefinitionSet set;

    public SourceInterfaceResult(TypeSourceInterfaceDynamic type, DefinitionSet set) {
        this.type = type;
        this.set = set;
    }

    @BuiltinEvalContext
    @BuiltinCallSite
    public void impl(EvalContext vx, QExprId site, boolean isAspect, Opt<String> description) {
        this.set.requireOpen("implement an interface");
        var building = this.type.cell().building();
        if (building.implProvided) {
            throw new DynPanic("Interface already has an impl");
        }
        building.implProvided = true;
        building.isAspect = isAspect;
        if (isAspect) {
            building.aspectId = Opt.some(DynRuntime.freshUnique(vx, site));
        }
        building.description = description;
        this.type.cell().interfaceCellMutated(DynRuntime.freshUnique(vx, site));
    }

    @BuiltinEvalContext
    @BuiltinCallSite
    @BuiltinKeyOrigin
    public void func(
            EvalContext vx,
            QExprId site,
            Opt<QExprId> keyOrigin,
            ConstKey name,
            Type arg,
            Opt<Type> ret,
            Opt<Type> exceptionType) {
        this.set.requireOpen("add the method " + name.constKeyToCanonical() + " to an interface");
        var building = this.type.cell().building();
        if (building.implemented) {
            throw new DynPanic("Cannot add method " + name.constKeyToCanonical()
                    + " to an interface that has already been implemented");
        }
        var what = "Interface method " + name.constKeyToCanonical();
        var builderXx = DefinitionSetBuilder.builderContext(vx);
        DefinitionSetBuilder.requireArgBindable(builderXx, arg, what);
        var recordOpt = GenAspectRecord.getMaybe(builderXx, arg);
        if (recordOpt.optIsSome()
                && recordOpt
                        .optUnwrap()
                        .aspectRecordFieldTypes()
                        .getOpt(ConstEval.PIPE_SELF_KEY)
                        .optIsSome()) {
            throw new DynPanic(what + ": arg record field 'self' is reserved for the receiver of a method ref call");
        }
        building.methods.add(new InterfaceMethodBuilding(
                name,
                arg,
                ret,
                exceptionType,
                InterfaceMethodData.deriveDescriptor(builderXx, arg, ret),
                CallRecords.siteOf(site),
                keyOrigin));
        this.type.cell().interfaceCellMutated(DynRuntime.freshUnique(vx, site));
        vx.ix.trace.fieldDef(site, this.type.cell().identity, name, keyOrigin);
    }

    public Unique aspectId() {
        var aspectId = this.type.cell().aspectId();
        if (aspectId.optIsNone()) {
            throw new DynPanic("Interface is not an aspect (impl was called with is_aspect false)");
        }
        return aspectId.optUnwrap();
    }
}
