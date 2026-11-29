package compilerxyz.main.tests;

import static compilerxyz.main.tests.T0130DropThrowTest.messages;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import compilerxyz.main.artifact.ArtifactJson;
import compilerxyz.main.eval.CompileId;
import compilerxyz.main.eval.CompileModule;
import compilerxyz.main.eval.CompileRes;
import compilerxyz.main.eval.CompileResResult;
import compilerxyz.main.eval.ImportRequest;
import compilerxyz.main.eval.ImportStateId;
import compilerxyz.main.langhelp.Compile;
import compilerxyz.main.langhelp.Compiles;
import compilerxyz.main.langhelp.SourceModuleToModule;
import compilerxyz.main.langhelp.Sources;
import compilerxyz.main.langhelp.cache.CacheReal;
import compilerxyz.main.safejson.JsonValues;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.SQLException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public final class T0261CacheConcurrentCompileTest {
    private static SourceExpr importLocal(TestMbShorthand e, String path) {
        var entry = new SourceExpr.RecordEntry(e.s("v"), e.mb.sourceLocal(e.s(path)));
        return e.fld(e.mb.importRecord(TList.of(entry)), "v");
    }

    private static Compile.CompileResult expectOk(Result<Compile.CompileResult, ?> res) {
        return switch (res) {
            case Result.Ok<Compile.CompileResult, ?> result -> result.value();
            case Result.Err<Compile.CompileResult, ?> result -> throw new AssertionError("compile failed: " + res);
        };
    }

    private static String artifactText(CompileRes res) {
        return switch (res.result()) {
            case CompileResResult.Ok result ->
                JsonValues.serialize(
                        ArtifactJson.encodeArtifact(result.artifact().optUnwrap()));
            case CompileResResult.Err result -> throw new AssertionError("compile failed: " + result.errors());
        };
    }

    @Test
    public void test00000ProcessesCompilingOneModuleShareTheStoredCompile(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var src = tmp.resolve("src");
        Files.createDirectories(src);
        var cacheDir = tmp.resolve("cache");
        Helpers.writeModule(
                src.resolve("defs.at"),
                TList.of(e.ret(e.lower(mb.seq(TList.of(
                        e.let("d", e.define()),
                        e.let("node", e.callM(e.v("d"), "record", e.s("node"))),
                        e.callM(e.v("node"), "impl", e.rec(e.p("name", mb.typesString()))),
                        e.finish(e.v("d")),
                        e.ret(e.rec(e.p("node", e.fld(e.v("node"), "type"))))))))));
        Helpers.writeModule(
                src.resolve("mid.at"),
                TList.of(e.ret(e.lower(mb.seq(TList.of(
                        e.let("defs", importLocal(e, "defs.at")),
                        e.ret(mb.as(e.rec(e.p("name", e.dstr("x"))), e.fld(e.v("defs"), "node")))))))));
        Helpers.writeModule(
                src.resolve("main.at"),
                TList.of(
                        e.let("defs", importLocal(e, "defs.at")),
                        e.let("mid", importLocal(e, "mid.at")),
                        e.call(mb.log(), e.fld(mb.as(e.v("mid"), e.fld(e.v("defs"), "node")), "name"))));
        var defsSpec = new SourceSpecAbsolute.Local(src.resolve("defs.at").toString());
        var midSpec = new SourceSpecAbsolute.Local(src.resolve("mid.at").toString());
        CompileId defsId;
        String defsStoredBySecond;
        String defsUsedByFirst;
        try (var first = new CacheReal(cacheDir);
                var second = new CacheReal(cacheDir)) {
            defsId = new CompileId(new ImportStateId(0), first.sourcesIdFor(defsSpec));
            var storedBySecond = new TList<String>();
            var usedByFirst = first.compilesGetOrCompute(defsId, defsSpec, () -> {
                expectOk(Helpers.compile(Helpers.newGxReal(second), midSpec));
                storedBySecond.add(artifactText(second.compilesGetStored(defsId).optUnwrap()));
                var resolved = switch (first.sourcesGet(ImportRequest.plain(defsSpec))) {
                    case Result.Ok<Sources.SourceResolved, String> result ->
                        MustCast.mustCast(Sources.SourceResolved.Module.class, result.value());
                    case Result.Err<Sources.SourceResolved, String> result -> throw new AssertionError(result.error());
                };
                var module = SourceModuleToModule.sourceModuleToModule(resolved.id(), resolved.module());
                var cir = CompileModule.compileModuleId(
                        Helpers.newGxReal(first), new ImportStateId(0), module, new TList<>(), defsSpec);
                return new Compiles.CompileProduct(
                        cir.res(), resolved.local(), cir.deps(), cir.localDeps(), cir.localData());
            });
            defsStoredBySecond = storedBySecond.get(0);
            defsUsedByFirst = artifactText(usedByFirst);
        }
        assertEquals(defsStoredBySecond, defsUsedByFirst);
        try (var cache = new CacheReal(cacheDir)) {
            assertEquals(
                    defsStoredBySecond,
                    artifactText(cache.compilesGetStored(defsId).optUnwrap()));
            var ok = expectOk(Helpers.compile(
                    Helpers.newGxReal(cache),
                    new SourceSpecAbsolute.Local(src.resolve("main.at").toString())));
            assertIterableEquals(TList.of("x"), messages(ok));
        }
    }

    @Test
    public void test00100OpeningWaitsForAnotherProcessLock(@TempDir Path tmp)
            throws IOException, SQLException, InterruptedException {
        var e = new TestMbShorthand();
        var main = tmp.resolve("main.at");
        Helpers.writeModule(main, TList.of(e.call(e.mb.log(), e.s("x"))));
        var cacheDir = tmp.resolve("cache");
        Files.createDirectories(cacheDir);
        var logs = new TList<TList<String>>();
        var failures = new TList<Throwable>();
        try (var holder = DriverManager.getConnection("jdbc:sqlite:" + cacheDir.resolve("cache.sqlite"));
                var st = holder.createStatement()) {
            st.execute("BEGIN EXCLUSIVE");
            st.execute("CREATE TABLE held (x INTEGER)");
            var opener = new Thread(() -> {
                try (var cache = new CacheReal(cacheDir)) {
                    logs.add(messages(expectOk(
                            Helpers.compile(Helpers.newGxReal(cache), new SourceSpecAbsolute.Local(main.toString())))));
                } catch (Throwable t) {
                    failures.add(t);
                }
            });
            opener.start();
            opener.join(5000);
            assertTrue(opener.isAlive(), () -> "opening did not wait for the lock: " + failures);
            st.execute("COMMIT");
            opener.join();
        }
        assertIterableEquals(TList.of(), failures);
        assertEquals(1, logs.size());
        assertIterableEquals(TList.of("x"), logs.get(0));
    }
}
