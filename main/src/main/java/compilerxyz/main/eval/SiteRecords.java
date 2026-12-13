package compilerxyz.main.eval;

import compilerxyz.prelude.util.TSet;

public record SiteRecords(
        TSet<StatementSite> statements,
        TSet<StatementSite> bodies,
        TSet<StatementSite> implBodies,
        TSet<StatementSite> interfaceMethods,
        TSet<StatementSite> rootCalls,
        TSet<CallEdge> calls) {}
