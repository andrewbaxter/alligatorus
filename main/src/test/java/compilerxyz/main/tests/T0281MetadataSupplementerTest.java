package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.ArtifactBody;
import compilerxyz.main.artifact.ArtifactBodyExporter;
import compilerxyz.main.eval.TraceEntry;
import compilerxyz.main.langhelp.Compile;
import compilerxyz.main.safejson.JsonValueString;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import org.junit.jupiter.api.Test;

public final class T0281MetadataSupplementerTest {
    @Test
    public void test00000SupplementerRunsAtBindsInsideItsBlockOnly() {
        var e = new TestMbShorthand();
        var before = e.let("before", e.s("a"));
        var after = e.let("after", e.s("b"));
        var supplementer = e.mb.registerMetadataSupplementer(
                e.s("test/supplied"),
                e.seq(e.ret(e.call(
                        e.evalBuiltin("artifact_inline"),
                        e.call(
                                e.evalBuiltin("artifact_body"),
                                e.rec(
                                        e.p("data", e.call(e.evalBuiltin("json_string"), e.s("supplied"))),
                                        e.p(
                                                "exporter",
                                                e.call(e.evalBuiltin("artifact_body_exporter_root"), e.tup()))))))));
        var main = TList.of(before, supplementer, after, e.call(e.mb.log(), e.v("after")));
        var modules = new TMap<String, SourceModule>();
        modules.put("main", new SourceModule.V1(main));
        var gx = Helpers.newGx(modules);
        var res = Helpers.compile(gx, new SourceSpecAbsolute.Virtual("main"));
        switch (res) {
            case Result.Ok<Compile.CompileResult, ?> result ->
                assertEquals("b", result.value().logs().get(0).message());
            case Result.Err<Compile.CompileResult, ?> result -> throw new AssertionError("compile failed: " + res);
        }
        var trace = MustCast.mustCast(Helpers.TestCompiles.class, gx.compiles).compilesTracesMerged();
        var beforeSupplements = new TList<TraceEntry.Supplement>();
        var afterSupplements = new TList<TraceEntry.Supplement>();
        for (var entry : trace) {
            switch (entry.variant()) {
                case TraceEntry.Variant.Bind variant -> {
                    if (entry.loc().expr().equals(Opt.some(before.id().value()))) {
                        beforeSupplements.addAll(variant.supplements());
                    }
                    if (entry.loc().expr().equals(Opt.some(after.id().value()))) {
                        afterSupplements.addAll(variant.supplements());
                    }
                }
                case TraceEntry.Variant.ScopeUse variant -> {}
                case TraceEntry.Variant.FieldDef variant -> {}
                case TraceEntry.Variant.FieldUse variant -> {}
                case TraceEntry.Variant.Flow variant -> {}
                case TraceEntry.Variant.Call variant -> {}
            }
        }
        assertEquals(0, beforeSupplements.size());
        assertIterableEquals(
                TList.of(new TraceEntry.Supplement(
                        "test/supplied",
                        new Artifact.Inline(
                                new ArtifactBody(new JsonValueString("supplied"), new ArtifactBodyExporter.Root())))),
                afterSupplements,
                afterSupplements.toString());
    }
}
