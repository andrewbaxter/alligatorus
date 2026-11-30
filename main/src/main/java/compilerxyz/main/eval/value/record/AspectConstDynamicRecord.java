package compilerxyz.main.eval.value.record;

import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.Type;
import compilerxyz.main.gen.AspectConstDynamic;

public record AspectConstDynamicRecord(Record record) implements AspectConstDynamic {

    @Override
    public Type aspectConstDynamicDynamicForm(ExprContext xx) {
        return record.dynamicForm(xx);
    }

    @Override
    public Type aspectConstDynamicRegisterForm(ExprContext xx) {
        return record.dynamicForm(xx);
    }
}
