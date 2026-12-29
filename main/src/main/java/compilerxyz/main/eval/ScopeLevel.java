package compilerxyz.main.eval;

import compilerxyz.main.gen.Binding;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;

@BuiltinFull(uniqueId = 6482L)
public sealed interface ScopeLevel {

    Emission scopeLevelEmission();

    @BuiltinFull(uniqueId = 6404L)
    final class Entry implements ScopeLevel {
        public final Opt<ConstKey> name;
        public Binding binding;
        public final boolean stackOnly;
        public long state;
        public long dropState;
        final Emission emission;
        final Opt<QExprId> site;

        public Entry(
                Opt<ConstKey> name,
                Binding binding,
                boolean stackOnly,
                long state,
                long dropState,
                Emission emission,
                Opt<QExprId> site) {
            this.name = name;
            this.binding = binding;
            this.stackOnly = stackOnly;
            this.state = state;
            this.dropState = dropState;
            this.emission = emission;
            this.site = site;
        }

        @Override
        public Emission scopeLevelEmission() {
            return emission;
        }
    }

    @BuiltinFull(uniqueId = 6421L)
    final class Temp implements ScopeLevel {
        public final Value value;
        public long state;
        public long dropState;
        final Emission emission;

        public Temp(Value value, long state, long dropState, Emission emission) {
            this.value = value;
            this.state = state;
            this.dropState = dropState;
            this.emission = emission;
        }

        @Override
        public Emission scopeLevelEmission() {
            return emission;
        }
    }

    @BuiltinFull(uniqueId = 6618L)
    final class Place implements ScopeLevel {
        public final Value value;
        public final long dropState;
        final Emission emission;

        public Place(Value value, long dropState, Emission emission) {
            this.value = value;
            this.dropState = dropState;
            this.emission = emission;
        }

        @Override
        public Emission scopeLevelEmission() {
            return emission;
        }
    }

    @BuiltinFull(uniqueId = 6403L)
    final class Labeled implements ScopeLevel {
        public final Opt<String> label;
        public final boolean returnStop;
        public final boolean function;

        public final JumpKey end;
        public final Landing landing;
        final Emission emission;
        public final QExprId at;

        public Labeled(
                Opt<String> label,
                boolean returnStop,
                boolean function,
                JumpKey end,
                Landing landing,
                Emission emission,
                QExprId at) {
            this.label = label;
            this.returnStop = returnStop;
            this.function = function;
            this.end = end;
            this.landing = landing;
            this.emission = emission;
            this.at = at;
        }

        @Override
        public Emission scopeLevelEmission() {
            return emission;
        }
    }

    @BuiltinFull(uniqueId = 6503L)
    final class Catch implements ScopeLevel {
        public final JumpKey handler;
        final Emission emission;
        public final LandingCatch landing;
        public final QExprId at;

        public Catch(JumpKey handler, Emission emission, LandingCatch landing, QExprId at) {
            this.handler = handler;
            this.emission = emission;
            this.landing = landing;
            this.at = at;
        }

        @Override
        public Emission scopeLevelEmission() {
            return emission;
        }
    }

    @BuiltinFull(uniqueId = 6504L)
    final class Finally implements ScopeLevel {
        public final LandingFinally landing;

        final Emission emission;

        public Finally(LandingFinally landing, Emission emission) {
            this.landing = landing;
            this.emission = emission;
        }

        @Override
        public Emission scopeLevelEmission() {
            return emission;
        }
    }

    @BuiltinFull(uniqueId = 6605L)
    record LabeledExit(Labeled target, JumpKey stub, Opt<Type> argument, Opt<Value> value) {}

    @BuiltinFull(uniqueId = 6531L)
    final class FinallyPending {
        public final JumpKey self;
        public final Opt<LabeledExit> exit;
        public final boolean unwind;
        final TList<Long> dropStates;
        final TList<Scope> arrivals = new TList<>();

        public FinallyPending(JumpKey self, Opt<LabeledExit> exit, boolean unwind, TList<Long> dropStates) {
            this.self = self;
            this.exit = exit;
            this.unwind = unwind;
            this.dropStates = dropStates;
        }
    }

    @BuiltinFull(uniqueId = 6489L)
    record Arrival(Opt<Value> value, Opt<Type> argument, JumpKey stub, Scope scope) {}

    @BuiltinFull(uniqueId = 6490L)
    final class Landing {
        public final TList<Arrival> arrivals = new TList<>();
        public int sites = 0;
        public boolean valued = false;
    }

    @BuiltinFull(uniqueId = 6603L)
    final class LandingCatch {
        public final TList<Scope> arrivals = new TList<>();
    }

    @BuiltinFull(uniqueId = 6604L)
    final class LandingFinally {
        public final TList<FinallyPending> pending = new TList<>();
    }

    @BuiltinFull(uniqueId = 6491L)
    record DestKey(long dropState, Opt<String> label, Opt<JumpKey> next, int argumentIdx) {
        public Opt<Type> argument(Emission emission) {
            if (argumentIdx < 0) return Opt.none();
            return Opt.some(emission.argumentType(argumentIdx));
        }
    }

    @BuiltinFull(uniqueId = 6415L)
    final class Emission {
        public final long id;

        public Emission(long id) {
            this.id = id;
        }

        private Opt<TOrderedMap<DestKey, Opt<JumpKey>>> destsOpt = Opt.none();
        private Opt<TList<Code>> blocksOpt = Opt.none();
        private Opt<TList<Type>> argumentTypesOpt = Opt.none();

        public TOrderedMap<DestKey, Opt<JumpKey>> dests() {
            if (destsOpt.optIsNone()) destsOpt = Opt.some(new TOrderedMap<>());
            return destsOpt.optUnwrap();
        }

        public TList<Code> blocks() {
            if (blocksOpt.optIsNone()) blocksOpt = Opt.some(new TList<>());
            return blocksOpt.optUnwrap();
        }

        public boolean blocksEmpty() {
            return blocksOpt.optIsNone() || blocksOpt.optUnwrap().isEmpty();
        }

        private TList<Type> argumentTypes() {
            if (argumentTypesOpt.optIsNone()) argumentTypesOpt = Opt.some(new TList<>());
            return argumentTypesOpt.optUnwrap();
        }

        public Type argumentType(int index) {
            return argumentTypes().get(index);
        }

        public int argumentIntern(ExprContext xx, Opt<Type> argument) {
            return switch (argument) {
                case Opt.None<Type> opt -> -1;
                case Opt.Some<Type> opt -> {
                    var types = argumentTypes();
                    for (int i = 0; i < types.size(); i++) {
                        if (types.get(i).typeIsEqual(xx, opt.value())) yield i;
                    }
                    types.add(opt.value());
                    yield types.size() - 1;
                }
            };
        }
    }
}
