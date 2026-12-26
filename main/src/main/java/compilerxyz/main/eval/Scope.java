package compilerxyz.main.eval;

import compilerxyz.main.gen.Binding;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;

@BuiltinFull(uniqueId = 6024L)
public final class Scope {

    public final EvalContext vx;
    private final TList<ScopeLevel> levels = new TList<>();
    public final Unique body;
    private final long id;
    private final TList<Integer> entryAt = new TList<>();

    public Scope(EvalContext vx) {
        this.vx = vx;
        this.body = vx.ix.uniqueNext(
                switch (vx.body) {
                    case Opt.Some<StatementSite> opt ->
                        QExprId.root(opt.value().source(), Opt.some(opt.value().expr()));
                    case Opt.None<StatementSite> opt -> vx.ix.rootLoc();
                });
        this.id = vx.ix.scopeIdNext();
    }

    public Scope(EvalContext vx, Unique body) {
        this.vx = vx;
        this.body = body;
        this.id = vx.ix.scopeIdNext();
    }

    private Scope(EvalContext vx, Unique body, long id) {
        this.vx = vx;
        this.body = body;
        this.id = id;
    }

    Scope dropView(int dropLevel) {
        var out = new Scope(vx, body, id);
        for (int i = 0; i < dropLevel; i++) {
            switch (levels.get(i)) {
                case ScopeLevel.Entry scopeLevel -> out.levels.add(scopeLevel);
                case ScopeLevel.Temp scopeLevel -> {}
                case ScopeLevel.Place scopeLevel -> {}
                case ScopeLevel.Labeled scopeLevel -> {}
                case ScopeLevel.Catch scopeLevel -> {}
                case ScopeLevel.Finally scopeLevel -> {}
            }
        }
        out.indexEntries();
        return out;
    }

    public int levelCount() {
        return levels.size();
    }

    public ScopeLevel levelAt(int index) {
        return levels.get(index);
    }

    public ScopeLevel levelTop() {
        return levels.get(levels.size() - 1);
    }

    public ScopeLevel pop() {
        var top = levels.removeLast();
        trimEntryAt();
        return top;
    }

    private void trimEntryAt() {
        while (!entryAt.isEmpty() && entryAt.get(entryAt.size() - 1) >= levels.size()) entryAt.removeLast();
    }

    public ScopeLevel.Entry pushNamed(ConstKey name, Binding binding) {
        return pushEntry(name, binding, Opt.none());
    }

    ScopeLevel.Entry pushBound(ConstKey name, Binding binding, QExprId site) {
        return pushEntry(name, binding, Opt.some(site));
    }

    private ScopeLevel.Entry pushEntry(ConstKey name, Binding binding, Opt<QExprId> site) {
        var id = vx.nextDropState();
        var entry = new ScopeLevel.Entry(
                Opt.some(name), binding, false, id, id, new ScopeLevel.Emission(vx.nextEmission()), site);
        entryAt.add(levels.size());
        levels.add(entry);
        return entry;
    }

    public void pushAll(TOrderedMap<ConstKey, Binding> named) {
        for (var entry : named.entrySet()) {
            pushNamed(entry.getKey(), entry.getValue());
        }
    }

    public ScopeLevel.Temp pushTemp(Value value) {
        var id = vx.nextDropState();
        var level = new ScopeLevel.Temp(value, id, id, new ScopeLevel.Emission(vx.nextEmission()));
        levels.add(level);
        return level;
    }

    public void pushPlace(Value value) {
        levels.add(new ScopeLevel.Place(value, vx.nextDropState(), new ScopeLevel.Emission(vx.nextEmission())));
    }

    public ScopeLevel.Labeled pushLabeled(Opt<String> label, boolean returnStop, boolean function, QExprId at) {
        var level = new ScopeLevel.Labeled(
                label,
                returnStop,
                function,
                new JumpKey(),
                new ScopeLevel.Landing(),
                new ScopeLevel.Emission(vx.nextEmission()),
                at);
        levels.add(level);
        return level;
    }

    public ScopeLevel.Labeled pushMergeLabeled(QExprId at) {
        var level = new ScopeLevel.Labeled(
                Opt.none(),
                false,
                false,
                new JumpKey(),
                new ScopeLevel.Landing(),
                new ScopeLevel.Emission(vx.nextEmission()),
                at);
        levels.add(level);
        return level;
    }

    public ScopeLevel.Catch pushCatch(JumpKey handler, QExprId at) {
        var level = new ScopeLevel.Catch(
                handler, new ScopeLevel.Emission(vx.nextEmission()), new ScopeLevel.LandingCatch(), at);
        levels.add(level);
        return level;
    }

    public ScopeLevel.Finally pushFinally() {
        var level = new ScopeLevel.Finally(new ScopeLevel.LandingFinally(), new ScopeLevel.Emission(vx.nextEmission()));
        levels.add(level);
        return level;
    }

    public void popToLevelCount(int targetCount) {
        while (levels.size() > targetCount) {
            levels.removeLast();
        }
        trimEntryAt();
    }

    public Opt<ScopeLevel.Entry> entryOfEmission(ScopeLevel.Emission emission) {
        for (var level : levels) {
            switch (level) {
                case ScopeLevel.Entry scopeLevel -> {
                    if (scopeLevel.emission.id == emission.id) return Opt.some(scopeLevel);
                }
                case ScopeLevel.Temp scopeLevel -> {}
                case ScopeLevel.Place scopeLevel -> {}
                case ScopeLevel.Labeled scopeLevel -> {}
                case ScopeLevel.Catch scopeLevel -> {}
                case ScopeLevel.Finally scopeLevel -> {}
            }
        }
        return Opt.none();
    }

    public Scope fork() {
        var out = new Scope(vx, body);
        for (var level : levels) {
            out.levels.add(
                    switch (level) {
                        case ScopeLevel.Entry scopeLevel ->
                            new ScopeLevel.Entry(
                                    scopeLevel.name,
                                    scopeLevel.binding.bindingFork(),
                                    scopeLevel.stackOnly,
                                    scopeLevel.state,
                                    scopeLevel.dropState,
                                    scopeLevel.emission,
                                    scopeLevel.site);
                        case ScopeLevel.Temp scopeLevel ->
                            new ScopeLevel.Temp(
                                    scopeLevel.value, scopeLevel.state, scopeLevel.dropState, scopeLevel.emission);
                        case ScopeLevel.Place scopeLevel -> scopeLevel;
                        case ScopeLevel.Labeled scopeLevel ->
                            new ScopeLevel.Labeled(
                                    scopeLevel.label,
                                    scopeLevel.returnStop,
                                    scopeLevel.function,
                                    scopeLevel.end,
                                    scopeLevel.landing,
                                    scopeLevel.emission,
                                    scopeLevel.at);
                        case ScopeLevel.Catch scopeLevel ->
                            new ScopeLevel.Catch(
                                    scopeLevel.handler, scopeLevel.emission, scopeLevel.landing, scopeLevel.at);
                        case ScopeLevel.Finally scopeLevel ->
                            new ScopeLevel.Finally(scopeLevel.landing, scopeLevel.emission);
                    });
        }
        out.indexEntries();
        return out;
    }

    Opt<ScopeLevel.Entry> entryNamed(ConstKey name) {
        for (int k = entryAt.size() - 1; k >= 0; k--) {
            switch (levels.get(entryAt.get(k))) {
                case ScopeLevel.Entry scopeLevel -> {
                    if (scopeLevel.name.optIsSome()
                            && scopeLevel.name.optUnwrap().equals(name)) return Opt.some(scopeLevel);
                }
                case ScopeLevel.Temp scopeLevel -> {}
                case ScopeLevel.Place scopeLevel -> {}
                case ScopeLevel.Labeled scopeLevel -> {}
                case ScopeLevel.Catch scopeLevel -> {}
                case ScopeLevel.Finally scopeLevel -> {}
            }
        }
        return Opt.none();
    }

    private void indexEntries() {
        entryAt.clear();
        for (int i = 0; i < levels.size(); i++) {
            switch (levels.get(i)) {
                case ScopeLevel.Entry scopeLevel -> entryAt.add(i);
                case ScopeLevel.Temp scopeLevel -> {}
                case ScopeLevel.Place scopeLevel -> {}
                case ScopeLevel.Labeled scopeLevel -> {}
                case ScopeLevel.Catch scopeLevel -> {}
                case ScopeLevel.Finally scopeLevel -> {}
            }
        }
    }

    private record MergedEntry(Binding binding, long state, long dropState) {}

    public Opt<TList<ExprErr>> merge(ExprContext xx, QExprId loc, TList<Scope> others) {
        for (var other : others) {
            if (other.levels.size() != levels.size()) {
                return Opt.some(TList.of(ExprErr.opaque(
                        loc,
                        "Scope.merge: branch produced a scope of different depth (" + other.levels.size() + " vs "
                                + levels.size() + ")")));
            }
        }
        var merged = new TList<Opt<MergedEntry>>(levels.size());
        for (int i = 0; i < levels.size(); i++) {
            switch (levels.get(i)) {
                case ScopeLevel.Temp scopeLevel -> {
                    merged.add(Opt.none());
                }
                case ScopeLevel.Place scopeLevel -> {
                    merged.add(Opt.none());
                }
                case ScopeLevel.Labeled scopeLevel -> {
                    merged.add(Opt.none());
                }
                case ScopeLevel.Catch scopeLevel -> {
                    merged.add(Opt.none());
                }
                case ScopeLevel.Finally scopeLevel -> {
                    merged.add(Opt.none());
                }
                case ScopeLevel.Entry scopeLevel -> {
                    var branchBindings = new TList<Binding>(others.size());
                    boolean anyStateDiffers = false;
                    boolean anyDropStateDiffers = false;
                    for (var other : others) {
                        switch (other.levels.get(i)) {
                            case ScopeLevel.Entry scopeLevelVariant -> {
                                branchBindings.add(scopeLevelVariant.binding);
                                if (scopeLevelVariant.state != scopeLevel.state) anyStateDiffers = true;
                                if (scopeLevelVariant.dropState != scopeLevel.dropState) anyDropStateDiffers = true;
                            }
                            case ScopeLevel.Temp scopeLevelVariant -> {
                                return Opt.some(TList.of(
                                        ExprErr.opaque(loc, "Scope.merge: branch level kind mismatch at " + i)));
                            }
                            case ScopeLevel.Place scopeLevelVariant -> {
                                return Opt.some(TList.of(
                                        ExprErr.opaque(loc, "Scope.merge: branch level kind mismatch at " + i)));
                            }
                            case ScopeLevel.Labeled scopeLevelVariant -> {
                                return Opt.some(TList.of(
                                        ExprErr.opaque(loc, "Scope.merge: branch level kind mismatch at " + i)));
                            }
                            case ScopeLevel.Catch scopeLevelVariant -> {
                                return Opt.some(TList.of(
                                        ExprErr.opaque(loc, "Scope.merge: branch level kind mismatch at " + i)));
                            }
                            case ScopeLevel.Finally scopeLevelVariant -> {
                                return Opt.some(TList.of(
                                        ExprErr.opaque(loc, "Scope.merge: branch level kind mismatch at " + i)));
                            }
                        }
                    }
                    Binding mergedBinding;
                    switch (scopeLevel.binding.bindingMerge(xx, loc, branchBindings)) {
                        case EResult.Ok<Binding> result -> mergedBinding = result.value();
                        case EResult.Failed<Binding> result -> {
                            return Opt.some(result.failedErrors());
                        }
                    }
                    if (!anyStateDiffers) {
                        merged.add(Opt.some(new MergedEntry(mergedBinding, scopeLevel.state, scopeLevel.dropState)));
                    } else {
                        merged.add(Opt.some(new MergedEntry(
                                mergedBinding,
                                vx.nextDropState(),
                                anyDropStateDiffers ? vx.nextDropState() : scopeLevel.dropState)));
                    }
                }
            }
        }
        for (int i = 0; i < levels.size(); i++) {
            switch (levels.get(i)) {
                case ScopeLevel.Entry scopeLevel -> {
                    var m = merged.get(i);
                    if (m.optIsSome()) {
                        scopeLevel.binding = m.optUnwrap().binding();
                        scopeLevel.state = m.optUnwrap().state();
                        scopeLevel.dropState = m.optUnwrap().dropState();
                    }
                }
                case ScopeLevel.Temp scopeLevel -> {}
                case ScopeLevel.Place scopeLevel -> {}
                case ScopeLevel.Labeled scopeLevel -> {}
                case ScopeLevel.Catch scopeLevel -> {}
                case ScopeLevel.Finally scopeLevel -> {}
            }
        }
        return Opt.none();
    }

    public void adopt(Scope other) {
        if (other.id == id) return;
        var src = TList.from(other.levels);
        levels.clear();
        levels.addAll(src);
        indexEntries();
    }
}
