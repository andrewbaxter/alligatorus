package compilerxyz.main.eval;

import compilerxyz.prelude.util.TSet;

public record SiteRecords(TSet<StatementSite> statements, TSet<StatementSite> bodies, TSet<StatementSite> calls) {}
