package compilerxyz.main.eval.aspect;

import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.DefinitionSet;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.dynamic.CodeDynamic;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.gen.AspectDynamicDependency;

public record AspectDynamicDependencyDefinitionSet(DefinitionSet set) implements AspectDynamicDependency {

    @Override
    public Code aspectDynamicDependencyCode(ExprContext xx, QExprId loc) {
        var b = new JavaBytecodeBuilder(loc);
        b.defSet(set);
        return Code.target(CodeDynamic.MEMBER, b.code());
    }
}
