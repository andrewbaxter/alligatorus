package compilerxyz.main.eval;

import compilerxyz.prelude.util.Opt;

public sealed interface BodyDeclaration {
    Opt<StatementSite> bodyDeclarationCaller();

    record Direct(StatementSite declaration, StatementSite body) implements BodyDeclaration {
        @Override
        public Opt<StatementSite> bodyDeclarationCaller() {
            return Opt.some(declaration);
        }
    }

    record Impl(Opt<StatementSite> interfaceMethod, StatementSite body) implements BodyDeclaration {
        @Override
        public Opt<StatementSite> bodyDeclarationCaller() {
            return interfaceMethod;
        }
    }
}
