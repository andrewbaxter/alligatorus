package compilerxyz.main.eval;

import compilerxyz.main.gen.Binding;
import compilerxyz.prelude.annotations.BuiltinPath;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;

public final class ScopeChains {
    private ScopeChains() {}

    @BuiltinPath(value = "eval.exc_dest", scopeId = 5061L)
    public static EResult<Opt<JumpKey>> excDest(ExprContext xx, QExprId loc) {
        return exitDest(xx, loc, Opt.none());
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

    public static EResult<Opt<JumpKey>> exitDest(ExprContext xx, QExprId loc, Opt<ScopeLevel.LabeledExit> exit) {
        var target = exit.optMap(ScopeLevel.LabeledExit::target);
        var cleanups = new TList<ScopeLevel>();
        var cleanupLevels = new TList<Integer>();
        Opt<JumpKey> terminal = Opt.none();
        boolean reached = target.optIsNone();
        Opt<TList<Scope>> arrivalScopes = Opt.none();
        Opt<ScopeLevel.Landing> landing = Opt.none();
        for (int i = xx.scope.levelCount() - 1; i >= 0; i--) {
            var level = xx.scope.levelAt(i);
            boolean done = false;
            switch (level) {
                case ScopeLevel.Entry entry -> {
                    if (exitCleans(target, entry)) {
                        cleanups.add(entry);
                        cleanupLevels.add(i);
                    }
                }
                case ScopeLevel.Temp temp -> {
                    cleanups.add(temp);
                    cleanupLevels.add(i);
                }
                case ScopeLevel.Finally finally_ -> {
                    var dropStates = new TList<Long>();
                    for (int j = i - 1; j >= 0; j--) {
                        var below = xx.scope.levelAt(j);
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
                    Opt<ScopeLevel.FinallyPending> found = Opt.none();
                    if (exit.optIsNone()) {
                        for (var pending : finally_.landing.pending) {
                            if (pending.exit.optIsSome()) continue;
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
                    }
                    ScopeLevel.FinallyPending pending;
                    if (found.optIsSome()) {
                        pending = found.optUnwrap();
                    } else {
                        pending = new ScopeLevel.FinallyPending(new JumpKey(), exit, dropStates);
                        finally_.landing.pending.add(pending);
                    }
                    arrivalScopes = Opt.some(pending.arrivals);
                    terminal = Opt.some(pending.self);
                    done = true;
                }
                case ScopeLevel.Catch catch_ -> {
                    if (exitStops(target, catch_)) {
                        terminal = Opt.some(catch_.handler);
                        arrivalScopes = Opt.some(catch_.landing.arrivals);
                        done = true;
                    }
                }
                case ScopeLevel.Labeled labeled -> {
                    if (exitStops(target, labeled)) {
                        terminal = Opt.some(exit.optUnwrap().stub());
                        landing = Opt.some(labeled.landing);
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
        var argument =
                switch (exit) {
                    case Opt.None<ScopeLevel.LabeledExit> none -> Opt.<Type>none();
                    case Opt.Some<ScopeLevel.LabeledExit> some -> some.value().argument();
                };
        var drops = new TList<Opt<Code>>(cleanups.size());
        var erb = new Erb(loc);
        for (int i = 0; i < cleanups.size(); i++) {
            var level = cleanups.get(i);
            var dropOpt = erb.mustEr(
                    levelDrop(xx, loc, level, cleanupLevels.get(i), levelBinding(xx.scope.id(), level, false)));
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
        if (arrivalScopes.optIsSome()) {
            arrivalScopes.optUnwrap().add(xx.scope.fork());
        }
        if (landing.optIsSome()) {
            var e = exit.optUnwrap();
            landing.optUnwrap()
                    .arrivals
                    .add(new ScopeLevel.Arrival(e.value(), e.argument(), e.stub(), xx.scope.fork()));
        }
        return EResult.ok(parent);
    }

    @BuiltinPath(value = "eval.drop_scope", scopeId = 5125L)
    public static EResult<Code> dropScope(ExprContext xx, QExprId loc, boolean fork) {
        var count = xx.scope.levelCount();
        var bindings = new TList<Opt<Binding>>(count);
        var scope = fork ? xx.vx.ix.scopeIdNext() : xx.scope.id();
        for (int i = count - 1; i >= 0; i--) bindings.add(levelBinding(scope, xx.scope.levelAt(i), fork));
        var codes = new TList<Code>();
        var erb = new Erb(loc);
        for (int i = count - 1; i >= 0; i--) {
            var codeOpt = erb.mustEr(levelDrop(xx, loc, xx.scope.levelAt(i), i, bindings.get(count - 1 - i)));
            if (codeOpt.optIsNone()) continue;
            var code = codeOpt.optUnwrap();
            if (code.optIsSome()) codes.add(code.optUnwrap());
        }
        if (!erb.errors().isEmpty()) return erb.failed();
        return xx.target.targetSeq(loc, codes);
    }

    private static Opt<Binding> levelBinding(long scope, ScopeLevel level, boolean fork) {
        return switch (level) {
            case ScopeLevel.Entry entry
            when !entry.stackOnly -> Opt.some(fork ? entry.binding.bindingFork(scope) : entry.binding);
            default -> Opt.none();
        };
    }

    private static EResult<Opt<Code>> levelDrop(
            ExprContext xx, QExprId loc, ScopeLevel level, int dropLevel, Opt<Binding> binding) {
        return switch (level) {
            case ScopeLevel.Entry entry -> {
                if (binding.optIsNone()) yield EResult.ok(Opt.none());
                yield switch (Eval.dropBinding(xx, loc, binding.optUnwrap(), dropLevel)) {
                    case EResult.Ok<Code> ok -> EResult.ok(Opt.some(ok.value()));
                    case EResult.Failed<Code> f -> f.failedReerr();
                };
            }
            case ScopeLevel.Temp temp ->
                switch (Eval.dropValueAt(
                        xx, loc, new CodeValue(Code.none(loc), EvalOutcome.ofValue(temp.value)), dropLevel)) {
                    case EResult.Ok<Code> ok -> EResult.ok(Opt.some(ok.value()));
                    case EResult.Failed<Code> f -> f.failedReerr();
                };
            case ScopeLevel.Labeled labeled -> EResult.ok(Opt.none());
            case ScopeLevel.Catch catch_ -> EResult.ok(Opt.none());
            case ScopeLevel.Finally finally_ -> EResult.ok(Opt.none());
        };
    }
}
