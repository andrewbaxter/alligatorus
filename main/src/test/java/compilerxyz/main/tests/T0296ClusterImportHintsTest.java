package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;

import compilerxyz.main.langhelp.cluster.ClusterImportHints;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.TList;
import org.junit.jupiter.api.Test;

public final class T0296ClusterImportHintsTest {
    @Test
    public void test02960CollectsConstLocalImports() {
        collectsConstLocalImports(Helpers.ModulePrepare.PLAIN);
    }

    @Test
    public void test02961CollectsConstLocalImportsAnnotated() {
        collectsConstLocalImports(Helpers.ModulePrepare.ANNOTATED);
    }

    private static void collectsConstLocalImports(Helpers.ModulePrepare prepare) {
        var mb = new TestMb();
        var relative = new SourceExpr.RecordEntry(mb.str("a"), mb.sourceLocal(mb.str("lib/a.at")));
        var absolute = new SourceExpr.RecordEntry(mb.str("b"), mb.sourceLocal(mb.str("/elsewhere/b.at")));
        var dynamic = new SourceExpr.RecordEntry(mb.str("c"), mb.sourceLocal(mb.scopeUse("name")));
        var nested = mb.bind(
                "x",
                mb.field(
                        mb.importRecord(
                                TList.of(new SourceExpr.RecordEntry(mb.str("d"), mb.sourceLocal(mb.str("../d.at"))))),
                        mb.str("d")));
        var module = new SourceModule.V1(prepare.modulePrepare(
                mb,
                TList.of(
                        mb.importRecord(TList.of(relative, absolute, dynamic)),
                        nested,
                        mb.importRecord(TList.of(relative)),
                        mb.importOverride(mb.importRecord(
                                TList.of(new SourceExpr.RecordEntry(mb.str("e"), mb.sourceLocal(mb.str("e.at")))))))));
        var hints = ClusterImportHints.collect(module, new SourceSpecAbsolute.Local("/project/src/root.at"));
        assertEquals(
                TList.of("local:/project/src/lib/a.at", "local:/elsewhere/b.at", "local:/project/d.at")
                        .toString(),
                hints.toString());
    }
}
