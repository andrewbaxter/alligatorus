package compilerxyz.main.eval;

import compilerxyz.prelude.util.Opt;

public interface CallTarget {
    Opt<StatementSite> callTargetSite();
}
