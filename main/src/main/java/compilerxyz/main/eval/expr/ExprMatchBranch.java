package compilerxyz.main.eval.expr;

import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.annotations.BuiltinPath;

@BuiltinFull(uniqueId = 6599L)
@BuiltinPath("types.expr_match_branch")
public record ExprMatchBranch(StagedExprCell condition, StagedExprCell body) {}
