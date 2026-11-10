package compilerxyz.main.langhelp;

import compilerxyz.main.eval.Expr;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.SourceId;
import compilerxyz.main.eval.value.bool.TypeBoolConst;
import compilerxyz.main.eval.value.double_.TypeDoubleConst;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.eval.value.string.TypeStringConst;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceLiteral;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.main.syntax.UnaryOperator;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;

public final class SourceModuleToModule {
    private SourceModuleToModule() {}

    public static Expr.Module sourceModuleToModule(SourceId sourceId, SourceModule module) {
        return switch (module) {
            case SourceModule.V1 v1 -> {
                var exprs = new TList<Expr>(v1.exprs().size());
                for (var sub : v1.exprs()) exprs.add(sourceExprToExpr(sourceId, sub));
                yield new Expr.Module.V1(sourceId, exprs);
            }
        };
    }

    private static Expr sourceExprToExpr(SourceId sourceId, SourceExpr e) {
        var loc = QExprId.root(sourceId, Opt.some(e.id().value()));
        var variant =
                switch (e.variant()) {
                    case SourceExpr.Literal lit ->
                        new Expr.Lowered(
                                switch (lit.value()) {
                                    case SourceLiteral.Str s ->
                                        new Expr.LoweredValue(new ValueObjectConst(new TypeStringConst(), s.value()));
                                    case SourceLiteral.Number n ->
                                        new Expr.LoweredValue(new ValueObjectConst(new TypeDoubleConst(), n.value()));
                                    case SourceLiteral.Bool b ->
                                        new Expr.LoweredValue(new ValueObjectConst(new TypeBoolConst(), b.value()));
                                });
                    case SourceExpr.ScopeUse u -> new Expr.ScopeUse(sourceExprToExpr(sourceId, u.key()));
                    case SourceExpr.Call c ->
                        new Expr.Call(sourceExprToExpr(sourceId, c.func()), sourceExprToExpr(sourceId, c.arg()));
                    case SourceExpr.Pipe p ->
                        new Expr.Pipe(
                                sourceExprToExpr(sourceId, p.self()),
                                sourceExprToExpr(sourceId, p.func()),
                                sourceExprToExpr(sourceId, p.arg()));
                    case SourceExpr.Set s ->
                        new Expr.Set(sourceExprToExpr(sourceId, s.base()), sourceExprToExpr(sourceId, s.value()));
                    case SourceExpr.Field f ->
                        new Expr.Field(sourceExprToExpr(sourceId, f.base()), sourceExprToExpr(sourceId, f.key()));
                    case SourceExpr.Seq s -> {
                        var exprs = new TList<Expr>(s.exprs().size());
                        for (var sub : s.exprs()) exprs.add(sourceExprToExpr(sourceId, sub));
                        yield new Expr.Seq(exprs, true);
                    }
                    case SourceExpr.Bind b ->
                        new Expr.Bind(sourceExprToExpr(sourceId, b.name()), sourceExprToExpr(sourceId, b.value()));
                    case SourceExpr.Stage s -> new Expr.Stage(sourceExprToExpr(sourceId, s.expr()));
                    case SourceExpr.Import i -> new Expr.Import(sourceExprToExpr(sourceId, i.arg()));
                    case SourceExpr.ImportOverride o -> new Expr.ImportOverride(sourceExprToExpr(sourceId, o.body()));
                    case SourceExpr.Lower l -> new Expr.Lower(sourceExprToExpr(sourceId, l.expr()));
                    case SourceExpr.Graft g -> new Expr.Graft.Pending(sourceExprToExpr(sourceId, g.expr()));
                    case SourceExpr.Tuple t -> {
                        var elements = new TList<Expr>(t.exprs().size());
                        for (var sub : t.exprs()) elements.add(sourceExprToExpr(sourceId, sub));
                        yield new Expr.Tuple(elements);
                    }
                    case SourceExpr.Record r -> {
                        var entries = new TList<Expr.RecordEntry>(r.entries().size());
                        for (var entry : r.entries()) {
                            entries.add(new Expr.RecordEntry(
                                    sourceExprToExpr(sourceId, entry.key()),
                                    sourceExprToExpr(sourceId, entry.value())));
                        }
                        yield new Expr.Record(entries);
                    }
                    case SourceExpr.If i -> {
                        var branches =
                                new TList<Expr.ConditionBranch>(i.conditions().size());
                        for (var branch : i.conditions()) {
                            branches.add(new Expr.ConditionBranch(
                                    sourceExprToExpr(sourceId, branch.condition()),
                                    sourceExprToExpr(sourceId, branch.body())));
                        }
                        yield new Expr.If(branches, mapOpt(sourceId, i.fallback()));
                    }
                    case SourceExpr.OperatorBinary op ->
                        new Expr.OperatorBinary(
                                op.op(),
                                sourceExprToExpr(sourceId, op.base()),
                                sourceExprToExpr(sourceId, op.reference()));
                    case SourceExpr.OperatorUnary op ->
                        new Expr.OperatorUnary(op.op(), sourceExprToExpr(sourceId, op.base()));
                    case SourceExpr.Loop lp -> new Expr.Loop(sourceExprToExpr(sourceId, lp.body()));
                    case SourceExpr.Foreach f -> {
                        var base = sourceExprToExpr(sourceId, f.base());
                        var elementKey = sourceExprToExpr(sourceId, f.elementKey());
                        var label = "foreach." + e.id().value();
                        var iteratorKey = strLit(base.loc(), "foreach.it." + e.id().value());
                        var iterator = new Expr(base.loc(), new Expr.ScopeUse(iteratorKey));
                        var leave = new Expr(loc, new Expr.Return(Opt.some(label), Opt.<Expr>none()));
                        var guard = new Expr(
                                loc,
                                new Expr.If(
                                        TList.of(new Expr.ConditionBranch(
                                                new Expr(
                                                        loc,
                                                        new Expr.OperatorUnary(
                                                                UnaryOperator.BITNOT,
                                                                methodCall(loc, iterator, "step"))),
                                                leave)),
                                        Opt.<Expr>none()));
                        var element = new Expr(
                                elementKey.loc(),
                                new Expr.Bind(elementKey, methodCall(elementKey.loc(), iterator, "get")));
                        var loop = new Expr(
                                loc,
                                new Expr.Loop(new Expr(
                                        loc,
                                        new Expr.Seq(
                                                TList.of(guard, element, sourceExprToExpr(sourceId, f.body())),
                                                false))));
                        var iteratorBind =
                                new Expr(base.loc(), new Expr.Bind(iteratorKey, methodCall(base.loc(), base, "iter")));
                        yield new Expr.Labeled(
                                label, new Expr(loc, new Expr.Seq(TList.of(iteratorBind, loop), false)), false);
                    }
                    case SourceExpr.Match m -> {
                        var cases = new TList<Expr.MatchBranch>(m.cases().size());
                        for (var c : m.cases()) {
                            cases.add(new Expr.MatchBranch(
                                    sourceExprToExpr(sourceId, c.condition()), sourceExprToExpr(sourceId, c.body())));
                        }
                        yield new Expr.Match(
                                sourceExprToExpr(sourceId, m.base()),
                                cases,
                                sourceExprToExpr(sourceId, m.elementKey()),
                                mapOpt(sourceId, m.fallback()));
                    }
                    case SourceExpr.As a ->
                        new Expr.As(sourceExprToExpr(sourceId, a.base()), sourceExprToExpr(sourceId, a.target()));
                    case SourceExpr.Labeled lb ->
                        new Expr.Labeled(lb.label(), sourceExprToExpr(sourceId, lb.inner()), true);
                    case SourceExpr.Return r -> new Expr.Return(r.label(), mapOpt(sourceId, r.value()));
                    case SourceExpr.Try t -> {
                        var catchPort = t.catchClause()
                                .optMap(c -> new Expr.TryCatch(
                                        sourceExprToExpr(sourceId, c.bindingName()),
                                        sourceExprToExpr(sourceId, c.exceptionType()),
                                        sourceExprToExpr(sourceId, c.body())));
                        yield new Expr.Try(
                                sourceExprToExpr(sourceId, t.body()), catchPort, mapOpt(sourceId, t.finallyBlock()));
                    }
                };
        return new Expr(loc, variant);
    }

    private static Opt<Expr> mapOpt(SourceId sourceId, Opt<SourceExpr> opt) {
        return opt.optMap(e -> sourceExprToExpr(sourceId, e));
    }

    private static Expr strLit(QExprId loc, String value) {
        return new Expr(
                loc, new Expr.Lowered(new Expr.LoweredValue(new ValueObjectConst(new TypeStringConst(), value))));
    }

    private static Expr methodCall(QExprId loc, Expr receiver, String method) {
        return new Expr(
                loc,
                new Expr.Call(
                        new Expr(loc, new Expr.Field(receiver, strLit(loc, method))),
                        new Expr(loc, new Expr.Tuple(TList.of()))));
    }
}
