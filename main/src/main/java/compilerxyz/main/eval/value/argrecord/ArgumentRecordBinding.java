package compilerxyz.main.eval.value.argrecord;

import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.gen.Binding;
import compilerxyz.main.gen.BindingSetter;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;

public record ArgumentRecordBinding(TOrderedMap<ConstKey, ArgumentEntry> fields) implements Binding {
    @Override
    public EResult<CodeValue> bindingUse(ExprContext xx, QExprId loc, BindingSetter setter, Code code) {
        return EResult.ok(new CodeValue(Code.none(loc), EvalOutcome.ofValue(new ArgumentRecord(fields, setter))));
    }

    @Override
    public Binding bindingFork() {
        return this;
    }

    @Override
    public EResult<Binding> bindingMerge(ExprContext xx, QExprId loc, TList<Binding> others) {
        return EResult.ok(this);
    }

    @Override
    public EResult<Opt<CodeValue>> bindingDrop(ExprContext xx, QExprId loc) {
        return Binding.bindingDrop(xx, loc, this);
    }
}
