package compilerxyz.main.eval;

import compilerxyz.prelude.util.Opt;

public final class CallRecords {
    private CallRecords() {}

    public static void called(ExprContext xx, CallTarget target) {
        xx.vx.ix.referenceNote(new CallReference(xx.vx.body, target));
    }

    public static StatementSite siteOf(QExprId loc) {
        return new StatementSite(loc.source(), loc.expr().optUnwrap());
    }

    public static EvalContext bodyContext(ExprContext xx, BodyDeclaration declaration) {
        xx.vx.ix.bodyNote(declaration);
        return new EvalContext(xx.vx.ix, Opt.some(declaration.bodyDeclarationSite()));
    }
}
