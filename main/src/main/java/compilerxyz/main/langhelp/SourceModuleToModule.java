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
                    case SourceExpr.Literal sourceExprVariant ->
                        new Expr.Lowered(
                                switch (sourceExprVariant.value()) {
                                    case SourceLiteral.Str sourceLiteral ->
                                        new Expr.LoweredValue(
                                                new ValueObjectConst(new TypeStringConst(), sourceLiteral.value()));
                                    case SourceLiteral.Number sourceLiteral ->
                                        new Expr.LoweredValue(
                                                new ValueObjectConst(new TypeDoubleConst(), sourceLiteral.value()));
                                    case SourceLiteral.Bool sourceLiteral ->
                                        new Expr.LoweredValue(
                                                new ValueObjectConst(new TypeBoolConst(), sourceLiteral.value()));
                                });
                    case SourceExpr.ScopeUse sourceExprVariant ->
                        new Expr.ScopeUse(sourceExprToExpr(sourceId, sourceExprVariant.key()));
                    case SourceExpr.Call sourceExprVariant ->
                        new Expr.Call(
                                sourceExprToExpr(sourceId, sourceExprVariant.func()),
                                sourceExprToExpr(sourceId, sourceExprVariant.arg()));
                    case SourceExpr.Pipe sourceExprVariant ->
                        new Expr.Pipe(
                                sourceExprToExpr(sourceId, sourceExprVariant.self()),
                                sourceExprToExpr(sourceId, sourceExprVariant.func()),
                                sourceExprToExpr(sourceId, sourceExprVariant.arg()));
                    case SourceExpr.Set sourceExprVariant ->
                        new Expr.Set(
                                sourceExprToExpr(sourceId, sourceExprVariant.base()),
                                sourceExprToExpr(sourceId, sourceExprVariant.value()));
                    case SourceExpr.Field sourceExprVariant ->
                        new Expr.Field(
                                sourceExprToExpr(sourceId, sourceExprVariant.base()),
                                sourceExprToExpr(sourceId, sourceExprVariant.key()));
                    case SourceExpr.Seq sourceExprVariant -> {
                        var exprs = new TList<Expr>(sourceExprVariant.exprs().size());
                        for (var sub : sourceExprVariant.exprs()) exprs.add(sourceExprToExpr(sourceId, sub));
                        yield new Expr.Seq(exprs, true);
                    }
                    case SourceExpr.Bind sourceExprVariant ->
                        new Expr.Bind(
                                sourceExprToExpr(sourceId, sourceExprVariant.name()),
                                sourceExprToExpr(sourceId, sourceExprVariant.value()));
                    case SourceExpr.Stage sourceExprVariant ->
                        new Expr.Stage(sourceExprToExpr(sourceId, sourceExprVariant.expr()));
                    case SourceExpr.Import sourceExprVariant ->
                        new Expr.Import(sourceExprToExpr(sourceId, sourceExprVariant.arg()));
                    case SourceExpr.ImportOverride sourceExprVariant ->
                        new Expr.ImportOverride(sourceExprToExpr(sourceId, sourceExprVariant.body()));
                    case SourceExpr.Lower sourceExprVariant ->
                        new Expr.Lower(sourceExprToExpr(sourceId, sourceExprVariant.expr()));
                    case SourceExpr.Graft sourceExprVariant ->
                        new Expr.Graft.Pending(sourceExprToExpr(sourceId, sourceExprVariant.expr()));
                    case SourceExpr.Tuple sourceExprVariant -> {
                        var elements = new TList<Expr>(sourceExprVariant.exprs().size());
                        for (var sub : sourceExprVariant.exprs()) elements.add(sourceExprToExpr(sourceId, sub));
                        yield new Expr.Tuple(elements);
                    }
                    case SourceExpr.Record sourceExprVariant -> {
                        var entries = new TList<Expr.RecordEntry>(
                                sourceExprVariant.entries().size());
                        for (var entry : sourceExprVariant.entries()) {
                            entries.add(new Expr.RecordEntry(
                                    sourceExprToExpr(sourceId, entry.key()),
                                    sourceExprToExpr(sourceId, entry.value())));
                        }
                        yield new Expr.Record(entries);
                    }
                    case SourceExpr.If sourceExprVariant -> {
                        var branches = new TList<Expr.ConditionBranch>(
                                sourceExprVariant.conditions().size());
                        for (var branch : sourceExprVariant.conditions()) {
                            branches.add(new Expr.ConditionBranch(
                                    sourceExprToExpr(sourceId, branch.condition()),
                                    sourceExprToExpr(sourceId, branch.body())));
                        }
                        yield new Expr.If(branches, mapOpt(sourceId, sourceExprVariant.fallback()));
                    }
                    case SourceExpr.OperatorBinary sourceExprVariant ->
                        new Expr.OperatorBinary(
                                sourceExprVariant.op(),
                                sourceExprToExpr(sourceId, sourceExprVariant.base()),
                                sourceExprToExpr(sourceId, sourceExprVariant.reference()));
                    case SourceExpr.OperatorUnary sourceExprVariant ->
                        new Expr.OperatorUnary(
                                sourceExprVariant.op(), sourceExprToExpr(sourceId, sourceExprVariant.base()));
                    case SourceExpr.Loop sourceExprVariant ->
                        new Expr.Loop(sourceExprToExpr(sourceId, sourceExprVariant.body()));
                    case SourceExpr.Foreach sourceExprVariant -> {
                        var base = sourceExprToExpr(sourceId, sourceExprVariant.base());
                        var elementKey = sourceExprToExpr(sourceId, sourceExprVariant.elementKey());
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
                                                TList.of(
                                                        guard,
                                                        element,
                                                        sourceExprToExpr(sourceId, sourceExprVariant.body())),
                                                false))));
                        var iteratorBind =
                                new Expr(base.loc(), new Expr.Bind(iteratorKey, methodCall(base.loc(), base, "iter")));
                        yield new Expr.Labeled(
                                label, new Expr(loc, new Expr.Seq(TList.of(iteratorBind, loop), false)), false);
                    }
                    case SourceExpr.Match sourceExprVariant -> {
                        var cases = new TList<Expr.MatchBranch>(
                                sourceExprVariant.cases().size());
                        for (var c : sourceExprVariant.cases()) {
                            cases.add(new Expr.MatchBranch(
                                    sourceExprToExpr(sourceId, c.condition()), sourceExprToExpr(sourceId, c.body())));
                        }
                        yield new Expr.Match(
                                sourceExprToExpr(sourceId, sourceExprVariant.base()),
                                cases,
                                sourceExprToExpr(sourceId, sourceExprVariant.elementKey()),
                                mapOpt(sourceId, sourceExprVariant.fallback()));
                    }
                    case SourceExpr.As sourceExprVariant ->
                        new Expr.As(
                                sourceExprToExpr(sourceId, sourceExprVariant.base()),
                                sourceExprToExpr(sourceId, sourceExprVariant.target()));
                    case SourceExpr.Labeled sourceExprVariant ->
                        new Expr.Labeled(
                                sourceExprVariant.label(), sourceExprToExpr(sourceId, sourceExprVariant.inner()), true);
                    case SourceExpr.Return sourceExprVariant ->
                        new Expr.Return(sourceExprVariant.label(), mapOpt(sourceId, sourceExprVariant.value()));
                    case SourceExpr.Try sourceExprVariant -> {
                        var catchPort = sourceExprVariant
                                .catchClause()
                                .optMap(c -> new Expr.TryCatch(
                                        sourceExprToExpr(sourceId, c.bindingName()),
                                        sourceExprToExpr(sourceId, c.exceptionType()),
                                        sourceExprToExpr(sourceId, c.body())));
                        yield new Expr.Try(
                                sourceExprToExpr(sourceId, sourceExprVariant.body()),
                                catchPort,
                                mapOpt(sourceId, sourceExprVariant.finallyBlock()));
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
