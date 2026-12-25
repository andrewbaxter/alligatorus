package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.stream.JsonWriter;
import compilerxyz.main.eval.CompileConfigId;
import compilerxyz.main.eval.CompileId;
import compilerxyz.main.gen.codec.SourceModuleCodec;
import compilerxyz.main.langhelp.Compile;
import compilerxyz.main.langhelp.GlobalContext;
import compilerxyz.main.langhelp.LocalFiles;
import compilerxyz.main.langhelp.cache.CacheClient;
import compilerxyz.main.langhelp.cache.CacheReal;
import compilerxyz.main.langhelp.cache.CacheSession;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import java.io.IOException;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public final class T0292CacheClientNamespaceTest {
    private static final String ROOT = "/project/root.at";
    private static final String LIB = "/project/lib.at";

    private static final class FilesMemory implements LocalFiles {
        private final TMap<String, byte[]> contents = new TMap<>();
        private final TMap<String, Long> mtimes = new TMap<>();

        void put(String path, TList<SourceExpr> exprs, long mtime) throws IOException {
            var sw = new StringWriter();
            var writer = new JsonWriter(sw);
            writer.setSerializeNulls(true);
            SourceModuleCodec.encode(writer, new SourceModule.V1(exprs));
            writer.close();
            contents.put(path, sw.toString().getBytes(StandardCharsets.UTF_8));
            mtimes.put(path, mtime);
        }

        @Override
        public Result<LocalFileStat, String> localFilesStat(String path) {
            var mtime = mtimes.getOpt(path);
            if (mtime.optIsNone()) return Result.ok(new LocalFileStat.Absent());
            return Result.ok(new LocalFileStat.File(mtime.optUnwrap()));
        }

        @Override
        public TList<Result<LocalFileStat, String>> localFilesStatAll(TList<String> paths) {
            var out = new TList<Result<LocalFileStat, String>>();
            for (var path : paths) out.add(localFilesStat(path));
            return out;
        }

        @Override
        public Result<LocalFileRead, String> localFilesRead(String path) {
            return Result.ok(new LocalFileRead(
                    contents.getOpt(path).optUnwrap(), mtimes.getOpt(path).optUnwrap()));
        }
    }

    private static FilesMemory files(String libValue) throws IOException {
        var mb = new TestMb();
        var files = new FilesMemory();
        files.put(LIB, TList.of(mb.return_(mb.str(libValue))), 1000);
        var entry = new SourceExpr.RecordEntry(mb.str("v"), mb.sourceLocal(mb.str("lib.at")));
        files.put(
                ROOT,
                TList.of(
                        mb.call(mb.log(), mb.field(mb.importRecord(TList.of(entry)), mb.str("v"))),
                        mb.return_(mb.str("root"))),
                1000);
        return files;
    }

    private static String logged(CacheReal cache, CacheSession session) {
        return switch (Helpers.compile(
                GlobalContext.newContext(session, cache, session, cache, Helpers.emptyImportCredentials()),
                new SourceSpecAbsolute.Local(ROOT))) {
            case Result.Ok<Compile.CompileResult, ?> result ->
                result.value().logs().get(0).message();
            case Result.Err<Compile.CompileResult, ?> result -> throw new AssertionError("compile failed: " + result);
        };
    }

    @Test
    public void test02920SamePathDifferentClientsAreDifferentSources(@TempDir Path tmp) throws IOException {
        var a = new CacheClient("aaaa", files("from a"));
        var b = new CacheClient("bbbb", files("from b"));
        try (var cache = new CacheReal(tmp.resolve("cache"))) {
            var spec = new SourceSpecAbsolute.Local(LIB);
            assertNotEquals(cache.sourcesIdFor(a, spec), cache.sourcesIdFor(b, spec));
            assertEquals(cache.sourcesIdFor(a, spec), cache.sourcesIdFor(a, spec));
            try (var session = cache.cacheSession(a)) {
                assertEquals("from a", logged(cache, session));
            }
            try (var session = cache.cacheSession(b)) {
                assertEquals("from b", logged(cache, session));
            }
            switch (cache.sourcesGetText(a, spec)) {
                case Result.Ok<String, String> result ->
                    assertTrue(result.value().contains("from a"));
                case Result.Err<String, String> result -> throw new AssertionError(result.error());
            }
        }
    }

    @Test
    public void test02921PrepareInvalidatesOnlyTheChangedClient(@TempDir Path tmp) throws IOException {
        var filesA = files("from a");
        var a = new CacheClient("aaaa", filesA);
        var b = new CacheClient("bbbb", files("from b"));
        try (var cache = new CacheReal(tmp.resolve("cache"))) {
            try (var session = cache.cacheSession(a)) {
                logged(cache, session);
            }
            try (var session = cache.cacheSession(b)) {
                logged(cache, session);
            }
            var libA = new CompileId(new CompileConfigId(0), cache.sourcesIdFor(a, new SourceSpecAbsolute.Local(LIB)));
            var libB = new CompileId(new CompileConfigId(0), cache.sourcesIdFor(b, new SourceSpecAbsolute.Local(LIB)));
            assertTrue(cache.compilesGetStored(libA).optIsSome());
            assertTrue(cache.compilesGetStored(libB).optIsSome());
            var mb = new TestMb();
            filesA.put(LIB, TList.of(mb.return_(mb.str("from a again"))), 2000);
            cache.compilesPrepare(b);
            assertTrue(cache.compilesGetStored(libA).optIsSome(), "b's prepare does not stat a's files");
            cache.compilesPrepare(a);
            assertTrue(cache.compilesGetStored(libA).optIsNone(), "a's lib changed");
            assertTrue(cache.compilesGetStored(libB).optIsSome(), "b's lib did not change");
            try (var session = cache.cacheSession(a)) {
                assertEquals("from a again", logged(cache, session));
            }
        }
    }
}
