package compilerxyz.main.eval;

import compilerxyz.prelude.util.TSet;

public record SiteRecords(
        TSet<StatementSite> statements,
        TSet<StatementSite> functions,
        TSet<StatementSite> bodies,
        TSet<StatementSite> interfaceMethods,
        TSet<StatementSite> rootCalls,
        TSet<CallEdge> calls,
        TSet<StatementSite> interrupted) {}
