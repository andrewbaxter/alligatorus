package compilerxyz.main.eval;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.ArtifactSupport;
import compilerxyz.main.artifact.Exporters;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;

public final class ExprArtifacts {
    private ExprArtifacts() {}

    public static EResult<Expr> exprFromArtifact(ExprContext xx, ArtifactExpr art) {
        var loc = art.loc().toQExprId();
        var v = art.variant();
        switch (v) {
            case ArtifactExpr.Variant.As a -> {
                var erb = new Erb(loc);
                var base = erb.mustEr(exprFromArtifact(xx, a.base()));
                var target = erb.mustEr(exprFromArtifact(xx, a.target()));
                if (base.optIsNone() || target.optIsNone()) return erb.failed();
                return EResult.ok(new Expr(loc, new Expr.As(base.optUnwrap(), target.optUnwrap())));
            }
            case ArtifactExpr.Variant.Bind b -> {
                var erb = new Erb(loc);
                var base = erb.mustEr(exprFromArtifact(xx, b.base()));
                var value = erb.mustEr(exprFromArtifact(xx, b.value()));
                if (base.optIsNone() || value.optIsNone()) return erb.failed();
                return EResult.ok(new Expr(loc, new Expr.Bind(base.optUnwrap(), value.optUnwrap())));
            }
            case ArtifactExpr.Variant.Call c -> {
                var erb = new Erb(loc);
                var func = erb.mustEr(exprFromArtifact(xx, c.func()));
                var arg = erb.mustEr(exprFromArtifact(xx, c.arg()));
                if (func.optIsNone() || arg.optIsNone()) return erb.failed();
                return EResult.ok(new Expr(loc, new Expr.Call(func.optUnwrap(), arg.optUnwrap())));
            }
            case ArtifactExpr.Variant.Pipe p -> {
                var erb = new Erb(loc);
                var self = erb.mustEr(exprFromArtifact(xx, p.self()));
                var func = erb.mustEr(exprFromArtifact(xx, p.func()));
                var arg = erb.mustEr(exprFromArtifact(xx, p.arg()));
                if (self.optIsNone() || func.optIsNone() || arg.optIsNone()) return erb.failed();
                return EResult.ok(new Expr(loc, new Expr.Pipe(self.optUnwrap(), func.optUnwrap(), arg.optUnwrap())));
            }
            case ArtifactExpr.Variant.Field f -> {
                var erb = new Erb(loc);
                var base = erb.mustEr(exprFromArtifact(xx, f.base()));
                var key = erb.mustEr(exprFromArtifact(xx, f.key()));
                if (base.optIsNone() || key.optIsNone()) return erb.failed();
                return EResult.ok(new Expr(loc, new Expr.Field(base.optUnwrap(), key.optUnwrap())));
            }
            case ArtifactExpr.Variant.Loop lp -> {
                return switch (exprFromArtifact(xx, lp.body())) {
                    case EResult.Ok<Expr> ok -> EResult.ok(new Expr(loc, new Expr.Loop(ok.value())));
                    case EResult.Failed<Expr> fl -> fl.failedReerr();
                };
            }
            case ArtifactExpr.Variant.Graft g -> {
                return switch (exprFromArtifact(xx, g.expr())) {
                    case EResult.Ok<Expr> ok -> EResult.ok(new Expr(loc, new Expr.Graft.Pending(ok.value())));
                    case EResult.Failed<Expr> fl -> fl.failedReerr();
                };
            }
            case ArtifactExpr.Variant.If i -> {
                var erb = new Erb(loc);
                var conds = new TList<Expr.ConditionBranch>(i.conditions().size());
                for (var b : i.conditions()) {
                    var c = erb.mustEr(exprFromArtifact(xx, b.condition()));
                    var bo = erb.mustEr(exprFromArtifact(xx, b.body()));
                    if (c.optIsNone() || bo.optIsNone()) continue;
                    conds.add(new Expr.ConditionBranch(c.optUnwrap(), bo.optUnwrap()));
                }
                Opt<Expr> else_ = Opt.none();
                if (i.else_().optIsSome())
                    else_ = erb.mustEr(exprFromArtifact(xx, i.else_().optUnwrap()));
                if (!erb.errors().isEmpty()) return erb.failed();
                return EResult.ok(new Expr(loc, new Expr.If(conds, else_)));
            }
            case ArtifactExpr.Variant.Labeled lb -> {
                return switch (exprFromArtifact(xx, lb.inner())) {
                    case EResult.Ok<Expr> ok ->
                        EResult.ok(new Expr(loc, new Expr.Labeled(lb.label(), ok.value(), lb.returnStop())));
                    case EResult.Failed<Expr> fl -> fl.failedReerr();
                };
            }
            case ArtifactExpr.Variant.Return rt -> {
                if (rt.value().optIsNone()) return EResult.ok(new Expr(loc, new Expr.Return(rt.label(), Opt.none())));
                return switch (exprFromArtifact(xx, rt.value().optUnwrap())) {
                    case EResult.Ok<Expr> ok ->
                        EResult.ok(new Expr(loc, new Expr.Return(rt.label(), Opt.some(ok.value()))));
                    case EResult.Failed<Expr> fl -> fl.failedReerr();
                };
            }
            case ArtifactExpr.Variant.Lowered l -> {
                return switch (ArtifactSupport.importArtifact(xx, loc, l.value())) {
                    case EResult.Ok<Object> ok ->
                        EResult.ok(new Expr(
                                loc,
                                new Expr.Lowered(new Expr.LoweredValue(MustCast.mustCast(Value.class, ok.value())))));
                    case EResult.Failed<Object> fl -> fl.failedReerr();
                };
            }
            case ArtifactExpr.Variant.Lower lo -> {
                return switch (exprFromArtifact(xx, lo.expr())) {
                    case EResult.Ok<Expr> ok -> EResult.ok(new Expr(loc, new Expr.Lower(ok.value())));
                    case EResult.Failed<Expr> fl -> fl.failedReerr();
                };
            }
            case ArtifactExpr.Variant.Match m -> {
                var erb = new Erb(loc);
                var base = erb.mustEr(exprFromArtifact(xx, m.base()));
                var cases = new TList<Expr.MatchBranch>(m.cases().size());
                for (var c : m.cases()) {
                    var cond = erb.mustEr(exprFromArtifact(xx, c.condition()));
                    var body = erb.mustEr(exprFromArtifact(xx, c.body()));
                    if (cond.optIsNone() || body.optIsNone()) continue;
                    cases.add(new Expr.MatchBranch(cond.optUnwrap(), body.optUnwrap()));
                }
                var elementKey = erb.mustEr(exprFromArtifact(xx, m.elementKey()));
                Opt<Expr> fallback = Opt.none();
                if (m.fallback().optIsSome())
                    fallback = erb.mustEr(exprFromArtifact(xx, m.fallback().optUnwrap()));
                if (!erb.errors().isEmpty() || base.optIsNone() || elementKey.optIsNone()) return erb.failed();
                return EResult.ok(
                        new Expr(loc, new Expr.Match(base.optUnwrap(), cases, elementKey.optUnwrap(), fallback)));
            }
            case ArtifactExpr.Variant.OperatorBinary oa -> {
                var erb = new Erb(loc);
                var base = erb.mustEr(exprFromArtifact(xx, oa.base()));
                var reference = erb.mustEr(exprFromArtifact(xx, oa.reference()));
                if (base.optIsNone() || reference.optIsNone()) return erb.failed();
                return EResult.ok(
                        new Expr(loc, new Expr.OperatorBinary(oa.op(), base.optUnwrap(), reference.optUnwrap())));
            }
            case ArtifactExpr.Variant.OperatorUnary ou -> {
                return switch (exprFromArtifact(xx, ou.base())) {
                    case EResult.Ok<Expr> ok -> EResult.ok(new Expr(loc, new Expr.OperatorUnary(ou.op(), ok.value())));
                    case EResult.Failed<Expr> fl -> fl.failedReerr();
                };
            }
            case ArtifactExpr.Variant.Record r -> {
                var erb = new Erb(loc);
                var entries = new TList<Expr.RecordEntry>(r.entries().size());
                for (var e : r.entries()) {
                    var k = erb.mustEr(exprFromArtifact(xx, e.key()));
                    var val = erb.mustEr(exprFromArtifact(xx, e.value()));
                    if (k.optIsNone() || val.optIsNone()) continue;
                    entries.add(new Expr.RecordEntry(k.optUnwrap(), val.optUnwrap()));
                }
                if (!erb.errors().isEmpty()) return erb.failed();
                return EResult.ok(new Expr(loc, new Expr.Record(entries)));
            }
            case ArtifactExpr.Variant.ScopeUse su -> {
                return switch (exprFromArtifact(xx, su.key())) {
                    case EResult.Ok<Expr> ok -> EResult.ok(new Expr(loc, new Expr.ScopeUse(ok.value())));
                    case EResult.Failed<Expr> fl -> fl.failedReerr();
                };
            }
            case ArtifactExpr.Variant.Seq s -> {
                var erb = new Erb(loc);
                var exprs = new TList<Expr>(s.exprs().size());
                for (var e : s.exprs()) {
                    var r = erb.mustEr(exprFromArtifact(xx, e));
                    if (r.optIsNone()) continue;
                    exprs.add(r.optUnwrap());
                }
                if (!erb.errors().isEmpty()) return erb.failed();
                return EResult.ok(new Expr(loc, new Expr.Seq(exprs, s.returnStop())));
            }
            case ArtifactExpr.Variant.Set se -> {
                var erb = new Erb(loc);
                var base = erb.mustEr(exprFromArtifact(xx, se.base()));
                var value = erb.mustEr(exprFromArtifact(xx, se.value()));
                if (base.optIsNone() || value.optIsNone()) return erb.failed();
                return EResult.ok(new Expr(loc, new Expr.Set(base.optUnwrap(), value.optUnwrap())));
            }
            case ArtifactExpr.Variant.Stage st -> {
                return switch (exprFromArtifact(xx, st.expr())) {
                    case EResult.Ok<Expr> ok -> EResult.ok(new Expr(loc, new Expr.Stage(ok.value())));
                    case EResult.Failed<Expr> fl -> fl.failedReerr();
                };
            }
            case ArtifactExpr.Variant.Import im -> {
                return switch (exprFromArtifact(xx, im.arg())) {
                    case EResult.Ok<Expr> ok -> EResult.ok(new Expr(loc, new Expr.Import(ok.value())));
                    case EResult.Failed<Expr> fl -> fl.failedReerr();
                };
            }
            case ArtifactExpr.Variant.ImportOverride o -> {
                return switch (exprFromArtifact(xx, o.body())) {
                    case EResult.Ok<Expr> ok -> EResult.ok(new Expr(loc, new Expr.ImportOverride(ok.value())));
                    case EResult.Failed<Expr> fl -> fl.failedReerr();
                };
            }
            case ArtifactExpr.Variant.Try t -> {
                var erb = new Erb(loc);
                var body = erb.mustEr(exprFromArtifact(xx, t.body()));
                Opt<Expr.TryCatch> catchClause = Opt.none();
                if (t.catchClause().optIsSome()) {
                    var c = t.catchClause().optUnwrap();
                    var name = erb.mustEr(exprFromArtifact(xx, c.bindingName()));
                    var ex = erb.mustEr(exprFromArtifact(xx, c.exceptionType()));
                    var b = erb.mustEr(exprFromArtifact(xx, c.body()));
                    if (name.optIsSome() && ex.optIsSome() && b.optIsSome())
                        catchClause = Opt.some(new Expr.TryCatch(name.optUnwrap(), ex.optUnwrap(), b.optUnwrap()));
                }
                Opt<Expr> finallyBlock = Opt.none();
                if (t.finallyBlock().optIsSome())
                    finallyBlock =
                            erb.mustEr(exprFromArtifact(xx, t.finallyBlock().optUnwrap()));
                if (!erb.errors().isEmpty() || body.optIsNone()) return erb.failed();
                return EResult.ok(new Expr(loc, new Expr.Try(body.optUnwrap(), catchClause, finallyBlock)));
            }
            case ArtifactExpr.Variant.Tuple tu -> {
                var erb = new Erb(loc);
                var elements = new TList<Expr>(tu.elements().size());
                for (var e : tu.elements()) {
                    var r = erb.mustEr(exprFromArtifact(xx, e));
                    if (r.optIsNone()) continue;
                    elements.add(r.optUnwrap());
                }
                if (!erb.errors().isEmpty()) return erb.failed();
                return EResult.ok(new Expr(loc, new Expr.Tuple(elements)));
            }
        }
    }

    public static EResult<ArtifactExpr> exprToArtifact(ExprContext xx, Expr expr) {
        var loc = ArtifactExpr.ArtifactQExprId.fromQExprId(expr.loc());
        var v = expr.variant();
        switch (v) {
            case Expr.As a -> {
                var erb = new Erb(expr.loc());
                var base = erb.mustEr(exprToArtifact(xx, a.base()));
                var target = erb.mustEr(exprToArtifact(xx, a.target()));
                if (base.optIsNone() || target.optIsNone()) return erb.failed();
                return EResult.ok(
                        new ArtifactExpr(loc, new ArtifactExpr.Variant.As(base.optUnwrap(), target.optUnwrap())));
            }
            case Expr.Bind b -> {
                var erb = new Erb(expr.loc());
                var base = erb.mustEr(exprToArtifact(xx, b.base()));
                var value = erb.mustEr(exprToArtifact(xx, b.value()));
                if (base.optIsNone() || value.optIsNone()) return erb.failed();
                return EResult.ok(
                        new ArtifactExpr(loc, new ArtifactExpr.Variant.Bind(base.optUnwrap(), value.optUnwrap())));
            }
            case Expr.Call c -> {
                var erb = new Erb(expr.loc());
                var func = erb.mustEr(exprToArtifact(xx, c.func()));
                var arg = erb.mustEr(exprToArtifact(xx, c.arg()));
                if (func.optIsNone() || arg.optIsNone()) return erb.failed();
                return EResult.ok(
                        new ArtifactExpr(loc, new ArtifactExpr.Variant.Call(func.optUnwrap(), arg.optUnwrap())));
            }
            case Expr.Pipe p -> {
                var erb = new Erb(expr.loc());
                var self = erb.mustEr(exprToArtifact(xx, p.self()));
                var func = erb.mustEr(exprToArtifact(xx, p.func()));
                var arg = erb.mustEr(exprToArtifact(xx, p.arg()));
                if (self.optIsNone() || func.optIsNone() || arg.optIsNone()) return erb.failed();
                return EResult.ok(new ArtifactExpr(
                        loc, new ArtifactExpr.Variant.Pipe(self.optUnwrap(), func.optUnwrap(), arg.optUnwrap())));
            }
            case Expr.Field f -> {
                var erb = new Erb(expr.loc());
                var base = erb.mustEr(exprToArtifact(xx, f.base()));
                var key = erb.mustEr(exprToArtifact(xx, f.key()));
                if (base.optIsNone() || key.optIsNone()) return erb.failed();
                return EResult.ok(
                        new ArtifactExpr(loc, new ArtifactExpr.Variant.Field(base.optUnwrap(), key.optUnwrap())));
            }
            case Expr.Loop lp -> {
                return switch (exprToArtifact(xx, lp.body())) {
                    case EResult.Ok<ArtifactExpr> ok ->
                        EResult.ok(new ArtifactExpr(loc, new ArtifactExpr.Variant.Loop(ok.value())));
                    case EResult.Failed<ArtifactExpr> fl -> fl.failedReerr();
                };
            }
            case Expr.Graft.Pending p -> {
                return switch (exprToArtifact(xx, p.expr())) {
                    case EResult.Ok<ArtifactExpr> ok ->
                        EResult.ok(new ArtifactExpr(loc, new ArtifactExpr.Variant.Graft(ok.value())));
                    case EResult.Failed<ArtifactExpr> fl -> fl.failedReerr();
                };
            }
            case Expr.Graft.Evaluated ev -> {
                return EResult.err(
                        expr.loc(),
                        "ExprArtifacts.exprToArtifact: cannot serialize Graft after it has been evaluated by"
                                + " stage processing");
            }
            case Expr.If i -> {
                var erb = new Erb(expr.loc());
                var conds = new TList<ArtifactExpr.CondBranch>(i.conditions().size());
                for (var b : i.conditions()) {
                    var c = erb.mustEr(exprToArtifact(xx, b.condition()));
                    var bo = erb.mustEr(exprToArtifact(xx, b.body()));
                    if (c.optIsNone() || bo.optIsNone()) continue;
                    conds.add(new ArtifactExpr.CondBranch(c.optUnwrap(), bo.optUnwrap()));
                }
                Opt<ArtifactExpr> else_ = Opt.none();
                if (i.else_().optIsSome())
                    else_ = erb.mustEr(exprToArtifact(xx, i.else_().optUnwrap()));
                if (!erb.errors().isEmpty()) return erb.failed();
                return EResult.ok(new ArtifactExpr(loc, new ArtifactExpr.Variant.If(conds, else_)));
            }
            case Expr.Labeled lb -> {
                return switch (exprToArtifact(xx, lb.inner())) {
                    case EResult.Ok<ArtifactExpr> ok ->
                        EResult.ok(new ArtifactExpr(
                                loc, new ArtifactExpr.Variant.Labeled(lb.label(), ok.value(), lb.returnStop())));
                    case EResult.Failed<ArtifactExpr> fl -> fl.failedReerr();
                };
            }
            case Expr.Return rt -> {
                if (rt.value().optIsNone())
                    return EResult.ok(new ArtifactExpr(loc, new ArtifactExpr.Variant.Return(rt.label(), Opt.none())));
                return switch (exprToArtifact(xx, rt.value().optUnwrap())) {
                    case EResult.Ok<ArtifactExpr> ok ->
                        EResult.ok(new ArtifactExpr(
                                loc, new ArtifactExpr.Variant.Return(rt.label(), Opt.some(ok.value()))));
                    case EResult.Failed<ArtifactExpr> fl -> fl.failedReerr();
                };
            }
            case Expr.Lowered l -> {
                var value = l.value().loweredValueValue();
                return switch (Exporters.exportValue(xx, expr.loc(), value)) {
                    case EResult.Ok<Artifact> ok ->
                        EResult.ok(new ArtifactExpr(loc, new ArtifactExpr.Variant.Lowered(ok.value())));
                    case EResult.Failed<Artifact> fl -> fl.failedReerr();
                };
            }
            case Expr.Lower lo -> {
                return switch (exprToArtifact(xx, lo.expr())) {
                    case EResult.Ok<ArtifactExpr> ok ->
                        EResult.ok(new ArtifactExpr(loc, new ArtifactExpr.Variant.Lower(ok.value())));
                    case EResult.Failed<ArtifactExpr> fl -> fl.failedReerr();
                };
            }
            case Expr.Match m -> {
                var erb = new Erb(expr.loc());
                var base = erb.mustEr(exprToArtifact(xx, m.base()));
                var cases = new TList<ArtifactExpr.MatchBranchA>(m.cases().size());
                for (var c : m.cases()) {
                    var cond = erb.mustEr(exprToArtifact(xx, c.condition()));
                    var body = erb.mustEr(exprToArtifact(xx, c.body()));
                    if (cond.optIsNone() || body.optIsNone()) continue;
                    cases.add(new ArtifactExpr.MatchBranchA(cond.optUnwrap(), body.optUnwrap()));
                }
                var elementKey = erb.mustEr(exprToArtifact(xx, m.elementKey()));
                Opt<ArtifactExpr> fallback = Opt.none();
                if (m.fallback().optIsSome())
                    fallback = erb.mustEr(exprToArtifact(xx, m.fallback().optUnwrap()));
                if (!erb.errors().isEmpty() || base.optIsNone() || elementKey.optIsNone()) return erb.failed();
                return EResult.ok(new ArtifactExpr(
                        loc,
                        new ArtifactExpr.Variant.Match(base.optUnwrap(), cases, elementKey.optUnwrap(), fallback)));
            }
            case Expr.OperatorBinary oa -> {
                var erb = new Erb(expr.loc());
                var base = erb.mustEr(exprToArtifact(xx, oa.base()));
                var reference = erb.mustEr(exprToArtifact(xx, oa.reference()));
                if (base.optIsNone() || reference.optIsNone()) return erb.failed();
                return EResult.ok(new ArtifactExpr(
                        loc,
                        new ArtifactExpr.Variant.OperatorBinary(oa.op(), base.optUnwrap(), reference.optUnwrap())));
            }
            case Expr.OperatorUnary ou -> {
                return switch (exprToArtifact(xx, ou.base())) {
                    case EResult.Ok<ArtifactExpr> ok ->
                        EResult.ok(new ArtifactExpr(loc, new ArtifactExpr.Variant.OperatorUnary(ou.op(), ok.value())));
                    case EResult.Failed<ArtifactExpr> fl -> fl.failedReerr();
                };
            }
            case Expr.Record r -> {
                var erb = new Erb(expr.loc());
                var entries = new TList<ArtifactExpr.RecordEntryA>(r.entries().size());
                for (var e : r.entries()) {
                    var k = erb.mustEr(exprToArtifact(xx, e.key()));
                    var val = erb.mustEr(exprToArtifact(xx, e.value()));
                    if (k.optIsNone() || val.optIsNone()) continue;
                    entries.add(new ArtifactExpr.RecordEntryA(k.optUnwrap(), val.optUnwrap()));
                }
                if (!erb.errors().isEmpty()) return erb.failed();
                return EResult.ok(new ArtifactExpr(loc, new ArtifactExpr.Variant.Record(entries)));
            }
            case Expr.ScopeUse su -> {
                return switch (exprToArtifact(xx, su.key())) {
                    case EResult.Ok<ArtifactExpr> ok ->
                        EResult.ok(new ArtifactExpr(loc, new ArtifactExpr.Variant.ScopeUse(ok.value())));
                    case EResult.Failed<ArtifactExpr> fl -> fl.failedReerr();
                };
            }
            case Expr.Seq s -> {
                var erb = new Erb(expr.loc());
                var exprs = new TList<ArtifactExpr>(s.exprs().size());
                for (var e : s.exprs()) {
                    var r = erb.mustEr(exprToArtifact(xx, e));
                    if (r.optIsNone()) continue;
                    exprs.add(r.optUnwrap());
                }
                if (!erb.errors().isEmpty()) return erb.failed();
                return EResult.ok(new ArtifactExpr(loc, new ArtifactExpr.Variant.Seq(exprs, s.returnStop())));
            }
            case Expr.Set se -> {
                var erb = new Erb(expr.loc());
                var base = erb.mustEr(exprToArtifact(xx, se.base()));
                var value = erb.mustEr(exprToArtifact(xx, se.value()));
                if (base.optIsNone() || value.optIsNone()) return erb.failed();
                return EResult.ok(
                        new ArtifactExpr(loc, new ArtifactExpr.Variant.Set(base.optUnwrap(), value.optUnwrap())));
            }
            case Expr.Stage st -> {
                return switch (exprToArtifact(xx, st.expr())) {
                    case EResult.Ok<ArtifactExpr> ok ->
                        EResult.ok(new ArtifactExpr(loc, new ArtifactExpr.Variant.Stage(ok.value())));
                    case EResult.Failed<ArtifactExpr> fl -> fl.failedReerr();
                };
            }
            case Expr.Import im -> {
                return switch (exprToArtifact(xx, im.arg())) {
                    case EResult.Ok<ArtifactExpr> ok ->
                        EResult.ok(new ArtifactExpr(loc, new ArtifactExpr.Variant.Import(ok.value())));
                    case EResult.Failed<ArtifactExpr> fl -> fl.failedReerr();
                };
            }
            case Expr.ImportOverride o -> {
                return switch (exprToArtifact(xx, o.body())) {
                    case EResult.Ok<ArtifactExpr> ok ->
                        EResult.ok(new ArtifactExpr(loc, new ArtifactExpr.Variant.ImportOverride(ok.value())));
                    case EResult.Failed<ArtifactExpr> fl -> fl.failedReerr();
                };
            }
            case Expr.Try t -> {
                var erb = new Erb(expr.loc());
                var body = erb.mustEr(exprToArtifact(xx, t.body()));
                Opt<ArtifactExpr.TryCatchA> catchClause = Opt.none();
                if (t.catchClause().optIsSome()) {
                    var c = t.catchClause().optUnwrap();
                    var name = erb.mustEr(exprToArtifact(xx, c.bindingName()));
                    var ex = erb.mustEr(exprToArtifact(xx, c.exceptionType()));
                    var b = erb.mustEr(exprToArtifact(xx, c.body()));
                    if (name.optIsSome() && ex.optIsSome() && b.optIsSome())
                        catchClause =
                                Opt.some(new ArtifactExpr.TryCatchA(name.optUnwrap(), ex.optUnwrap(), b.optUnwrap()));
                }
                Opt<ArtifactExpr> finallyBlock = Opt.none();
                if (t.finallyBlock().optIsSome())
                    finallyBlock =
                            erb.mustEr(exprToArtifact(xx, t.finallyBlock().optUnwrap()));
                if (!erb.errors().isEmpty() || body.optIsNone()) return erb.failed();
                return EResult.ok(new ArtifactExpr(
                        loc, new ArtifactExpr.Variant.Try(body.optUnwrap(), catchClause, finallyBlock)));
            }
            case Expr.Tuple tu -> {
                var erb = new Erb(expr.loc());
                var elements = new TList<ArtifactExpr>(tu.elements().size());
                for (var e : tu.elements()) {
                    var r = erb.mustEr(exprToArtifact(xx, e));
                    if (r.optIsNone()) continue;
                    elements.add(r.optUnwrap());
                }
                if (!erb.errors().isEmpty()) return erb.failed();
                return EResult.ok(new ArtifactExpr(loc, new ArtifactExpr.Variant.Tuple(elements)));
            }
        }
    }
}
