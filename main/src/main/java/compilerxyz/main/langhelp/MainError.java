package compilerxyz.main.langhelp;

import compilerxyz.main.eval.ExprErr;
import compilerxyz.main.eval.QExprId;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;

public record MainError(Opt<QExprId> loc, TList<String> messages) {
    public static TList<MainError> fromExprErrs(TList<ExprErr> errors) {
        var out = new TList<MainError>();
        for (var e : errors) {
            var msgs = new TList<String>();
            for (var sub : e.errors()) msgs.add(sub.exprSubErrMessage());
            out.add(new MainError(Opt.some(e.loc()), msgs));
        }
        return out;
    }
}
