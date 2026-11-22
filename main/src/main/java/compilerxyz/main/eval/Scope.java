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
        this.body = vx.ix.uniqueNext();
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

    Scope dropView(TOrderedMap<ConstKey, Binding> base, int dropLevel) {
        var out = new Scope(vx, body, id);
        out.pushAll(base);
        for (int i = 0; i < dropLevel; i++) {
            switch (levels.get(i)) {
                case ScopeLevel.Entry entry -> out.levels.add(entry);
                case ScopeLevel.Temp t -> {}
                case ScopeLevel.Labeled l -> {}
                case ScopeLevel.Catch c -> {}
                case ScopeLevel.Finally f -> {}
            }
        }
        out.indexEntries();
        return out;
    }

    public long id() {
        return id;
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
        var id = vx.nextDropState();
        var entry = new ScopeLevel.Entry(
                Opt.some(name), binding, false, id, id, new ScopeLevel.Emission(vx.nextEmission()));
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

    public ScopeLevel.Labeled pushLabeled(Opt<String> label, boolean returnStop, boolean function) {
        var level = new ScopeLevel.Labeled(
                label,
                returnStop,
                function,
                new JumpKey(),
                new ScopeLevel.Landing(),
                new ScopeLevel.Emission(vx.nextEmission()));
        levels.add(level);
        return level;
    }

    public ScopeLevel.Labeled pushMergeLabeled() {
        var level = new ScopeLevel.Labeled(
                Opt.none(),
                false,
                false,
                new JumpKey(),
                new ScopeLevel.Landing(),
                new ScopeLevel.Emission(vx.nextEmission()));
        levels.add(level);
        return level;
    }

    public ScopeLevel.Catch pushCatch(JumpKey handler) {
        var level = new ScopeLevel.Catch(
                handler, new ScopeLevel.Emission(vx.nextEmission()), new ScopeLevel.LandingCatch());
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
                case ScopeLevel.Entry entry -> {
                    if (entry.emission.id == emission.id) return Opt.some(entry);
                }
                case ScopeLevel.Temp t -> {}
                case ScopeLevel.Labeled l -> {}
                case ScopeLevel.Catch c -> {}
                case ScopeLevel.Finally f -> {}
            }
        }
        return Opt.none();
    }

    public Scope fork() {
        var out = new Scope(vx, body);
        for (var level : levels) {
            out.levels.add(
                    switch (level) {
                        case ScopeLevel.Entry entry ->
                            new ScopeLevel.Entry(
                                    entry.name,
                                    entry.binding.bindingFork(out.id),
                                    entry.stackOnly,
                                    entry.state,
                                    entry.dropState,
                                    entry.emission);
                        case ScopeLevel.Temp temp ->
                            new ScopeLevel.Temp(temp.value, temp.state, temp.dropState, temp.emission);
                        case ScopeLevel.Labeled labeled ->
                            new ScopeLevel.Labeled(
                                    labeled.label,
                                    labeled.returnStop,
                                    labeled.function,
                                    labeled.end,
                                    labeled.landing,
                                    labeled.emission);
                        case ScopeLevel.Catch catch_ ->
                            new ScopeLevel.Catch(catch_.handler, catch_.emission, catch_.landing);
                        case ScopeLevel.Finally finally_ -> new ScopeLevel.Finally(finally_.landing, finally_.emission);
                    });
        }
        out.indexEntries();
        return out;
    }

    Opt<ScopeLevel.Entry> entryNamed(ConstKey name) {
        for (int k = entryAt.size() - 1; k >= 0; k--) {
            switch (levels.get(entryAt.get(k))) {
                case ScopeLevel.Entry entry -> {
                    if (entry.name.optIsSome() && entry.name.optUnwrap().equals(name)) return Opt.some(entry);
                }
                case ScopeLevel.Temp t -> {}
                case ScopeLevel.Labeled l -> {}
                case ScopeLevel.Catch c -> {}
                case ScopeLevel.Finally f -> {}
            }
        }
        return Opt.none();
    }

    private void indexEntries() {
        entryAt.clear();
        for (int i = 0; i < levels.size(); i++) {
            switch (levels.get(i)) {
                case ScopeLevel.Entry entry -> entryAt.add(i);
                case ScopeLevel.Temp t -> {}
                case ScopeLevel.Labeled l -> {}
                case ScopeLevel.Catch c -> {}
                case ScopeLevel.Finally f -> {}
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
                case ScopeLevel.Temp t -> {
                    merged.add(Opt.none());
                }
                case ScopeLevel.Labeled l -> {
                    merged.add(Opt.none());
                }
                case ScopeLevel.Catch c -> {
                    merged.add(Opt.none());
                }
                case ScopeLevel.Finally f -> {
                    merged.add(Opt.none());
                }
                case ScopeLevel.Entry entry -> {
                    var branchBindings = new TList<Binding>(others.size());
                    boolean anyStateDiffers = false;
                    boolean anyDropStateDiffers = false;
                    for (var other : others) {
                        switch (other.levels.get(i)) {
                            case ScopeLevel.Entry otherEntry -> {
                                branchBindings.add(otherEntry.binding);
                                if (otherEntry.state != entry.state) anyStateDiffers = true;
                                if (otherEntry.dropState != entry.dropState) anyDropStateDiffers = true;
                            }
                            case ScopeLevel.Temp t -> {
                                return Opt.some(TList.of(
                                        ExprErr.opaque(loc, "Scope.merge: branch level kind mismatch at " + i)));
                            }
                            case ScopeLevel.Labeled l -> {
                                return Opt.some(TList.of(
                                        ExprErr.opaque(loc, "Scope.merge: branch level kind mismatch at " + i)));
                            }
                            case ScopeLevel.Catch c -> {
                                return Opt.some(TList.of(
                                        ExprErr.opaque(loc, "Scope.merge: branch level kind mismatch at " + i)));
                            }
                            case ScopeLevel.Finally f -> {
                                return Opt.some(TList.of(
                                        ExprErr.opaque(loc, "Scope.merge: branch level kind mismatch at " + i)));
                            }
                        }
                    }
                    Binding mergedBinding;
                    switch (entry.binding.bindingMerge(xx, loc, branchBindings)) {
                        case EResult.Ok<Binding> ok -> mergedBinding = ok.value();
                        case EResult.Failed<Binding> f -> {
                            return Opt.some(f.failedErrors());
                        }
                    }
                    if (!anyStateDiffers) {
                        merged.add(Opt.some(new MergedEntry(mergedBinding, entry.state, entry.dropState)));
                    } else {
                        merged.add(Opt.some(new MergedEntry(
                                mergedBinding,
                                vx.nextDropState(),
                                anyDropStateDiffers ? vx.nextDropState() : entry.dropState)));
                    }
                }
            }
        }
        for (int i = 0; i < levels.size(); i++) {
            switch (levels.get(i)) {
                case ScopeLevel.Entry entry -> {
                    var m = merged.get(i);
                    if (m.optIsSome()) {
                        entry.binding = m.optUnwrap().binding();
                        entry.state = m.optUnwrap().state();
                        entry.dropState = m.optUnwrap().dropState();
                    }
                }
                case ScopeLevel.Temp t -> {}
                case ScopeLevel.Labeled l -> {}
                case ScopeLevel.Catch c -> {}
                case ScopeLevel.Finally f -> {}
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
