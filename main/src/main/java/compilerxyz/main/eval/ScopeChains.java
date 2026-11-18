package compilerxyz.main.eval;

import compilerxyz.main.gen.Binding;
import compilerxyz.prelude.annotations.BuiltinPath;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;

public final class ScopeChains {
    private ScopeChains() {}

    @BuiltinPath(value = "eval.exc_dest", scopeId = 5061L)
    public static EResult<Opt<JumpKey>> excDest(ExprContext xx, QExprId loc) {
        var levels = xx.scope.levels;
        var cleanups = new TList<ScopeLevel>();
        Opt<JumpKey> terminal = Opt.none();
        for (int i = levels.size() - 1; i >= 0; i--) {
            var level = levels.get(i);
            boolean done = false;
            switch (level) {
                case ScopeLevel.Catch catch_ -> {
                    terminal = Opt.some(catch_.handler);
                    catch_.arrivals.add(xx.scope.fork());
                    done = true;
                }
                case ScopeLevel.Entry entry -> {
                    if (!entry.stackOnly) cleanups.add(entry);
                }
                case ScopeLevel.Temp temp -> cleanups.add(temp);
                case ScopeLevel.Finally finally_ -> cleanups.add(finally_);
                case ScopeLevel.Labeled labeled -> {}
            }
            if (done) break;
        }
        return chain(
                xx,
                loc,
                cleanups,
                terminal,
                level -> new ScopeLevel.DestKey(levelDropState(level), Opt.<String>none(), Opt.<JumpKey>none(), -1));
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

    public interface KeyFor {
        ScopeLevel.DestKey keyFor(ScopeLevel level);
    }

    public static EResult<Opt<JumpKey>> chain(
            ExprContext xx, QExprId loc, TList<ScopeLevel> cleanups, Opt<JumpKey> terminal, KeyFor keyFor) {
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
            var base = keyFor.keyFor(level);
            var key = new ScopeLevel.DestKey(base.dropState(), base.label(), parent, base.argumentIdx());
            var emission = level.scopeLevelEmission();
            var existingOpt = emission.dests().getOpt(key);
            if (existingOpt.optIsSome()) {
                parent = existingOpt.optUnwrap();
                continue;
            }
            var drop = drops.get(i);
            if (drop.optIsNone()) {
                var finally_ = (ScopeLevel.Finally) level;
                var self = new JumpKey();
                finally_.pending.add(new ScopeLevel.FinallyPending(self, key));
                parent = Opt.some(self);
                emission.dests().put(key, parent);
                continue;
            }
            emission.dests().put(key, key.next());
            var cleanup = drop.optUnwrap();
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
        return EResult.ok(parent);
    }

    static long levelDropState(ScopeLevel level) {
        return switch (level) {
            case ScopeLevel.Entry entry -> entry.dropState;
            case ScopeLevel.Temp temp -> temp.dropState;
            case ScopeLevel.Finally finally_ -> 0L;
            case ScopeLevel.Labeled labeled -> throw new AssertionError();
            case ScopeLevel.Catch catch_ -> throw new AssertionError();
        };
    }
}
