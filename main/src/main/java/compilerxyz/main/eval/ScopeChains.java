package compilerxyz.main.eval;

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
            case ScopeLevel.Catch scopeLevel -> target.optIsNone();
            case ScopeLevel.Labeled scopeLevel ->
                target.optIsSome() && target.optUnwrap().scopeLevelEmission().id == scopeLevel.scopeLevelEmission().id;
            case ScopeLevel.Entry scopeLevel -> false;
            case ScopeLevel.Temp scopeLevel -> false;
            case ScopeLevel.Finally scopeLevel -> false;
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
                case ScopeLevel.Entry scopeLevel -> {
                    if (exitCleans(target, scopeLevel)) {
                        cleanups.add(scopeLevel);
                        cleanupLevels.add(i);
                    }
                }
                case ScopeLevel.Temp scopeLevel -> {
                    cleanups.add(scopeLevel);
                    cleanupLevels.add(i);
                }
                case ScopeLevel.Finally scopeLevel -> {
                    var dropStates = new TList<Long>();
                    for (int j = i - 1; j >= 0; j--) {
                        var below = xx.scope.levelAt(j);
                        if (exitStops(target, below)) break;
                        switch (below) {
                            case ScopeLevel.Entry scopeLevelVariant -> {
                                if (exitCleans(target, scopeLevelVariant)) dropStates.add(scopeLevelVariant.dropState);
                            }
                            case ScopeLevel.Temp scopeLevelVariant -> dropStates.add(scopeLevelVariant.dropState);
                            case ScopeLevel.Finally scopeLevelVariant -> {}
                            case ScopeLevel.Labeled scopeLevelVariant -> {}
                            case ScopeLevel.Catch scopeLevelVariant -> {}
                        }
                    }
                    Opt<ScopeLevel.FinallyPending> found = Opt.none();
                    if (exit.optIsNone()) {
                        for (var pending : scopeLevel.landing.pending) {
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
                        scopeLevel.landing.pending.add(pending);
                    }
                    arrivalScopes = Opt.some(pending.arrivals);
                    terminal = Opt.some(pending.self);
                    done = true;
                }
                case ScopeLevel.Catch scopeLevel -> {
                    if (exitStops(target, scopeLevel)) {
                        terminal = Opt.some(scopeLevel.handler);
                        arrivalScopes = Opt.some(scopeLevel.landing.arrivals);
                        done = true;
                    }
                }
                case ScopeLevel.Labeled scopeLevel -> {
                    if (exitStops(target, scopeLevel)) {
                        terminal = Opt.some(exit.optUnwrap().stub());
                        landing = Opt.some(scopeLevel.landing);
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
        var argument = switch (exit) {
            case Opt.None<ScopeLevel.LabeledExit> opt -> Opt.<Type>none();
            case Opt.Some<ScopeLevel.LabeledExit> opt -> opt.value().argument();
        };
        var dropXx = exit.optIsNone() ? forkedContext(xx) : xx;
        var drops = new TList<Opt<Code>>(cleanups.size());
        var erb = new Erb(loc);
        for (int i = 0; i < cleanups.size(); i++) {
            int dropLevel = cleanupLevels.get(i);
            var dropOpt = erb.mustEr(levelDrop(dropXx, loc, dropXx.scope.levelAt(dropLevel), dropLevel));
            if (dropOpt.optIsSome()) drops.add(dropOpt.optUnwrap());
        }
        if (!erb.errors().isEmpty()) return erb.failed();
        var parent = terminal;
        for (int i = cleanups.size() - 1; i >= 0; i--) {
            var level = cleanups.get(i);
            var emission = level.scopeLevelEmission();
            long dropState = switch (level) {
                case ScopeLevel.Entry scopeLevel -> scopeLevel.dropState;
                case ScopeLevel.Temp scopeLevel -> scopeLevel.dropState;
                case ScopeLevel.Finally scopeLevel -> throw new AssertionError();
                case ScopeLevel.Labeled scopeLevel -> throw new AssertionError();
                case ScopeLevel.Catch scopeLevel -> throw new AssertionError();
            };
            var key = new ScopeLevel.DestKey(dropState, label, parent, emission.argumentIntern(xx, argument));
            var existingOpt = emission.dests().getOpt(key);
            if (existingOpt.optIsSome()) {
                parent = existingOpt.optUnwrap();
                continue;
            }
            emission.dests().put(key, key.next());
            var cleanupOpt = drops.get(i);
            Opt<JumpKey> resolved;
            if (cleanupOpt.optIsNone() || cleanupOpt.optUnwrap().codeIsNone()) {
                resolved = key.next();
            } else {
                var cleanup = cleanupOpt.optUnwrap();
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
                    case EResult.Ok<Code> result -> emission.blocks().add(result.value());
                    case EResult.Failed<Code> result -> {
                        return result.failedReerr();
                    }
                }
                resolved = Opt.some(self);
            }
            emission.dests().put(key, resolved);
            parent = resolved;
        }
        if (arrivalScopes.optIsSome()) {
            arrivalScopes.optUnwrap().add(exit.optIsNone() ? dropXx.scope : xx.scope.fork());
        }
        if (landing.optIsSome()) {
            var e = exit.optUnwrap();
            landing.optUnwrap()
                    .arrivals
                    .add(new ScopeLevel.Arrival(e.value(), e.argument(), e.stub(), xx.scope.fork()));
        }
        return EResult.ok(parent);
    }

    private static ExprContext forkedContext(ExprContext xx) {
        return new ExprContext(xx.scope.fork(), xx.target, xx.vx, xx.importState, xx.currentExceptionType, xx.site);
    }

    @BuiltinPath(value = "eval.drop_scope", scopeId = 5125L)
    public static EResult<Code> dropScope(ExprContext xx, QExprId loc, boolean fork) {
        var dropXx = fork ? forkedContext(xx) : xx;
        var count = dropXx.scope.levelCount();
        var codes = new TList<Code>();
        var erb = new Erb(loc);
        for (int i = count - 1; i >= 0; i--) {
            var codeOpt = erb.mustEr(levelDrop(dropXx, loc, dropXx.scope.levelAt(i), i));
            if (codeOpt.optIsNone()) continue;
            var code = codeOpt.optUnwrap();
            if (code.optIsSome()) codes.add(code.optUnwrap());
        }
        if (!erb.errors().isEmpty()) return erb.failed();
        return xx.target.targetSeq(loc, codes);
    }

    private static EResult<Opt<Code>> levelDrop(ExprContext xx, QExprId loc, ScopeLevel level, int dropLevel) {
        return switch (level) {
            case ScopeLevel.Entry scopeLevel -> {
                if (scopeLevel.stackOnly) yield EResult.ok(Opt.none());
                yield switch (Eval.dropBinding(xx, loc, scopeLevel.binding, dropLevel)) {
                    case EResult.Ok<Code> result -> {
                        scopeLevel.uses.dropObserve(result.value());
                        yield EResult.ok(Opt.some(result.value()));
                    }
                    case EResult.Failed<Code> result -> result.failedReerr();
                };
            }
            case ScopeLevel.Temp scopeLevel ->
                switch (Eval.dropValueAt(
                        xx, loc, new CodeValue(Code.none(loc), EvalOutcome.ofValue(scopeLevel.value)), dropLevel)) {
                    case EResult.Ok<Opt<Code>> result -> result;
                    case EResult.Failed<Opt<Code>> result -> result;
                };
            case ScopeLevel.Labeled scopeLevel -> EResult.ok(Opt.none());
            case ScopeLevel.Catch scopeLevel -> EResult.ok(Opt.none());
            case ScopeLevel.Finally scopeLevel -> EResult.ok(Opt.none());
        };
    }
}
