package compilerxyz.main.eval.dynamic;

import static compilerxyz.prelude.util.MustCast.mustCast;

import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.EvalContext;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.Expr;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.eval.aspect.AspectLiftLookup;
import compilerxyz.main.eval.expr.StagedExprCell;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.eval.value.eresult.TypeEResultDynamic;
import compilerxyz.main.eval.value.map.TypeMapDynamic;
import compilerxyz.main.gen.AspectLift;
import compilerxyz.main.gen.GenAspectDynamicBoxed;
import compilerxyz.main.gen.GenLists;
import compilerxyz.main.gen.GenOptions;
import compilerxyz.main.gen.GenTrivialIdentityAspects;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.annotations.BuiltinPath;
import compilerxyz.prelude.annotations.CodegenDescriptor;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;
import java.util.Iterator;

public final class DynRuntime {
    private DynRuntime() {}

    @CodegenDescriptor
    public static Type listType(ExprContext xx, Type elementType) {
        return GenLists.listDynamic(xx, TypeForms.dynamicForm(xx, elementType));
    }

    @CodegenDescriptor
    public static Type optionType(ExprContext xx, Type elementType) {
        return GenOptions.optionDynamic(xx, TypeForms.dynamicForm(xx, elementType));
    }

    @CodegenDescriptor
    public static Type eresultType(ExprContext xx, Type elementType) {
        if (GenAspectDynamicBoxed.getMaybe(xx, elementType).optIsSome()) {
            throw new DynPanic("eresult element type cannot be the unboxed primitive " + elementType.typeDesc()
                    + "; use its boxed type (e.g. types.int_box)");
        }
        return new TypeEResultDynamic<>(TypeForms.dynamicForm(xx, elementType));
    }

    @CodegenDescriptor
    public static Type mapType(ExprContext xx, Type keyType, Type valueType) {
        for (var check : new Type[] {keyType, valueType}) {
            if (GenAspectDynamicBoxed.getMaybe(xx, check).optIsSome()) {
                throw new DynPanic("map type argument cannot be the unboxed primitive " + check.typeDesc()
                        + "; use its boxed type (e.g. types.int_box)");
            }
        }
        return new TypeMapDynamic<>(TypeForms.dynamicForm(xx, keyType), TypeForms.dynamicForm(xx, valueType));
    }

    @CodegenDescriptor
    public static TList<StageLowerValue> stageLowers(int count) {
        return new TList<>(count);
    }

    @CodegenDescriptor
    public static TList<StageLowerValue> stageSplice(TList<StageLowerValue> lowers, StagedExprCell cell) {
        lowers.add(new StageLowerValue.ExprStage(mustCast(Expr.class, cell.value())));
        return lowers;
    }

    @CodegenDescriptor
    public static TList<StageLowerValue> stageEmbed(TList<StageLowerValue> lowers, StagedExprCell cell) {
        lowers.add(new StageLowerValue.Val(cell.value()));
        return lowers;
    }

    @CodegenDescriptor
    public static TList<StageLowerValue> stageLift(
            TList<StageLowerValue> lowers, StageLiftCell liftCell, Object value) {
        var liftXx = new ExprContext(
                liftCell.scope(),
                liftCell.target(),
                liftCell.vx(),
                liftCell.compileConfig(),
                liftCell.currentExceptionType(),
                liftCell.loc().site());
        AspectLift liftAspect;
        switch (AspectLiftLookup.get(liftXx, liftCell.loc(), liftCell.sourceType())) {
            case EResult.Ok<AspectLift> result -> liftAspect = result.value();
            case EResult.Failed<AspectLift> result -> throw new DynException(result.failedErrors());
        }
        switch (liftAspect.aspectLiftLift(liftXx, liftCell.loc(), value)) {
            case EResult.Ok<Value> result -> lowers.add(new StageLowerValue.Val(result.value()));
            case EResult.Failed<Value> result -> throw new DynException(result.failedErrors());
        }
        return lowers;
    }

    @CodegenDescriptor
    public static StagedExprCell stage(StagedExprCell treeCell, TList<StageLowerValue> lowers, Object[] grafts) {
        var graftValues = new TList<CodeValue>(grafts.length);
        for (var graft : grafts) graftValues.add(mustCast(CodeValue.class, graft));
        return stageWith(mustCast(Expr.class, treeCell.value()), lowers, graftValues);
    }

    @BuiltinPath(value = "eval.stage_const", scopeId = 5078L)
    public static CodeValue stageConst(ExprContext xx, QExprId loc, StagedExprCell tree, TList<Value> lowers) {
        var values = new TList<StageLowerValue>(lowers.size());
        for (var lower : lowers) {
            if (lower.valueType()
                    .typeAspect(xx, GenTrivialIdentityAspects.TYPE_EXPR_CONST_IDENTITY)
                    .optIsSome()) {
                values.add(new StageLowerValue.ExprStage(mustCast(Expr.class, lower)));
            } else {
                values.add(new StageLowerValue.Val(lower));
            }
        }
        var cell = stageWith(mustCast(Expr.class, tree.value()), values, new TList<>());
        return new CodeValue(Code.none(loc), EvalOutcome.ofValue(mustCast(Expr.class, cell.value())));
    }

    @BuiltinPath(value = "eval.expr_cell", scopeId = 5079L)
    public static StagedExprCell exprCell(Value value) {
        return new StagedExprCell(value);
    }

    private static StagedExprCell stageWith(Expr tree, TList<StageLowerValue> values, TList<CodeValue> grafts) {
        var valueIter = values.iterator();
        var graftIter = grafts.iterator();
        var newTree = cloneWithLowerSubstitutions(tree, 0, 0, valueIter, graftIter);
        return new StagedExprCell(newTree);
    }

    @CodegenDescriptor
    public static <K, V> V mapGet(TOrderedMap<K, V> map, K key) {
        var found = map.getOpt(key);
        if (found.optIsNone()) {
            throw new DynPanic("map.get: missing key " + key);
        }
        return found.optUnwrap();
    }

    @CodegenDescriptor
    public static <K, V> boolean mapHas(TOrderedMap<K, V> map, K key) {
        return map.containsKey(key);
    }

    public static Unique freshUnique(EvalContext vx, QExprId site) {
        return vx.ix.uniqueNext(site);
    }

    public sealed interface StageLowerValue {
        record ExprStage(Expr expr) implements StageLowerValue {}

        record Val(Value value) implements StageLowerValue {}
    }

    private static Expr cloneWithLowerSubstitutions(
            Expr expr, int sd, int ld, Iterator<StageLowerValue> values, Iterator<CodeValue> grafts) {
        var loc = expr.loc();
        return switch (expr.variant()) {
            case Expr.Lower variant -> {
                var newLd = ld + 1;
                if (newLd - sd == 1) {
                    if (!values.hasNext()) {
                        throw new IllegalStateException("__stage: not enough lower values for substitution");
                    }
                    yield switch (values.next()) {
                        case StageLowerValue.ExprStage stageLowerValue ->
                            new Expr(loc, new Expr.Spliced(stageLowerValue.expr()));
                        case StageLowerValue.Val stageLowerValue ->
                            new Expr(loc, new Expr.Lowered(new Expr.LoweredValue(stageLowerValue.value())));
                    };
                }
                yield new Expr(
                        loc, new Expr.Lower(cloneWithLowerSubstitutions(variant.expr(), sd, newLd, values, grafts)));
            }
            case Expr.Stage variant ->
                new Expr(loc, new Expr.Stage(cloneWithLowerSubstitutions(variant.expr(), sd + 1, ld, values, grafts)));
            case Expr.Import variant ->
                new Expr(loc, new Expr.Import(cloneWithLowerSubstitutions(variant.arg(), sd, ld, values, grafts)));
            case Expr.ImportOverride variant ->
                new Expr(
                        loc,
                        new Expr.ImportOverride(
                                cloneWithLowerSubstitutions(variant.body(), sd + 1, ld, values, grafts)));
            case Expr.RegisterMetadataSupplementer variant ->
                new Expr(
                        loc,
                        new Expr.RegisterMetadataSupplementer(
                                cloneWithLowerSubstitutions(variant.key(), sd, ld, values, grafts),
                                cloneWithLowerSubstitutions(variant.body(), sd + 1, ld, values, grafts)));
            case Expr.Graft variant -> {
                Expr.Graft next = switch (variant) {
                    case Expr.Graft.Pending graftVariant -> {
                        if (sd == 0) {
                            if (!grafts.hasNext()) {
                                throw new IllegalStateException("__stage: not enough graft values for substitution");
                            }
                            yield new Expr.Graft.Evaluated(grafts.next());
                        }
                        yield new Expr.Graft.Pending(
                                cloneWithLowerSubstitutions(graftVariant.expr(), sd, ld, values, grafts));
                    }
                    case Expr.Graft.Evaluated graftVariant -> graftVariant;
                };
                yield new Expr(loc, next);
            }
            case Expr.Lowered variant -> expr;
            case Expr.Spliced variant ->
                new Expr(loc, new Expr.Spliced(cloneWithLowerSubstitutions(variant.expr(), sd, ld, values, grafts)));
            case Expr.ScopeUse variant ->
                new Expr(loc, new Expr.ScopeUse(cloneWithLowerSubstitutions(variant.key(), sd, ld, values, grafts)));
            case Expr.Labeled variant ->
                new Expr(
                        loc,
                        new Expr.Labeled(
                                variant.label(),
                                cloneWithLowerSubstitutions(variant.inner(), sd, ld, values, grafts),
                                variant.returnStop()));
            case Expr.Return variant -> {
                Opt<Expr> newValue;
                switch (variant.value()) {
                    case Opt.Some<Expr> opt ->
                        newValue = Opt.some(cloneWithLowerSubstitutions(opt.value(), sd, ld, values, grafts));
                    case Opt.None<Expr> opt -> newValue = Opt.none();
                }
                yield new Expr(loc, new Expr.Return(variant.label(), newValue));
            }
            case Expr.As variant ->
                new Expr(
                        loc,
                        new Expr.As(
                                cloneWithLowerSubstitutions(variant.base(), sd, ld, values, grafts),
                                cloneWithLowerSubstitutions(variant.target(), sd, ld, values, grafts)));
            case Expr.Call variant ->
                new Expr(
                        loc,
                        new Expr.Call(
                                cloneWithLowerSubstitutions(variant.func(), sd, ld, values, grafts),
                                cloneWithLowerSubstitutions(variant.arg(), sd, ld, values, grafts)));
            case Expr.Pipe variant ->
                new Expr(
                        loc,
                        new Expr.Pipe(
                                cloneWithLowerSubstitutions(variant.self(), sd, ld, values, grafts),
                                cloneWithLowerSubstitutions(variant.func(), sd, ld, values, grafts),
                                cloneWithLowerSubstitutions(variant.arg(), sd, ld, values, grafts)));
            case Expr.Bind variant ->
                new Expr(
                        loc,
                        new Expr.Bind(
                                cloneWithLowerSubstitutions(variant.base(), sd, ld, values, grafts),
                                cloneWithLowerSubstitutions(variant.value(), sd, ld, values, grafts)));
            case Expr.Set variant ->
                new Expr(
                        loc,
                        new Expr.Set(
                                cloneWithLowerSubstitutions(variant.base(), sd, ld, values, grafts),
                                cloneWithLowerSubstitutions(variant.value(), sd, ld, values, grafts)));
            case Expr.Field variant ->
                new Expr(
                        loc,
                        new Expr.Field(
                                cloneWithLowerSubstitutions(variant.base(), sd, ld, values, grafts),
                                cloneWithLowerSubstitutions(variant.key(), sd, ld, values, grafts)));
            case Expr.Seq variant -> {
                var newExprs = new TList<Expr>();
                for (var sub : variant.exprs()) {
                    newExprs.add(cloneWithLowerSubstitutions(sub, sd, ld, values, grafts));
                }
                yield new Expr(loc, new Expr.Seq(newExprs, variant.returnStop()));
            }
            case Expr.Tuple variant -> {
                var newElems = new TList<Expr>();
                for (var sub : variant.elements()) {
                    newElems.add(cloneWithLowerSubstitutions(sub, sd, ld, values, grafts));
                }
                yield new Expr(loc, new Expr.Tuple(newElems));
            }
            case Expr.Record variant -> {
                var newEntries = new TList<Expr.RecordEntry>();
                for (var entry : variant.entries()) {
                    newEntries.add(new Expr.RecordEntry(
                            cloneWithLowerSubstitutions(entry.key(), sd, ld, values, grafts),
                            cloneWithLowerSubstitutions(entry.value(), sd, ld, values, grafts)));
                }
                yield new Expr(loc, new Expr.Record(newEntries));
            }
            case Expr.If variant -> {
                var newConds = new TList<Expr.ConditionBranch>();
                for (var branch : variant.conditions()) {
                    newConds.add(new Expr.ConditionBranch(
                            cloneWithLowerSubstitutions(branch.condition(), sd, ld, values, grafts),
                            cloneWithLowerSubstitutions(branch.body(), sd, ld, values, grafts)));
                }
                Opt<Expr> newElse;
                switch (variant.else_()) {
                    case Opt.Some<Expr> opt ->
                        newElse = Opt.some(cloneWithLowerSubstitutions(opt.value(), sd, ld, values, grafts));
                    case Opt.None<Expr> opt -> newElse = Opt.none();
                }
                yield new Expr(loc, new Expr.If(newConds, newElse));
            }
            case Expr.OperatorBinary variant ->
                new Expr(
                        loc,
                        new Expr.OperatorBinary(
                                variant.op(),
                                cloneWithLowerSubstitutions(variant.base(), sd, ld, values, grafts),
                                cloneWithLowerSubstitutions(variant.reference(), sd, ld, values, grafts)));
            case Expr.OperatorUnary variant ->
                new Expr(
                        loc,
                        new Expr.OperatorUnary(
                                variant.op(), cloneWithLowerSubstitutions(variant.base(), sd, ld, values, grafts)));
            case Expr.Loop variant ->
                new Expr(loc, new Expr.Loop(cloneWithLowerSubstitutions(variant.body(), sd, ld, values, grafts)));
            case Expr.Match variant -> {
                var newBase = cloneWithLowerSubstitutions(variant.base(), sd, ld, values, grafts);
                var newElementKey = cloneWithLowerSubstitutions(variant.elementKey(), sd, ld, values, grafts);
                var newCases = new TList<Expr.MatchBranch>();
                for (var c : variant.cases()) {
                    newCases.add(new Expr.MatchBranch(
                            cloneWithLowerSubstitutions(c.condition(), sd, ld, values, grafts),
                            cloneWithLowerSubstitutions(c.body(), sd, ld, values, grafts)));
                }
                Opt<Expr> newFallback;
                switch (variant.fallback()) {
                    case Opt.Some<Expr> opt ->
                        newFallback = Opt.some(cloneWithLowerSubstitutions(opt.value(), sd, ld, values, grafts));
                    case Opt.None<Expr> opt -> newFallback = Opt.none();
                }
                yield new Expr(loc, new Expr.Match(newBase, newCases, newElementKey, newFallback));
            }
            case Expr.Try variant -> {
                var newBody = cloneWithLowerSubstitutions(variant.body(), sd, ld, values, grafts);
                Opt<Expr.TryCatch> newCatch;
                switch (variant.catchClause()) {
                    case Opt.Some<Expr.TryCatch> opt -> {
                        var c = opt.value();
                        newCatch = Opt.some(new Expr.TryCatch(
                                cloneWithLowerSubstitutions(c.bindingName(), sd, ld, values, grafts),
                                cloneWithLowerSubstitutions(c.exceptionType(), sd, ld, values, grafts),
                                cloneWithLowerSubstitutions(c.body(), sd, ld, values, grafts)));
                    }
                    case Opt.None<Expr.TryCatch> opt -> newCatch = Opt.none();
                }
                Opt<Expr> newFinally;
                switch (variant.finallyBlock()) {
                    case Opt.Some<Expr> opt ->
                        newFinally = Opt.some(cloneWithLowerSubstitutions(opt.value(), sd, ld, values, grafts));
                    case Opt.None<Expr> opt -> newFinally = Opt.none();
                }
                yield new Expr(loc, new Expr.Try(newBody, newCatch, newFinally));
            }
        };
    }
}
