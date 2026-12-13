package compilerxyz.main.eval;

import compilerxyz.prelude.util.Opt;

public sealed interface BodyDeclaration {
    StatementSite bodyDeclarationSite();

    record Direct(StatementSite site) implements BodyDeclaration {
        @Override
        public StatementSite bodyDeclarationSite() {
            return site;
        }
    }

    record Impl(Opt<StatementSite> interfaceMethod, StatementSite site) implements BodyDeclaration {
        @Override
        public StatementSite bodyDeclarationSite() {
            return site;
        }
    }
}
