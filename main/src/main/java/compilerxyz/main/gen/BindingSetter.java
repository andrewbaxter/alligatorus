package compilerxyz.main.gen;

import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.dynamic.CompositeUnit;
import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.annotations.BuiltinPath;
import compilerxyz.prelude.util.Opt;

@BuiltinFull(uniqueId = 2008L, scopeId = 3008)
@BuiltinPath("eval.binding_setter")
public interface BindingSetter {
    Opt<Binding> bindingSetterGet(ExprContext xx, QExprId loc);

    EResult<CompositeUnit> bindingSetterSet(ExprContext xx, QExprId loc, Binding newBinding, boolean dropModified);
}
