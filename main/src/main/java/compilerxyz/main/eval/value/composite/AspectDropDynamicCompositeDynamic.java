package compilerxyz.main.eval.value.composite;

import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.gen.AspectDropDynamic;
import compilerxyz.prelude.util.Opt;

public record AspectDropDynamicCompositeDynamic(TypeCompositeDynamic type) implements AspectDropDynamic {
    @Override
    public EResult<Code> aspectDropDynamicDrop(ExprContext xx, QExprId loc, CodeValue cv) {
        var res = type.accessOrDrop(xx, loc, cv, Opt.none());
        if (res.hasErrors()) return res.reerr();
        return EResult.ok(res.requireValue("TypeCompositeDynamic drop").code());
    }
}
