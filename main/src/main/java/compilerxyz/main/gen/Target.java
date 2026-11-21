package compilerxyz.main.gen;

import compilerxyz.main.eval.BindingSlot;
import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.JumpKey;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.expr.StagedExprCell;
import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.annotations.BuiltinPath;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;

@BuiltinFull(uniqueId = 2006L, scopeId = 3006)
@BuiltinPath("eval.target")
public interface Target {
    EResult<Opt<Code>> targetCastException(
            ExprContext xx, QExprId loc, JumpKey key, Type calleeExc, Type callerExc, Opt<JumpKey> next);

    @BuiltinFull(uniqueId = 1070L)
    @BuiltinPath("types.initial_bind_result")
    record InitialBindResult(Binding binding, BindingSlot slot) {}

    EResult<InitialBindResult> targetInitialBind(ExprContext xx, QExprId loc, Type type);

    @BuiltinFull(uniqueId = 1049L)
    @BuiltinPath("types.exit_value")
    record ExitValue(boolean carries, CodeValue cv) {}

    EResult<CodeValue> targetLower(ExprContext xx, QExprId loc, Value value);

    CodeValue targetRecord(ExprContext xx, QExprId loc, Code code, TOrderedMap<ConstKey, EResult<CodeValue>> fields);

    EResult<CodeValue> targetSourceValue(ExprContext xx, QExprId loc, CodeValue cv);

    EResult<ExitValue> targetExitValue(ExprContext xx, QExprId loc, CodeValue cv);

    @BuiltinFull(uniqueId = 6605L)
    @BuiltinPath("types.arrive_value")
    record ArriveValue(Type landing, CodeValue cv) {}

    EResult<ArriveValue> targetArriveValue(ExprContext xx, QExprId loc, Type landing, CodeValue cv);

    EResult<Code> targetExit(ExprContext xx, QExprId loc, JumpKey dest, Opt<Type> argument, CodeValue value);

    EResult<CodeValue> targetLand(ExprContext xx, QExprId loc, JumpKey dest, Opt<Type> argument);

    EResult<Code> targetSeq(QExprId loc, TList<Code> entries);

    EResult<Code> targetJump(QExprId loc, JumpKey dest);

    EResult<Code> targetGuarded(QExprId loc, JumpKey dest, Code inner);

    EResult<Code> targetExcCleanup(ExprContext xx, QExprId loc, JumpKey key, Code cleanup, Opt<JumpKey> parent);

    EResult<Code> targetExitTrampoline(
            ExprContext xx, QExprId loc, JumpKey key, Opt<Type> argument, Code cleanup, JumpKey next);

    EResult<Code> targetDrop(ExprContext xx, QExprId loc, CodeValue cv);

    EResult<CodeValue> targetReturnFunction(ExprContext xx, QExprId loc, CodeValue cv);

    EResult<CodeValue> targetStage(
            ExprContext xx,
            QExprId loc,
            StagedExprCell tree,
            TList<CodeValue> lowerValues,
            TList<CodeValue> graftValues);

    EResult<CodeValue> targetCondition(ExprContext xx, QExprId loc, CodeValue cv);

    EResult<CodeValue> targetIf(ExprContext xx, QExprId loc, TList<IfBranch> conditions, Opt<CodeValue> else_);

    EResult<CodeValue> targetLoop(ExprContext xx, QExprId loc, CodeValue body);

    EResult<CodeValue> targetTryCatchFinally(
            ExprContext xx,
            QExprId loc,
            CodeValue body,
            Opt<TryCatchClause> catch_,
            Opt<JumpKey> catchHandler,
            Opt<Code> finallyNormal);

    EResult<CodeValue> targetMatch(
            ExprContext xx, QExprId loc, CodeValue base, TList<TargetCase> cases, Opt<CodeValue> fallback);
}
