package compilerxyz.main.eval;

import compilerxyz.main.gen.Binding;
import compilerxyz.prelude.annotations.BuiltinPath;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;

public final class ScopeChains {
    private ScopeChains() {}

    @BuiltinPath(value = "eval.exc_dest", scopeId = 5061L)
    public static EResult<Opt<JumpKey>> excDest(ExprContext xx, QExprId loc) {
        return exitDest(xx, loc, Opt.none(), Opt.none(), TList.of());
    }

    private static boolean exitCleans(Opt<ScopeLevel.Labeled> target, ScopeLevel.Entry entry) {
        return target.optIsSome() || !entry.stackOnly;
    }

    private static boolean exitStops(Opt<ScopeLevel.Labeled> target, ScopeLevel level) {
        return switch (level) {
            case ScopeLevel.Catch catch_ -> target.optIsNone();
            case ScopeLevel.Labeled labeled ->
                target.optIsSome() && target.optUnwrap().scopeLevelEmission().id == labeled.scopeLevelEmission().id;
            case ScopeLevel.Entry entry -> false;
            case ScopeLevel.Temp temp -> false;
            case ScopeLevel.Finally finally_ -> false;
        };
    }

    public static EResult<Opt<JumpKey>> exitDest(
            ExprContext xx,
            QExprId loc,
            Opt<ScopeLevel.Labeled> target,
            Opt<Type> argument,
            TList<ScopeLevel.Arrival> returns) {
        var levels = xx.scope.levels;
        var cleanups = new TList<ScopeLevel>();
        Opt<JumpKey> terminal = Opt.none();
        boolean reached = target.optIsNone();
        boolean landing = false;
        for (int i = levels.size() - 1; i >= 0; i--) {
            var level = levels.get(i);
            boolean done = false;
            switch (level) {
                case ScopeLevel.Entry entry -> {
                    if (exitCleans(target, entry)) cleanups.add(entry);
                }
                case ScopeLevel.Temp temp -> cleanups.add(temp);
                case ScopeLevel.Finally finally_ -> {
                    var dropStates = new TList<Long>();
                    for (int j = i - 1; j >= 0; j--) {
                        var below = levels.get(j);
                        if (exitStops(target, below)) break;
                        switch (below) {
                            case ScopeLevel.Entry entry -> {
                                if (exitCleans(target, entry)) dropStates.add(entry.dropState);
                            }
                            case ScopeLevel.Temp temp -> dropStates.add(temp.dropState);
                            case ScopeLevel.Finally inner -> {}
                            case ScopeLevel.Labeled labeled -> {}
                            case ScopeLevel.Catch catch_ -> {}
                        }
                    }
                    var argumentIdx = finally_.scopeLevelEmission().argumentIntern(xx, argument);
                    Opt<ScopeLevel.FinallyPending> found = Opt.none();
                    for (var pending : finally_.pending) {
                        if (pending.target.optIsSome() != target.optIsSome()) continue;
                        if (target.optIsSome()
                                && pending.target.optUnwrap().scopeLevelEmission().id
                                        != target.optUnwrap().scopeLevelEmission().id) continue;
                        if (pending.argumentIdx != argumentIdx) continue;
                        if (pending.dropStates.size() != dropStates.size()) continue;
                        boolean same = true;
                        for (int k = 0; k < dropStates.size() && same; k++) {
                            same = pending.dropStates.get(k).longValue()
                                    == dropStates.get(k).longValue();
                        }
                        if (same) {
                            found = Opt.some(pending);
                            break;
                        }
                    }
                    ScopeLevel.FinallyPending pending;
                    if (found.optIsSome()) {
                        pending = found.optUnwrap();
                    } else {
                        pending = new ScopeLevel.FinallyPending(new JumpKey(), target, argumentIdx, dropStates);
                        finally_.pending.add(pending);
                    }
                    pending.arrivals.add(xx.scope.fork());
                    pending.returns.addAll(returns);
                    terminal = Opt.some(pending.self);
                    done = true;
                }
                case ScopeLevel.Catch catch_ -> {
                    if (exitStops(target, catch_)) {
                        terminal = Opt.some(catch_.handler);
                        catch_.arrivals.add(xx.scope.fork());
                        done = true;
                    }
                }
                case ScopeLevel.Labeled labeled -> {
                    if (exitStops(target, labeled)) {
                        terminal = Opt.some(labeled.end);
                        landing = true;
                        done = true;
                    }
                }
            }
            if (done) {
                reached = true;
                break;
            }
        }
        if (!reached) {
            return EResult.err(
                    loc, "return: no enclosing block to return from (drop code and other detached code cannot return)");
        }
        Opt<String> label;
        if (target.optIsNone()) {
            label = Opt.none();
        } else {
            var targetLabel = target.optUnwrap().label;
            label = Opt.some(targetLabel.optIsSome() ? targetLabel.optUnwrap() : "");
        }
        var drops = new TList<Opt<Code>>(cleanups.size());
        var erb = new Erb(loc);
        for (var level : cleanups) {
            var dropOpt = erb.mustEr(levelDrop(xx, loc, level, levelBinding(level, false)));
            if (dropOpt.optIsSome()) drops.add(dropOpt.optUnwrap());
        }
        if (!erb.errors().isEmpty()) return erb.failed();
        var parent = terminal;
        for (int i = cleanups.size() - 1; i >= 0; i--) {
            var level = cleanups.get(i);
            var emission = level.scopeLevelEmission();
            long dropState =
                    switch (level) {
                        case ScopeLevel.Entry entry -> entry.dropState;
                        case ScopeLevel.Temp temp -> temp.dropState;
                        case ScopeLevel.Finally finally_ -> throw new AssertionError();
                        case ScopeLevel.Labeled labeled -> throw new AssertionError();
                        case ScopeLevel.Catch catch_ -> throw new AssertionError();
                    };
            var key = new ScopeLevel.DestKey(dropState, label, parent, emission.argumentIntern(xx, argument));
            var existingOpt = emission.dests().getOpt(key);
            if (existingOpt.optIsSome()) {
                parent = existingOpt.optUnwrap();
                continue;
            }
            emission.dests().put(key, key.next());
            var cleanup = drops.get(i).optUnwrap();
            Opt<JumpKey> resolved;
            if (cleanup.codeIsNone()) {
                resolved = key.next();
            } else {
                var self = new JumpKey();
                EResult<Code> nodeRes;
                if (key.label().optIsSome()) {
                    nodeRes = xx.target.targetExitTrampoline(
                            xx,
                            loc,
                            self,
                            key.argument(emission),
                            cleanup,
                            key.next().optUnwrap());
                } else {
                    nodeRes = xx.target.targetExcCleanup(xx, loc, self, cleanup, key.next());
                }
                switch (nodeRes) {
                    case EResult.Ok<Code> ok -> emission.blocks().add(ok.value());
                    case EResult.Failed<Code> f -> {
                        return f.failedReerr();
                    }
                }
                resolved = Opt.some(self);
            }
            emission.dests().put(key, resolved);
            parent = resolved;
        }
        if (landing) {
            for (var site : returns) site.scope = xx.scope.fork();
        }
        return EResult.ok(parent);
    }

    @BuiltinPath(value = "eval.drop_scope", scopeId = 5125L)
    public static EResult<Code> dropScope(ExprContext xx, QExprId loc, boolean fork) {
        var levels = xx.scope.levels;
        var bindings = new TList<Opt<Binding>>(levels.size());
        for (int i = levels.size() - 1; i >= 0; i--) bindings.add(levelBinding(levels.get(i), fork));
        var codes = new TList<Code>();
        var erb = new Erb(loc);
        for (int i = levels.size() - 1; i >= 0; i--) {
            var codeOpt = erb.mustEr(levelDrop(xx, loc, levels.get(i), bindings.get(levels.size() - 1 - i)));
            if (codeOpt.optIsNone()) continue;
            var code = codeOpt.optUnwrap();
            if (code.optIsSome()) codes.add(code.optUnwrap());
        }
        if (!erb.errors().isEmpty()) return erb.failed();
        return xx.target.targetSeq(loc, codes);
    }

    private static Opt<Binding> levelBinding(ScopeLevel level, boolean fork) {
        return switch (level) {
            case ScopeLevel.Entry entry
            when !entry.stackOnly -> Opt.some(fork ? entry.binding.bindingFork() : entry.binding);
            default -> Opt.none();
        };
    }

    private static EResult<Opt<Code>> levelDrop(ExprContext xx, QExprId loc, ScopeLevel level, Opt<Binding> binding) {
        return switch (level) {
            case ScopeLevel.Entry entry -> {
                if (binding.optIsNone()) yield EResult.ok(Opt.none());
                yield switch (Eval.dropBinding(xx, loc, binding.optUnwrap())) {
                    case EResult.Ok<Code> ok -> EResult.ok(Opt.some(ok.value()));
                    case EResult.Failed<Code> f -> f.failedReerr();
                };
            }
            case ScopeLevel.Temp temp ->
                switch (Eval.dropValue(xx, loc, new CodeValue(Code.none(loc), EvalOutcome.ofValue(temp.value)))) {
                    case EResult.Ok<Code> ok -> EResult.ok(Opt.some(ok.value()));
                    case EResult.Failed<Code> f -> f.failedReerr();
                };
            case ScopeLevel.Labeled labeled -> EResult.ok(Opt.none());
            case ScopeLevel.Catch catch_ -> EResult.ok(Opt.none());
            case ScopeLevel.Finally finally_ -> EResult.ok(Opt.none());
        };
    }
}
