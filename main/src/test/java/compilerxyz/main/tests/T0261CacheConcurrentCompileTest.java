package compilerxyz.main.tests;

import static compilerxyz.main.tests.T0130DropThrowTest.messages;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import compilerxyz.main.artifact.ArtifactJson;
import compilerxyz.main.eval.CompileConfigId;
import compilerxyz.main.eval.CompileId;
import compilerxyz.main.eval.CompileModule;
import compilerxyz.main.eval.CompileRes;
import compilerxyz.main.eval.CompileResResult;
import compilerxyz.main.eval.ImportRequest;
import compilerxyz.main.langhelp.Compile;
import compilerxyz.main.langhelp.Compiles;
import compilerxyz.main.langhelp.SourceModuleToModule;
import compilerxyz.main.langhelp.Sources;
import compilerxyz.main.langhelp.cache.CacheClient;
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
import java.nio.file.attribute.FileTime;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.CyclicBarrier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public final class T0261CacheConcurrentCompileTest {
    static SourceExpr importLocal(TestMbShorthand e, String path) {
        var entry = new SourceExpr.RecordEntry(e.s("v"), e.mb.sourceLocal(e.s(path)));
        return e.fld(e.mb.importRecord(TList.of(entry)), "v");
    }

    static Compile.CompileResult expectOk(Result<Compile.CompileResult, ?> res) {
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
                var second = new CacheReal(cacheDir);
                var firstSession = first.cacheSession(CacheClient.local())) {
            defsId = new CompileId(new CompileConfigId(0), first.sourcesIdFor(CacheClient.local(), defsSpec));
            var storedBySecond = new TList<String>();
            var usedByFirst = firstSession.compilesGetOrCompute(defsId, defsSpec, () -> {
                expectOk(Helpers.compile(Helpers.newGxReal(second), midSpec));
                storedBySecond.add(artifactText(second.compilesGetStored(defsId).optUnwrap()));
                var resolved = switch (firstSession.sourcesGet(ImportRequest.plain(defsSpec))) {
                    case Result.Ok<Sources.SourceResolved, String> result ->
                        MustCast.mustCast(Sources.SourceResolved.Module.class, result.value());
                    case Result.Err<Sources.SourceResolved, String> result -> throw new AssertionError(result.error());
                };
                var module = SourceModuleToModule.sourceModuleToModule(resolved.id(), resolved.module());
                var cir = CompileModule.compileModuleId(
                        Helpers.newGxReal(first), new CompileConfigId(0), module, new TList<>(), defsSpec);
                return new Compiles.CompileProduct(
                        cir.res(),
                        resolved.local(),
                        cir.deps(),
                        cir.fetches(),
                        cir.localData(),
                        cir.binds(),
                        cir.sites(),
                        cir.trace());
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

    private static final int WRITERS = 4;
    private static final int MODULES = 20;

    private static Connection cacheConnection(Path cacheDir) throws SQLException {
        return DriverManager.getConnection("jdbc:sqlite:" + cacheDir.resolve("cache.sqlite"));
    }

    private static void compileAllConcurrently(Path cacheDir, Path src, String shared) throws InterruptedException {
        var barrier = new CyclicBarrier(WRITERS);
        var failures = new TList<Throwable>();
        var threads = new TList<Thread>();
        for (int w = 0; w < WRITERS; w++) {
            var writer = w;
            var thread = new Thread(() -> {
                try {
                    barrier.await();
                    try (var cache = new CacheReal(cacheDir)) {
                        for (int m = 0; m < MODULES; m++) {
                            var entry = new SourceSpecAbsolute.Local(
                                    src.resolve("w" + writer + "m" + m + ".at").toString());
                            assertIterableEquals(
                                    TList.of(shared, "w" + writer + "m" + m),
                                    messages(expectOk(Helpers.compile(Helpers.newGxReal(cache), entry))));
                        }
                    }
                } catch (Throwable t) {
                    synchronized (failures) {
                        failures.add(t);
                    }
                }
            });
            threads.add(thread);
            thread.start();
        }
        for (var thread : threads) thread.join();
        assertTrue(failures.isEmpty(), () -> {
            var out = new StringBuilder();
            for (var failure : failures) {
                for (Throwable t = failure; t != null; t = t.getCause())
                    out.append(t).append(" / ");
                out.append("\n");
            }
            return out.toString();
        });
    }

    @Test
    public void test00200ProcessesWritingOneCacheAllSucceed(@TempDir Path tmp)
            throws IOException, InterruptedException {
        var e = new TestMbShorthand();
        var src = tmp.resolve("src");
        Files.createDirectories(src);
        var cacheDir = tmp.resolve("cache");
        var shared = src.resolve("shared.at");
        Helpers.writeModule(shared, TList.of(e.ret(e.s("shared-v1"))));
        for (int w = 0; w < WRITERS; w++) {
            for (int m = 0; m < MODULES; m++) {
                Helpers.writeModule(
                        src.resolve("w" + w + "m" + m + ".at"),
                        TList.of(
                                e.call(e.mb.log(), importLocal(e, "shared.at")),
                                e.call(e.mb.log(), e.s("w" + w + "m" + m))));
            }
        }
        compileAllConcurrently(cacheDir, src, "shared-v1");
        Helpers.writeModule(shared, TList.of(e.ret(e.s("shared-v2"))));
        Files.setLastModifiedTime(
                shared, FileTime.fromMillis(Files.getLastModifiedTime(shared).toMillis() + 100000));
        compileAllConcurrently(cacheDir, src, "shared-v2");
    }

    @Test
    public void test00300OpeningAStaleCacheSeesAClearCommittedMeanwhile(@TempDir Path tmp)
            throws IOException, SQLException, InterruptedException {
        var cacheDir = tmp.resolve("cache");
        try (var cache = new CacheReal(cacheDir)) {
            cache.sourcesIdFor(
                    CacheClient.local(),
                    new SourceSpecAbsolute.Local(tmp.resolve("a.at").toString()));
            cache.sourcesIdFor(
                    CacheClient.local(),
                    new SourceSpecAbsolute.Local(tmp.resolve("b.at").toString()));
        }
        var otherSpec = new SourceSpecAbsolute.Local(tmp.resolve("other.at").toString());
        long otherId;
        var opened = new TList<Long>();
        var failures = new TList<Throwable>();
        try (var other = cacheConnection(cacheDir);
                var st = other.createStatement()) {
            st.executeUpdate("UPDATE schema_version SET version = version - 1");
            st.execute("BEGIN IMMEDIATE");
            st.executeUpdate("UPDATE schema_version SET version = version + 1");
            try (var ps = other.prepareStatement(
                    "INSERT INTO source_ids (spec_key) VALUES (?)", Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, CacheReal.sourceKey(CacheClient.ID_LOCAL, otherSpec));
                ps.executeUpdate();
                try (var rs = ps.getGeneratedKeys()) {
                    rs.next();
                    otherId = rs.getLong(1);
                }
            }
            var opener = new Thread(() -> {
                try (var cache = new CacheReal(cacheDir)) {
                    opened.add(
                            cache.sourcesIdFor(CacheClient.local(), otherSpec).value());
                } catch (Throwable t) {
                    failures.add(t);
                }
            });
            opener.start();
            opener.join(2000);
            assertTrue(opener.isAlive(), () -> "opening did not wait for the other process: " + failures);
            st.execute("COMMIT");
            opener.join();
        }
        assertIterableEquals(TList.of(), failures);
        assertIterableEquals(TList.of(otherId), opened);
    }

    @Test
    public void test00400PrepareSeesAnInvalidationCommittedMeanwhile(@TempDir Path tmp)
            throws IOException, SQLException, InterruptedException {
        var e = new TestMbShorthand();
        var main = tmp.resolve("main.at");
        Helpers.writeModule(main, TList.of(e.call(e.mb.log(), e.s("x"))));
        var cacheDir = tmp.resolve("cache");
        var mainSpec = new SourceSpecAbsolute.Local(main.toString());
        try (var cache = new CacheReal(cacheDir)) {
            expectOk(Helpers.compile(Helpers.newGxReal(cache), mainSpec));
        }
        Files.setLastModifiedTime(
                main, FileTime.fromMillis(Files.getLastModifiedTime(main).toMillis() + 100000));
        var compilesOfMain =
                "SELECT count(*) FROM compiles c JOIN source_ids s ON s.id = c.source WHERE s.spec_key = ?";
        var failures = new TList<Throwable>();
        try (var cache = new CacheReal(cacheDir);
                var other = cacheConnection(cacheDir);
                var st = other.createStatement()) {
            st.execute("BEGIN IMMEDIATE");
            try (var ps = other.prepareStatement("UPDATE local_sources SET mtime = ? WHERE key = ?")) {
                ps.setLong(1, Files.getLastModifiedTime(main).toMillis());
                ps.setString(2, CacheReal.sourceKeyLocal(CacheClient.ID_LOCAL, main.toString()));
                assertEquals(1, ps.executeUpdate());
            }
            var preparer = new Thread(() -> {
                try {
                    cache.compilesPrepare(CacheClient.local());
                } catch (Throwable t) {
                    failures.add(t);
                }
            });
            preparer.start();
            preparer.join(2000);
            assertTrue(preparer.isAlive(), () -> "prepare did not wait for the other process: " + failures);
            st.execute("COMMIT");
            preparer.join();
            assertIterableEquals(TList.of(), failures);
            try (var ps = other.prepareStatement(compilesOfMain)) {
                ps.setString(1, CacheReal.sourceKey(CacheClient.ID_LOCAL, mainSpec));
                try (var rs = ps.executeQuery()) {
                    rs.next();
                    assertEquals(1, rs.getLong(1));
                }
            }
        }
    }

    @Test
    public void test00500InvalidationDeletesBySourceUseAnIndex(@TempDir Path tmp) throws SQLException {
        var cacheDir = tmp.resolve("cache");
        new CacheReal(cacheDir).close();
        try (var conn = cacheConnection(cacheDir);
                var st = conn.createStatement()) {
            for (var table : TList.of("compiles", "artifacts", "compile_deps", "compile_data")) {
                try (var rs = st.executeQuery("EXPLAIN QUERY PLAN DELETE FROM " + table + " WHERE source = 1")) {
                    while (rs.next()) {
                        var detail = rs.getString("detail");
                        assertFalse(detail.startsWith("SCAN"), () -> table + ": " + detail);
                    }
                }
            }
        }
    }
}
