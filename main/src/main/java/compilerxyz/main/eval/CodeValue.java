package compilerxyz.main.eval;

import compilerxyz.main.gen.Value;
import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.annotations.BuiltinPath;
import compilerxyz.prelude.util.Opt;

@BuiltinFull(uniqueId = 1041L)
@BuiltinPath("types.code_value")
public record CodeValue(Code code, EvalOutcome outcome) {

    public Opt<Value> value() {
        return switch (outcome) {
            case EvalOutcome.HasValue evalOutcome -> Opt.some(evalOutcome.value());
            case EvalOutcome.ControlEnded evalOutcome -> Opt.none();
            case EvalOutcome.NoValue evalOutcome -> Opt.none();
        };
    }

    public boolean controlEnded() {
        return switch (outcome) {
            case EvalOutcome.ControlEnded evalOutcome -> true;
            case EvalOutcome.HasValue evalOutcome -> false;
            case EvalOutcome.NoValue evalOutcome -> false;
        };
    }
}
