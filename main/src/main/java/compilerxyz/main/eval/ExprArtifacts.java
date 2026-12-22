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
            case ArtifactExpr.Variant.As variant -> {
                var erb = new Erb(loc);
                var base = erb.mustEr(exprFromArtifact(xx, variant.base()));
                var target = erb.mustEr(exprFromArtifact(xx, variant.target()));
                if (base.optIsNone() || target.optIsNone()) return erb.failed();
                return EResult.ok(new Expr(loc, new Expr.As(base.optUnwrap(), target.optUnwrap())));
            }
            case ArtifactExpr.Variant.Bind variant -> {
                var erb = new Erb(loc);
                var base = erb.mustEr(exprFromArtifact(xx, variant.base()));
                var value = erb.mustEr(exprFromArtifact(xx, variant.value()));
                if (base.optIsNone() || value.optIsNone()) return erb.failed();
                return EResult.ok(new Expr(loc, new Expr.Bind(base.optUnwrap(), value.optUnwrap())));
            }
            case ArtifactExpr.Variant.Call variant -> {
                var erb = new Erb(loc);
                var func = erb.mustEr(exprFromArtifact(xx, variant.func()));
                var arg = erb.mustEr(exprFromArtifact(xx, variant.arg()));
                if (func.optIsNone() || arg.optIsNone()) return erb.failed();
                return EResult.ok(new Expr(loc, new Expr.Call(func.optUnwrap(), arg.optUnwrap())));
            }
            case ArtifactExpr.Variant.Pipe variant -> {
                var erb = new Erb(loc);
                var self = erb.mustEr(exprFromArtifact(xx, variant.self()));
                var func = erb.mustEr(exprFromArtifact(xx, variant.func()));
                var arg = erb.mustEr(exprFromArtifact(xx, variant.arg()));
                if (self.optIsNone() || func.optIsNone() || arg.optIsNone()) return erb.failed();
                return EResult.ok(new Expr(loc, new Expr.Pipe(self.optUnwrap(), func.optUnwrap(), arg.optUnwrap())));
            }
            case ArtifactExpr.Variant.Field variant -> {
                var erb = new Erb(loc);
                var base = erb.mustEr(exprFromArtifact(xx, variant.base()));
                var key = erb.mustEr(exprFromArtifact(xx, variant.key()));
                if (base.optIsNone() || key.optIsNone()) return erb.failed();
                return EResult.ok(new Expr(loc, new Expr.Field(base.optUnwrap(), key.optUnwrap())));
            }
            case ArtifactExpr.Variant.Loop variant -> {
                return switch (exprFromArtifact(xx, variant.body())) {
                    case EResult.Ok<Expr> result -> EResult.ok(new Expr(loc, new Expr.Loop(result.value())));
                    case EResult.Failed<Expr> result -> result.failedReerr();
                };
            }
            case ArtifactExpr.Variant.Graft variant -> {
                return switch (exprFromArtifact(xx, variant.expr())) {
                    case EResult.Ok<Expr> result -> EResult.ok(new Expr(loc, new Expr.Graft.Pending(result.value())));
                    case EResult.Failed<Expr> result -> result.failedReerr();
                };
            }
            case ArtifactExpr.Variant.If variant -> {
                var erb = new Erb(loc);
                var conds = new TList<Expr.ConditionBranch>(variant.conditions().size());
                for (var b : variant.conditions()) {
                    var c = erb.mustEr(exprFromArtifact(xx, b.condition()));
                    var bo = erb.mustEr(exprFromArtifact(xx, b.body()));
                    if (c.optIsNone() || bo.optIsNone()) continue;
                    conds.add(new Expr.ConditionBranch(c.optUnwrap(), bo.optUnwrap()));
                }
                Opt<Expr> else_ = Opt.none();
                if (variant.else_().optIsSome())
                    else_ = erb.mustEr(exprFromArtifact(xx, variant.else_().optUnwrap()));
                if (!erb.errors().isEmpty()) return erb.failed();
                return EResult.ok(new Expr(loc, new Expr.If(conds, else_)));
            }
            case ArtifactExpr.Variant.Labeled variant -> {
                return switch (exprFromArtifact(xx, variant.inner())) {
                    case EResult.Ok<Expr> result ->
                        EResult.ok(
                                new Expr(loc, new Expr.Labeled(variant.label(), result.value(), variant.returnStop())));
                    case EResult.Failed<Expr> result -> result.failedReerr();
                };
            }
            case ArtifactExpr.Variant.Return variant -> {
                if (variant.value().optIsNone())
                    return EResult.ok(new Expr(loc, new Expr.Return(variant.label(), Opt.none())));
                return switch (exprFromArtifact(xx, variant.value().optUnwrap())) {
                    case EResult.Ok<Expr> result ->
                        EResult.ok(new Expr(loc, new Expr.Return(variant.label(), Opt.some(result.value()))));
                    case EResult.Failed<Expr> result -> result.failedReerr();
                };
            }
            case ArtifactExpr.Variant.Lowered variant -> {
                return switch (ArtifactSupport.importArtifact(xx, loc, variant.value())) {
                    case EResult.Ok<Object> result ->
                        EResult.ok(new Expr(
                                loc,
                                new Expr.Lowered(
                                        new Expr.LoweredValue(MustCast.mustCast(Value.class, result.value())))));
                    case EResult.Failed<Object> result -> result.failedReerr();
                };
            }
            case ArtifactExpr.Variant.Lower variant -> {
                return switch (exprFromArtifact(xx, variant.expr())) {
                    case EResult.Ok<Expr> result -> EResult.ok(new Expr(loc, new Expr.Lower(result.value())));
                    case EResult.Failed<Expr> result -> result.failedReerr();
                };
            }
            case ArtifactExpr.Variant.Spliced variant -> {
                return switch (exprFromArtifact(xx, variant.expr())) {
                    case EResult.Ok<Expr> result -> EResult.ok(new Expr(loc, new Expr.Spliced(result.value())));
                    case EResult.Failed<Expr> result -> result.failedReerr();
                };
            }
            case ArtifactExpr.Variant.Match variant -> {
                var erb = new Erb(loc);
                var base = erb.mustEr(exprFromArtifact(xx, variant.base()));
                var cases = new TList<Expr.MatchBranch>(variant.cases().size());
                for (var c : variant.cases()) {
                    var cond = erb.mustEr(exprFromArtifact(xx, c.condition()));
                    var body = erb.mustEr(exprFromArtifact(xx, c.body()));
                    if (cond.optIsNone() || body.optIsNone()) continue;
                    cases.add(new Expr.MatchBranch(cond.optUnwrap(), body.optUnwrap()));
                }
                var elementKey = erb.mustEr(exprFromArtifact(xx, variant.elementKey()));
                Opt<Expr> fallback = Opt.none();
                if (variant.fallback().optIsSome())
                    fallback =
                            erb.mustEr(exprFromArtifact(xx, variant.fallback().optUnwrap()));
                if (!erb.errors().isEmpty() || base.optIsNone() || elementKey.optIsNone()) return erb.failed();
                return EResult.ok(
                        new Expr(loc, new Expr.Match(base.optUnwrap(), cases, elementKey.optUnwrap(), fallback)));
            }
            case ArtifactExpr.Variant.OperatorBinary variant -> {
                var erb = new Erb(loc);
                var base = erb.mustEr(exprFromArtifact(xx, variant.base()));
                var reference = erb.mustEr(exprFromArtifact(xx, variant.reference()));
                if (base.optIsNone() || reference.optIsNone()) return erb.failed();
                return EResult.ok(
                        new Expr(loc, new Expr.OperatorBinary(variant.op(), base.optUnwrap(), reference.optUnwrap())));
            }
            case ArtifactExpr.Variant.OperatorUnary variant -> {
                return switch (exprFromArtifact(xx, variant.base())) {
                    case EResult.Ok<Expr> result ->
                        EResult.ok(new Expr(loc, new Expr.OperatorUnary(variant.op(), result.value())));
                    case EResult.Failed<Expr> result -> result.failedReerr();
                };
            }
            case ArtifactExpr.Variant.Record variant -> {
                var erb = new Erb(loc);
                var entries = new TList<Expr.RecordEntry>(variant.entries().size());
                for (var e : variant.entries()) {
                    var k = erb.mustEr(exprFromArtifact(xx, e.key()));
                    var val = erb.mustEr(exprFromArtifact(xx, e.value()));
                    if (k.optIsNone() || val.optIsNone()) continue;
                    entries.add(new Expr.RecordEntry(k.optUnwrap(), val.optUnwrap()));
                }
                if (!erb.errors().isEmpty()) return erb.failed();
                return EResult.ok(new Expr(loc, new Expr.Record(entries)));
            }
            case ArtifactExpr.Variant.ScopeUse variant -> {
                return switch (exprFromArtifact(xx, variant.key())) {
                    case EResult.Ok<Expr> result -> EResult.ok(new Expr(loc, new Expr.ScopeUse(result.value())));
                    case EResult.Failed<Expr> result -> result.failedReerr();
                };
            }
            case ArtifactExpr.Variant.Seq variant -> {
                var erb = new Erb(loc);
                var exprs = new TList<Expr>(variant.exprs().size());
                for (var e : variant.exprs()) {
                    var r = erb.mustEr(exprFromArtifact(xx, e));
                    if (r.optIsNone()) continue;
                    exprs.add(r.optUnwrap());
                }
                if (!erb.errors().isEmpty()) return erb.failed();
                return EResult.ok(new Expr(loc, new Expr.Seq(exprs, variant.returnStop())));
            }
            case ArtifactExpr.Variant.Set variant -> {
                var erb = new Erb(loc);
                var base = erb.mustEr(exprFromArtifact(xx, variant.base()));
                var value = erb.mustEr(exprFromArtifact(xx, variant.value()));
                if (base.optIsNone() || value.optIsNone()) return erb.failed();
                return EResult.ok(new Expr(loc, new Expr.Set(base.optUnwrap(), value.optUnwrap())));
            }
            case ArtifactExpr.Variant.Stage variant -> {
                return switch (exprFromArtifact(xx, variant.expr())) {
                    case EResult.Ok<Expr> result -> EResult.ok(new Expr(loc, new Expr.Stage(result.value())));
                    case EResult.Failed<Expr> result -> result.failedReerr();
                };
            }
            case ArtifactExpr.Variant.Import variant -> {
                return switch (exprFromArtifact(xx, variant.arg())) {
                    case EResult.Ok<Expr> result -> EResult.ok(new Expr(loc, new Expr.Import(result.value())));
                    case EResult.Failed<Expr> result -> result.failedReerr();
                };
            }
            case ArtifactExpr.Variant.ImportOverride variant -> {
                return switch (exprFromArtifact(xx, variant.body())) {
                    case EResult.Ok<Expr> result -> EResult.ok(new Expr(loc, new Expr.ImportOverride(result.value())));
                    case EResult.Failed<Expr> result -> result.failedReerr();
                };
            }
            case ArtifactExpr.Variant.RegisterMetadataSupplementer variant -> {
                var erb = new Erb(loc);
                var key = erb.mustEr(exprFromArtifact(xx, variant.key()));
                var body = erb.mustEr(exprFromArtifact(xx, variant.body()));
                if (key.optIsNone() || body.optIsNone()) return erb.failed();
                return EResult.ok(
                        new Expr(loc, new Expr.RegisterMetadataSupplementer(key.optUnwrap(), body.optUnwrap())));
            }
            case ArtifactExpr.Variant.Try variant -> {
                var erb = new Erb(loc);
                var body = erb.mustEr(exprFromArtifact(xx, variant.body()));
                Opt<Expr.TryCatch> catchClause = Opt.none();
                if (variant.catchClause().optIsSome()) {
                    var c = variant.catchClause().optUnwrap();
                    var name = erb.mustEr(exprFromArtifact(xx, c.bindingName()));
                    var ex = erb.mustEr(exprFromArtifact(xx, c.exceptionType()));
                    var b = erb.mustEr(exprFromArtifact(xx, c.body()));
                    if (name.optIsSome() && ex.optIsSome() && b.optIsSome())
                        catchClause = Opt.some(new Expr.TryCatch(name.optUnwrap(), ex.optUnwrap(), b.optUnwrap()));
                }
                Opt<Expr> finallyBlock = Opt.none();
                if (variant.finallyBlock().optIsSome())
                    finallyBlock = erb.mustEr(
                            exprFromArtifact(xx, variant.finallyBlock().optUnwrap()));
                if (!erb.errors().isEmpty() || body.optIsNone()) return erb.failed();
                return EResult.ok(new Expr(loc, new Expr.Try(body.optUnwrap(), catchClause, finallyBlock)));
            }
            case ArtifactExpr.Variant.Tuple variant -> {
                var erb = new Erb(loc);
                var elements = new TList<Expr>(variant.elements().size());
                for (var e : variant.elements()) {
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
            case Expr.As variant -> {
                var erb = new Erb(expr.loc());
                var base = erb.mustEr(exprToArtifact(xx, variant.base()));
                var target = erb.mustEr(exprToArtifact(xx, variant.target()));
                if (base.optIsNone() || target.optIsNone()) return erb.failed();
                return EResult.ok(
                        new ArtifactExpr(loc, new ArtifactExpr.Variant.As(base.optUnwrap(), target.optUnwrap())));
            }
            case Expr.Bind variant -> {
                var erb = new Erb(expr.loc());
                var base = erb.mustEr(exprToArtifact(xx, variant.base()));
                var value = erb.mustEr(exprToArtifact(xx, variant.value()));
                if (base.optIsNone() || value.optIsNone()) return erb.failed();
                return EResult.ok(
                        new ArtifactExpr(loc, new ArtifactExpr.Variant.Bind(base.optUnwrap(), value.optUnwrap())));
            }
            case Expr.Call variant -> {
                var erb = new Erb(expr.loc());
                var func = erb.mustEr(exprToArtifact(xx, variant.func()));
                var arg = erb.mustEr(exprToArtifact(xx, variant.arg()));
                if (func.optIsNone() || arg.optIsNone()) return erb.failed();
                return EResult.ok(
                        new ArtifactExpr(loc, new ArtifactExpr.Variant.Call(func.optUnwrap(), arg.optUnwrap())));
            }
            case Expr.Pipe variant -> {
                var erb = new Erb(expr.loc());
                var self = erb.mustEr(exprToArtifact(xx, variant.self()));
                var func = erb.mustEr(exprToArtifact(xx, variant.func()));
                var arg = erb.mustEr(exprToArtifact(xx, variant.arg()));
                if (self.optIsNone() || func.optIsNone() || arg.optIsNone()) return erb.failed();
                return EResult.ok(new ArtifactExpr(
                        loc, new ArtifactExpr.Variant.Pipe(self.optUnwrap(), func.optUnwrap(), arg.optUnwrap())));
            }
            case Expr.Field variant -> {
                var erb = new Erb(expr.loc());
                var base = erb.mustEr(exprToArtifact(xx, variant.base()));
                var key = erb.mustEr(exprToArtifact(xx, variant.key()));
                if (base.optIsNone() || key.optIsNone()) return erb.failed();
                return EResult.ok(
                        new ArtifactExpr(loc, new ArtifactExpr.Variant.Field(base.optUnwrap(), key.optUnwrap())));
            }
            case Expr.Loop variant -> {
                return switch (exprToArtifact(xx, variant.body())) {
                    case EResult.Ok<ArtifactExpr> result ->
                        EResult.ok(new ArtifactExpr(loc, new ArtifactExpr.Variant.Loop(result.value())));
                    case EResult.Failed<ArtifactExpr> result -> result.failedReerr();
                };
            }
            case Expr.Graft.Pending variant -> {
                return switch (exprToArtifact(xx, variant.expr())) {
                    case EResult.Ok<ArtifactExpr> result ->
                        EResult.ok(new ArtifactExpr(loc, new ArtifactExpr.Variant.Graft(result.value())));
                    case EResult.Failed<ArtifactExpr> result -> result.failedReerr();
                };
            }
            case Expr.Graft.Evaluated variant -> {
                return EResult.err(
                        expr.loc(),
                        "ExprArtifacts.exprToArtifact: cannot serialize Graft after it has been evaluated by"
                                + " stage processing");
            }
            case Expr.If variant -> {
                var erb = new Erb(expr.loc());
                var conds =
                        new TList<ArtifactExpr.CondBranch>(variant.conditions().size());
                for (var b : variant.conditions()) {
                    var c = erb.mustEr(exprToArtifact(xx, b.condition()));
                    var bo = erb.mustEr(exprToArtifact(xx, b.body()));
                    if (c.optIsNone() || bo.optIsNone()) continue;
                    conds.add(new ArtifactExpr.CondBranch(c.optUnwrap(), bo.optUnwrap()));
                }
                Opt<ArtifactExpr> else_ = Opt.none();
                if (variant.else_().optIsSome())
                    else_ = erb.mustEr(exprToArtifact(xx, variant.else_().optUnwrap()));
                if (!erb.errors().isEmpty()) return erb.failed();
                return EResult.ok(new ArtifactExpr(loc, new ArtifactExpr.Variant.If(conds, else_)));
            }
            case Expr.Labeled variant -> {
                return switch (exprToArtifact(xx, variant.inner())) {
                    case EResult.Ok<ArtifactExpr> result ->
                        EResult.ok(new ArtifactExpr(
                                loc,
                                new ArtifactExpr.Variant.Labeled(
                                        variant.label(), result.value(), variant.returnStop())));
                    case EResult.Failed<ArtifactExpr> result -> result.failedReerr();
                };
            }
            case Expr.Return variant -> {
                if (variant.value().optIsNone())
                    return EResult.ok(
                            new ArtifactExpr(loc, new ArtifactExpr.Variant.Return(variant.label(), Opt.none())));
                return switch (exprToArtifact(xx, variant.value().optUnwrap())) {
                    case EResult.Ok<ArtifactExpr> result ->
                        EResult.ok(new ArtifactExpr(
                                loc, new ArtifactExpr.Variant.Return(variant.label(), Opt.some(result.value()))));
                    case EResult.Failed<ArtifactExpr> result -> result.failedReerr();
                };
            }
            case Expr.Lowered variant -> {
                var value = variant.value().loweredValueValue();
                return switch (Exporters.exportValue(xx, expr.loc(), value)) {
                    case EResult.Ok<Artifact> result ->
                        EResult.ok(new ArtifactExpr(loc, new ArtifactExpr.Variant.Lowered(result.value())));
                    case EResult.Failed<Artifact> result -> result.failedReerr();
                };
            }
            case Expr.Lower variant -> {
                return switch (exprToArtifact(xx, variant.expr())) {
                    case EResult.Ok<ArtifactExpr> result ->
                        EResult.ok(new ArtifactExpr(loc, new ArtifactExpr.Variant.Lower(result.value())));
                    case EResult.Failed<ArtifactExpr> result -> result.failedReerr();
                };
            }
            case Expr.Spliced variant -> {
                return switch (exprToArtifact(xx, variant.expr())) {
                    case EResult.Ok<ArtifactExpr> result ->
                        EResult.ok(new ArtifactExpr(loc, new ArtifactExpr.Variant.Spliced(result.value())));
                    case EResult.Failed<ArtifactExpr> result -> result.failedReerr();
                };
            }
            case Expr.Match variant -> {
                var erb = new Erb(expr.loc());
                var base = erb.mustEr(exprToArtifact(xx, variant.base()));
                var cases = new TList<ArtifactExpr.MatchBranchA>(variant.cases().size());
                for (var c : variant.cases()) {
                    var cond = erb.mustEr(exprToArtifact(xx, c.condition()));
                    var body = erb.mustEr(exprToArtifact(xx, c.body()));
                    if (cond.optIsNone() || body.optIsNone()) continue;
                    cases.add(new ArtifactExpr.MatchBranchA(cond.optUnwrap(), body.optUnwrap()));
                }
                var elementKey = erb.mustEr(exprToArtifact(xx, variant.elementKey()));
                Opt<ArtifactExpr> fallback = Opt.none();
                if (variant.fallback().optIsSome())
                    fallback = erb.mustEr(exprToArtifact(xx, variant.fallback().optUnwrap()));
                if (!erb.errors().isEmpty() || base.optIsNone() || elementKey.optIsNone()) return erb.failed();
                return EResult.ok(new ArtifactExpr(
                        loc,
                        new ArtifactExpr.Variant.Match(base.optUnwrap(), cases, elementKey.optUnwrap(), fallback)));
            }
            case Expr.OperatorBinary variant -> {
                var erb = new Erb(expr.loc());
                var base = erb.mustEr(exprToArtifact(xx, variant.base()));
                var reference = erb.mustEr(exprToArtifact(xx, variant.reference()));
                if (base.optIsNone() || reference.optIsNone()) return erb.failed();
                return EResult.ok(new ArtifactExpr(
                        loc,
                        new ArtifactExpr.Variant.OperatorBinary(
                                variant.op(), base.optUnwrap(), reference.optUnwrap())));
            }
            case Expr.OperatorUnary variant -> {
                return switch (exprToArtifact(xx, variant.base())) {
                    case EResult.Ok<ArtifactExpr> result ->
                        EResult.ok(new ArtifactExpr(
                                loc, new ArtifactExpr.Variant.OperatorUnary(variant.op(), result.value())));
                    case EResult.Failed<ArtifactExpr> result -> result.failedReerr();
                };
            }
            case Expr.Record variant -> {
                var erb = new Erb(expr.loc());
                var entries =
                        new TList<ArtifactExpr.RecordEntryA>(variant.entries().size());
                for (var e : variant.entries()) {
                    var k = erb.mustEr(exprToArtifact(xx, e.key()));
                    var val = erb.mustEr(exprToArtifact(xx, e.value()));
                    if (k.optIsNone() || val.optIsNone()) continue;
                    entries.add(new ArtifactExpr.RecordEntryA(k.optUnwrap(), val.optUnwrap()));
                }
                if (!erb.errors().isEmpty()) return erb.failed();
                return EResult.ok(new ArtifactExpr(loc, new ArtifactExpr.Variant.Record(entries)));
            }
            case Expr.ScopeUse variant -> {
                return switch (exprToArtifact(xx, variant.key())) {
                    case EResult.Ok<ArtifactExpr> result ->
                        EResult.ok(new ArtifactExpr(loc, new ArtifactExpr.Variant.ScopeUse(result.value())));
                    case EResult.Failed<ArtifactExpr> result -> result.failedReerr();
                };
            }
            case Expr.Seq variant -> {
                var erb = new Erb(expr.loc());
                var exprs = new TList<ArtifactExpr>(variant.exprs().size());
                for (var e : variant.exprs()) {
                    var r = erb.mustEr(exprToArtifact(xx, e));
                    if (r.optIsNone()) continue;
                    exprs.add(r.optUnwrap());
                }
                if (!erb.errors().isEmpty()) return erb.failed();
                return EResult.ok(new ArtifactExpr(loc, new ArtifactExpr.Variant.Seq(exprs, variant.returnStop())));
            }
            case Expr.Set variant -> {
                var erb = new Erb(expr.loc());
                var base = erb.mustEr(exprToArtifact(xx, variant.base()));
                var value = erb.mustEr(exprToArtifact(xx, variant.value()));
                if (base.optIsNone() || value.optIsNone()) return erb.failed();
                return EResult.ok(
                        new ArtifactExpr(loc, new ArtifactExpr.Variant.Set(base.optUnwrap(), value.optUnwrap())));
            }
            case Expr.Stage variant -> {
                return switch (exprToArtifact(xx, variant.expr())) {
                    case EResult.Ok<ArtifactExpr> result ->
                        EResult.ok(new ArtifactExpr(loc, new ArtifactExpr.Variant.Stage(result.value())));
                    case EResult.Failed<ArtifactExpr> result -> result.failedReerr();
                };
            }
            case Expr.Import variant -> {
                return switch (exprToArtifact(xx, variant.arg())) {
                    case EResult.Ok<ArtifactExpr> result ->
                        EResult.ok(new ArtifactExpr(loc, new ArtifactExpr.Variant.Import(result.value())));
                    case EResult.Failed<ArtifactExpr> result -> result.failedReerr();
                };
            }
            case Expr.ImportOverride variant -> {
                return switch (exprToArtifact(xx, variant.body())) {
                    case EResult.Ok<ArtifactExpr> result ->
                        EResult.ok(new ArtifactExpr(loc, new ArtifactExpr.Variant.ImportOverride(result.value())));
                    case EResult.Failed<ArtifactExpr> result -> result.failedReerr();
                };
            }
            case Expr.RegisterMetadataSupplementer variant -> {
                var erb = new Erb(expr.loc());
                var key = erb.mustEr(exprToArtifact(xx, variant.key()));
                var body = erb.mustEr(exprToArtifact(xx, variant.body()));
                if (key.optIsNone() || body.optIsNone()) return erb.failed();
                return EResult.ok(new ArtifactExpr(
                        loc, new ArtifactExpr.Variant.RegisterMetadataSupplementer(key.optUnwrap(), body.optUnwrap())));
            }
            case Expr.Try variant -> {
                var erb = new Erb(expr.loc());
                var body = erb.mustEr(exprToArtifact(xx, variant.body()));
                Opt<ArtifactExpr.TryCatchA> catchClause = Opt.none();
                if (variant.catchClause().optIsSome()) {
                    var c = variant.catchClause().optUnwrap();
                    var name = erb.mustEr(exprToArtifact(xx, c.bindingName()));
                    var ex = erb.mustEr(exprToArtifact(xx, c.exceptionType()));
                    var b = erb.mustEr(exprToArtifact(xx, c.body()));
                    if (name.optIsSome() && ex.optIsSome() && b.optIsSome())
                        catchClause =
                                Opt.some(new ArtifactExpr.TryCatchA(name.optUnwrap(), ex.optUnwrap(), b.optUnwrap()));
                }
                Opt<ArtifactExpr> finallyBlock = Opt.none();
                if (variant.finallyBlock().optIsSome())
                    finallyBlock =
                            erb.mustEr(exprToArtifact(xx, variant.finallyBlock().optUnwrap()));
                if (!erb.errors().isEmpty() || body.optIsNone()) return erb.failed();
                return EResult.ok(new ArtifactExpr(
                        loc, new ArtifactExpr.Variant.Try(body.optUnwrap(), catchClause, finallyBlock)));
            }
            case Expr.Tuple variant -> {
                var erb = new Erb(expr.loc());
                var elements = new TList<ArtifactExpr>(variant.elements().size());
                for (var e : variant.elements()) {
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
