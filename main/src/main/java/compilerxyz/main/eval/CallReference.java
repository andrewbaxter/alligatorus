package compilerxyz.main.eval;

import compilerxyz.prelude.util.Opt;

record CallReference(Opt<StatementSite> from, CallTarget target) {}
