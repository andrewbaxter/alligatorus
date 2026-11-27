package compilerxyz.main.eval.value.source_interface;

import compilerxyz.main.artifact.ArtifactSupport;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.DefinitionSet;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.eval.dynamic.JavaInternalName;
import compilerxyz.main.eval.value.object.ObjectAspectSource;
import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;

@BuiltinFull(uniqueId = 6005L)
public final class InterfaceCell {
    public sealed interface State {
        record Building(InterfaceBuilding building) implements State {}

        record Frozen(InterfaceData data) implements State {}
    }

    public final Opt<DefinitionSet> set;

    public final Unique identity;

    public final String binaryName;

    private State state;

    public Opt<byte[]> compiledBytecode = Opt.none();

    public final ArtifactSupport.ArtifactIdHolder artifactIdCell = new ArtifactSupport.ArtifactIdHolder();

    public InterfaceCell(Opt<DefinitionSet> set, Unique identity, String binaryName, State state) {
        this.set = set;
        this.identity = identity;
        this.binaryName = binaryName;
        this.state = state;
    }

    public static InterfaceCell ofBuiltin(InterfaceData data) {
        if (data.builtinType.optIsNone()) {
            throw new IllegalStateException("InterfaceCell::ofBuiltin: interface data has no builtin type");
        }
        var type = data.builtinType.optUnwrap();
        var aspSrcOpt = type.aspectSource();
        if (aspSrcOpt.optIsNone()) {
            throw new IllegalStateException(type.typeDesc() + "::ofBuiltin: missing aspect source");
        }
        ObjectAspectSource.Static staticSrc;
        switch (aspSrcOpt.optUnwrap()) {
            case ObjectAspectSource.Static objectAspectSource -> staticSrc = objectAspectSource;
            case ObjectAspectSource.FromInterfaceData objectAspectSource ->
                throw new IllegalStateException(type.typeDesc() + "::ofBuiltin: missing static aspect source");
        }
        if (type.interfaceRepresented().optIsNone()) {
            throw new IllegalStateException(type.typeDesc() + "::ofBuiltin: does not represent an interface");
        }
        return new InterfaceCell(
                Opt.none(),
                staticSrc.identity(),
                type.interfaceRepresented().optUnwrap().value().replace('/', '.'),
                new State.Frozen(data));
    }

    public InterfaceBuilding building() {
        return switch (state) {
            case State.Building stateVariant -> stateVariant.building();
            case State.Frozen stateVariant ->
                throw new IllegalStateException("InterfaceCell::building: interface is already finished");
        };
    }

    public InterfaceData frozen() {
        return switch (state) {
            case State.Building stateVariant ->
                throw new IllegalStateException("InterfaceCell::frozen: interface definition set is not finished");
            case State.Frozen stateVariant -> stateVariant.data();
        };
    }

    public EResult<InterfaceData> frozenAt(QExprId loc) {
        return switch (state) {
            case State.Building stateVariant ->
                EResult.err(
                        loc,
                        "Interface '" + stateVariant.building().description.optUnwrapOr("(unnamed)")
                                + "' is used before its definition set is finished: finish that set first");
            case State.Frozen stateVariant -> EResult.ok(stateVariant.data());
        };
    }

    public void markImplemented() {
        switch (state) {
            case State.Building stateVariant -> stateVariant.building().implemented = true;
            case State.Frozen stateVariant -> {}
        }
    }

    public void freeze(InterfaceData data) {
        switch (state) {
            case State.Building stateVariant -> state = new State.Frozen(data);
            case State.Frozen stateVariant -> throw new IllegalStateException("InterfaceCell::freeze: already frozen");
        }
    }

    public boolean isAspect() {
        return switch (state) {
            case State.Building stateVariant -> stateVariant.building().isAspect;
            case State.Frozen stateVariant -> stateVariant.data().isAspect;
        };
    }

    public Opt<Unique> aspectId() {
        return switch (state) {
            case State.Building stateVariant -> stateVariant.building().aspectId;
            case State.Frozen stateVariant -> stateVariant.data().aspectId;
        };
    }

    public TList<ConstKey> methodKeys() {
        var out = new TList<ConstKey>();
        switch (state) {
            case State.Building stateVariant -> {
                for (var m : stateVariant.building().methods) out.add(m.key);
            }
            case State.Frozen stateVariant -> {
                for (var m : stateVariant.data().methods) out.add(m.key);
            }
        }
        return out;
    }

    public Opt<InterfaceData> frozenOpt() {
        return switch (state) {
            case State.Building stateVariant -> Opt.none();
            case State.Frozen stateVariant -> Opt.some(stateVariant.data());
        };
    }

    public Opt<String> description() {
        return switch (state) {
            case State.Building stateVariant -> stateVariant.building().description;
            case State.Frozen stateVariant -> stateVariant.data().description;
        };
    }

    public JavaInternalName jvmInternalNameForSet(DefinitionSet dependent) {
        if (set.optIsSome()) {
            dependent.addDependency(set.optUnwrap());
        }
        return internalName();
    }

    public JavaInternalName internalName() {
        return JavaInternalName.of(binaryName.replace('.', '/'));
    }

    public void initSetReflectively(DefinitionSet set) {
        try {
            var f = InterfaceCell.class.getDeclaredField("set");
            f.setAccessible(true);
            f.set(this, Opt.some(set));
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("InterfaceCell.initSetReflectively: failed to write final 'set' field", e);
        }
    }
}
