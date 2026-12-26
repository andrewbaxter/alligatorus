package compilerxyz.main.eval;

import compilerxyz.main.gen.AspectPlace;
import compilerxyz.main.gen.GenAspectPlace;
import compilerxyz.prelude.annotations.BuiltinPath;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;

public final class ScopeChains {
    private ScopeChains() {}

    @BuiltinPath(value = "eval.exc_dest", scopeId = 5061L)
    public static EResult<Opt<JumpKey>> excDest(ExprContext xx, QExprId loc) {
        return exitDest(xx, loc, Opt.none(), false);
    }

    private static boolean exitCleans(Opt<ScopeLevel.Labeled> target, ScopeLevel.Entry entry) {
        return target.optIsSome() || !entry.stackOnly;
    }

    private static boolean exitStops(Opt<ScopeLevel.Labeled> target, boolean unwind, ScopeLevel level) {
        return switch (level) {
            case ScopeLevel.Catch scopeLevel -> target.optIsNone() && !unwind;
            case ScopeLevel.Labeled scopeLevel ->
                target.optIsSome() && target.optUnwrap().scopeLevelEmission().id == scopeLevel.scopeLevelEmission().id;
            case ScopeLevel.Entry scopeLevel -> false;
            case ScopeLevel.Temp scopeLevel -> false;
            case ScopeLevel.Place scopeLevel -> false;
            case ScopeLevel.Finally scopeLevel -> false;
        };
    }

    public static EResult<Opt<JumpKey>> exitDest(
            ExprContext xx, QExprId loc, Opt<ScopeLevel.LabeledExit> exit, boolean unwind) {
        var target = exit.optMap(ScopeLevel.LabeledExit::target);
        var cleanups = new TList<ScopeLevel>();
        var cleanupLevels = new TList<Integer>();
        Opt<JumpKey> terminal = Opt.none();
        boolean reached = target.optIsNone();
        Opt<TList<Scope>> arrivalScopes = Opt.none();
        Opt<ScopeLevel.Landing> landing = Opt.none();
        Opt<ScopeLevel.LandingFinally> pendingLanding = Opt.none();
        Opt<ScopeLevel.FinallyPending> pendingNew = Opt.none();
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
                case ScopeLevel.Place scopeLevel -> {
                    cleanups.add(scopeLevel);
                    cleanupLevels.add(i);
                }
                case ScopeLevel.Finally scopeLevel -> {
                    var dropStates = new TList<Long>();
                    for (int j = i - 1; j >= 0; j--) {
                        var below = xx.scope.levelAt(j);
                        if (exitStops(target, unwind, below)) break;
                        switch (below) {
                            case ScopeLevel.Entry scopeLevelVariant -> {
                                if (exitCleans(target, scopeLevelVariant)) dropStates.add(scopeLevelVariant.dropState);
                            }
                            case ScopeLevel.Temp scopeLevelVariant -> dropStates.add(scopeLevelVariant.dropState);
                            case ScopeLevel.Place scopeLevelVariant -> dropStates.add(scopeLevelVariant.dropState);
                            case ScopeLevel.Finally scopeLevelVariant -> {}
                            case ScopeLevel.Labeled scopeLevelVariant -> {}
                            case ScopeLevel.Catch scopeLevelVariant -> {}
                        }
                    }
                    Opt<ScopeLevel.FinallyPending> found = Opt.none();
                    if (exit.optIsNone()) {
                        for (var pending : scopeLevel.landing.pending) {
                            if (pending.exit.optIsSome()) continue;
                            if (pending.unwind != unwind) continue;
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
                        pending = new ScopeLevel.FinallyPending(new JumpKey(), exit, unwind, dropStates);
                        pendingLanding = Opt.some(scopeLevel.landing);
                        pendingNew = Opt.some(pending);
                    }
                    arrivalScopes = Opt.some(pending.arrivals);
                    terminal = Opt.some(pending.self);
                    done = true;
                }
                case ScopeLevel.Catch scopeLevel -> {
                    if (exitStops(target, unwind, scopeLevel)) {
                        terminal = Opt.some(scopeLevel.handler);
                        arrivalScopes = Opt.some(scopeLevel.landing.arrivals);
                        done = true;
                    }
                }
                case ScopeLevel.Labeled scopeLevel -> {
                    if (exitStops(target, unwind, scopeLevel)) {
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
        ScopeChainBuilt chain;
        if (exit.optIsNone()) {
            var shape = new StringBuilder();
            for (int i = 0; i < xx.scope.levelCount(); i++) {
                var level = xx.scope.levelAt(i);
                shape.append(level.scopeLevelEmission().id);
                switch (level) {
                    case ScopeLevel.Entry scopeLevel ->
                        shape.append('e').append(scopeLevel.state).append(':').append(scopeLevel.dropState);
                    case ScopeLevel.Temp scopeLevel -> shape.append('t').append(scopeLevel.dropState);
                    case ScopeLevel.Place scopeLevel -> shape.append('p').append(scopeLevel.dropState);
                    case ScopeLevel.Finally scopeLevel -> shape.append('f');
                    case ScopeLevel.Labeled scopeLevel -> shape.append('l');
                    case ScopeLevel.Catch scopeLevel -> shape.append('c');
                }
                shape.append(';');
            }
            var chainKey = new ScopeChainKey(unwind, shape.toString());
            var targetChainsOpt = xx.vx.scopeChains.getOpt(xx.target);
            TMap<ScopeChainKey, ScopeChainBuilt> targetChains;
            if (targetChainsOpt.optIsSome()) {
                targetChains = targetChainsOpt.optUnwrap();
            } else {
                targetChains = new TMap<>();
                xx.vx.scopeChains.put(xx.target, targetChains);
            }
            var hit = targetChains.getOpt(chainKey);
            if (hit.optIsSome()) {
                chain = hit.optUnwrap();
            } else {
                switch (chainBuild(xx, loc, exit, unwind, cleanups, cleanupLevels, terminal, label, argument)) {
                    case EResult.Ok<ScopeChainBuilt> result -> chain = result.value();
                    case EResult.Failed<ScopeChainBuilt> result -> {
                        return result.failedReerr();
                    }
                }
                targetChains.put(chainKey, chain);
            }
        } else {
            switch (chainBuild(xx, loc, exit, unwind, cleanups, cleanupLevels, terminal, label, argument)) {
                case EResult.Ok<ScopeChainBuilt> result -> chain = result.value();
                case EResult.Failed<ScopeChainBuilt> result -> {
                    return result.failedReerr();
                }
            }
        }
        boolean arrives = chain.arrives();
        if (arrives && pendingNew.optIsSome()) {
            pendingLanding.optUnwrap().pending.add(pendingNew.optUnwrap());
        }
        if (!arrives && exit.optIsSome()) {
            var exitLanding = exit.optUnwrap().target().landing;
            exitLanding.sites--;
            if (exitLanding.sites == 0) exitLanding.valued = false;
        }
        if (arrives && arrivalScopes.optIsSome()) {
            arrivalScopes.optUnwrap().add(exit.optIsNone() ? chain.scope().fork() : xx.scope.fork());
        }
        if (arrives && landing.optIsSome()) {
            var e = exit.optUnwrap();
            landing.optUnwrap()
                    .arrivals
                    .add(new ScopeLevel.Arrival(e.value(), e.argument(), e.stub(), xx.scope.fork()));
        }
        return EResult.ok(chain.head());
    }

    record ScopeChainBuilt(Opt<JumpKey> head, boolean arrives, Scope scope) {}

    record ScopeChainKey(boolean unwind, String shape) {}

    private static EResult<ScopeChainBuilt> chainBuild(
            ExprContext xx,
            QExprId loc,
            Opt<ScopeLevel.LabeledExit> exit,
            boolean unwind,
            TList<ScopeLevel> cleanups,
            TList<Integer> cleanupLevels,
            Opt<JumpKey> terminal,
            Opt<String> label,
            Opt<Type> argument) {
        var dropXx = exit.optIsNone() ? forkedContext(xx) : xx;
        var drops = new TList<Opt<CodeValue>>(cleanups.size());
        var erb = new Erb(loc);
        int built = cleanups.size();
        for (int i = 0; i < cleanups.size(); i++) {
            int dropLevel = cleanupLevels.get(i);
            var dropOpt = erb.mustEr(levelDrop(dropXx, loc, dropXx.scope.levelAt(dropLevel), dropLevel));
            if (dropOpt.optIsNone()) continue;
            var drop = dropOpt.optUnwrap();
            if (drop.optIsSome() && !unwind) {
                var guardedOpt = erb.mustEr(dropGuarded(dropXx, loc, dropLevel, drop.optUnwrap()));
                if (guardedOpt.optIsNone()) continue;
                drop = Opt.some(guardedOpt.optUnwrap());
            }
            drops.add(drop);
            if (drop.optIsSome() && drop.optUnwrap().controlEnded() && !unwind) {
                built = i + 1;
                break;
            }
        }
        if (!erb.errors().isEmpty()) return erb.failed();
        boolean arrives = built == cleanups.size();
        var parent = arrives ? terminal : Opt.<JumpKey>none();
        for (int i = built - 1; i >= 0; i--) {
            var level = cleanups.get(i);
            var emission = level.scopeLevelEmission();
            long dropState = switch (level) {
                case ScopeLevel.Entry scopeLevel -> scopeLevel.dropState;
                case ScopeLevel.Temp scopeLevel -> scopeLevel.dropState;
                case ScopeLevel.Place scopeLevel -> scopeLevel.dropState;
                case ScopeLevel.Finally scopeLevel -> throw new AssertionError();
                case ScopeLevel.Labeled scopeLevel -> throw new AssertionError();
                case ScopeLevel.Catch scopeLevel -> throw new AssertionError();
            };
            var cleanupOpt = drops.get(i);
            var key = new ScopeLevel.DestKey(dropState, label, parent, emission.argumentIntern(xx, argument));
            var existingOpt = emission.dests().getOpt(key);
            if (existingOpt.optIsSome()) {
                parent = existingOpt.optUnwrap();
                continue;
            }
            emission.dests().put(key, key.next());
            Opt<JumpKey> resolved;
            if (cleanupOpt.optIsNone() || cleanupOpt.optUnwrap().code().codeIsNone()) {
                resolved = key.next();
            } else {
                var cleanup = cleanupOpt.optUnwrap();
                if (unwind && parent.optIsSome()) {
                    switch (xx.target.targetGuarded(loc, parent.optUnwrap(), cleanup.code())) {
                        case EResult.Ok<Code> result -> cleanup = new CodeValue(result.value(), cleanup.outcome());
                        case EResult.Failed<Code> result -> {
                            return result.failedReerr();
                        }
                    }
                }
                var self = new JumpKey();
                EResult<Code> nodeRes;
                if (key.label().optIsSome()) {
                    nodeRes = xx.target.targetExitTrampoline(
                            xx,
                            loc,
                            self,
                            key.argument(emission),
                            cleanup,
                            key.next().optIsSome() ? key.next().optUnwrap() : terminal.optUnwrap());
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
        return EResult.ok(new ScopeChainBuilt(parent, arrives, dropXx.scope));
    }

    public static EResult<CodeValue> dropGuarded(ExprContext xx, QExprId loc, int dropLevel, CodeValue drop) {
        if (!xx.target.targetCallsUnwind() || drop.code().codeIsNone()) return EResult.ok(drop);
        var below = xx.scope.fork();
        below.popToLevelCount(dropLevel);
        var belowXx = new ExprContext(below, xx.target, xx.vx, xx.compileConfig, xx.currentExceptionType, xx.site);
        return switch (exitDest(belowXx, loc, Opt.none(), true)) {
            case EResult.Ok<Opt<JumpKey>> result -> {
                if (result.value().optIsNone()) yield EResult.ok(drop);
                yield switch (xx.target.targetGuarded(loc, result.value().optUnwrap(), drop.code())) {
                    case EResult.Ok<Code> guarded -> EResult.ok(new CodeValue(guarded.value(), drop.outcome()));
                    case EResult.Failed<Code> guarded -> guarded.failedReerr();
                };
            }
            case EResult.Failed<Opt<JumpKey>> result -> result.failedReerr();
        };
    }

    private static ExprContext forkedContext(ExprContext xx) {
        return new ExprContext(xx.scope.fork(), xx.target, xx.vx, xx.compileConfig, xx.currentExceptionType, xx.site);
    }

    @BuiltinPath(value = "eval.drop_scope", scopeId = 5125L)
    public static EResult<CodeValue> dropScope(ExprContext xx, QExprId loc, boolean fork) {
        var dropXx = fork ? forkedContext(xx) : xx;
        var count = dropXx.scope.levelCount();
        var parts = new TList<CodeValue>();
        var erb = new Erb(loc);
        for (int i = count - 1; i >= 0; i--) {
            var codeOpt = erb.mustEr(levelDrop(dropXx, loc, dropXx.scope.levelAt(i), i));
            if (codeOpt.optIsNone()) continue;
            var code = codeOpt.optUnwrap();
            if (code.optIsNone()) continue;
            var guardedOpt = erb.mustEr(dropGuarded(dropXx, loc, i, code.optUnwrap()));
            if (guardedOpt.optIsNone()) continue;
            parts.add(guardedOpt.optUnwrap());
            if (guardedOpt.optUnwrap().controlEnded()) break;
        }
        if (!erb.errors().isEmpty()) return erb.failed();
        return Eval.dropSeq(xx, loc, parts);
    }

    private static EResult<Opt<CodeValue>> levelDrop(ExprContext xx, QExprId loc, ScopeLevel level, int dropLevel) {
        return switch (level) {
            case ScopeLevel.Entry scopeLevel -> {
                if (scopeLevel.stackOnly) yield EResult.ok(Opt.none());
                yield switch (Eval.dropBinding(xx, loc, scopeLevel.binding, dropLevel)) {
                    case EResult.Ok<Opt<CodeValue>> result -> {
                        ConstEval.entryDropNote(xx, scopeLevel, result.value());
                        yield result;
                    }
                    case EResult.Failed<Opt<CodeValue>> result -> result;
                };
            }
            case ScopeLevel.Temp scopeLevel ->
                Eval.dropValueAt(
                        xx, loc, new CodeValue(Code.none(loc), EvalOutcome.ofValue(scopeLevel.value)), dropLevel);
            case ScopeLevel.Place scopeLevel -> {
                var releaseXx = new ExprContext(
                        xx.scope.dropView(dropLevel), xx.target, xx.vx, xx.compileConfig, Opt.none(), xx.site);
                yield switch (GenAspectPlace.getMaybe(releaseXx, scopeLevel.value.valueType())) {
                    case Opt.Some<AspectPlace> aspect ->
                        switch (aspect.value()
                                .aspectPlaceRelease(
                                        releaseXx,
                                        loc,
                                        new CodeValue(Code.none(loc), EvalOutcome.ofValue(scopeLevel.value)))) {
                            case EResult.Ok<Code> result ->
                                EResult.ok(Opt.some(new CodeValue(result.value(), EvalOutcome.NO_VALUE)));
                            case EResult.Failed<Code> result -> result.failedReerr();
                        };
                    case Opt.None<AspectPlace> aspect -> EResult.ok(Opt.none());
                };
            }
            case ScopeLevel.Labeled scopeLevel -> EResult.ok(Opt.none());
            case ScopeLevel.Catch scopeLevel -> EResult.ok(Opt.none());
            case ScopeLevel.Finally scopeLevel -> EResult.ok(Opt.none());
        };
    }
}
