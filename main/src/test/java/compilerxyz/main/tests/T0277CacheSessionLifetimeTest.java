package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import compilerxyz.main.eval.CompileConfigId;
import compilerxyz.main.eval.CompileId;
import compilerxyz.main.eval.ImportRequest;
import compilerxyz.main.langhelp.Compile;
import compilerxyz.main.langhelp.GlobalContext;
import compilerxyz.main.langhelp.Sources;
import compilerxyz.main.langhelp.cache.CacheClient;
import compilerxyz.main.langhelp.cache.CacheReal;
import compilerxyz.main.langhelp.cache.CacheSession;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public final class T0277CacheSessionLifetimeTest {
    private static final int ROOTS = 12;

    private static SourceSpecAbsolute.Local spec(Path file) {
        return new SourceSpecAbsolute.Local(file.toString());
    }

    private static Path writeRoots(Path tmp) throws IOException {
        var mb = new TestMb();
        var src = tmp.resolve("src");
        Files.createDirectories(src);
        Helpers.writeModule(src.resolve("lib.at"), TList.of(mb.return_(mb.str("lib"))));
        for (int i = 0; i < ROOTS; i++) {
            var entry = new SourceExpr.RecordEntry(mb.str("v"), mb.sourceLocal(mb.str("lib.at")));
            Helpers.writeModule(
                    src.resolve("root" + i + ".at"),
                    TList.of(
                            mb.call(mb.log(), mb.field(mb.importRecord(TList.of(entry)), mb.str("v"))),
                            mb.return_(mb.str("root " + i + " " + "x".repeat(100000)))));
        }
        return src;
    }

    private static Compile.CompileResult compiled(CacheReal cache, CacheSession session, Path file) {
        return switch (Helpers.compile(
                GlobalContext.newContext(session, cache, session, cache, Helpers.emptyImportCredentials()),
                spec(file))) {
            case Result.Ok<Compile.CompileResult, ?> result -> result.value();
            case Result.Err<Compile.CompileResult, ?> result -> throw new AssertionError("compile failed: " + result);
        };
    }

    private static Object module(CacheSession session, Path file) {
        return switch (session.sourcesGet(ImportRequest.plain(spec(file)))) {
            case Result.Ok<Sources.SourceResolved, String> result ->
                MustCast.mustCast(Sources.SourceResolved.Module.class, result.value())
                        .module();
            case Result.Err<Sources.SourceResolved, String> result -> throw new AssertionError(result.error());
        };
    }

    private static TList<WeakReference<Object>> rootsCompiled(CacheReal cache, Path src) {
        var released = new TList<WeakReference<Object>>();
        var libId = new CompileId(
                new CompileConfigId(0), cache.sourcesIdFor(CacheClient.local(), spec(src.resolve("lib.at"))));
        for (int i = 0; i < ROOTS; i++) {
            var root = src.resolve("root" + i + ".at");
            try (var session = cache.cacheSession(CacheClient.local())) {
                var result = compiled(cache, session, root);
                assertEquals("lib", result.logs().get(0).message());
                var lib = cache.compilesGet(libId).optUnwrap();
                var module = module(session, root);
                assertSame(module, module(session, root), "the session holds the parsed source");
                released.add(new WeakReference<>(result.artifact().optUnwrap()));
                released.add(new WeakReference<>(lib));
                released.add(new WeakReference<>(module));
            }
        }
        return released;
    }

    private static void collected(TList<WeakReference<Object>> released) {
        System.gc();
        for (var ref : released) assertNull(ref.get(), "the cache keeps nothing once its sessions closed");
    }

    @Test
    public void test00100RootsReleaseTheirResults(@TempDir Path tmp) throws IOException {
        var src = writeRoots(tmp);
        try (var cache = new CacheReal(tmp.resolve("cache"))) {
            collected(rootsCompiled(cache, src));
            collected(rootsCompiled(cache, src));
        }
    }

    @Test
    public void test00200ResultHeldWhileAnySessionNeedsIt(@TempDir Path tmp) throws IOException {
        var src = writeRoots(tmp);
        try (var cache = new CacheReal(tmp.resolve("cache"))) {
            var libId = new CompileId(
                    new CompileConfigId(0), cache.sourcesIdFor(CacheClient.local(), spec(src.resolve("lib.at"))));
            var first = cache.cacheSession(CacheClient.local());
            compiled(cache, first, src.resolve("root0.at"));
            var second = cache.cacheSession(CacheClient.local());
            compiled(cache, second, src.resolve("root1.at"));
            var lib = new WeakReference<Object>(cache.compilesGet(libId).optUnwrap());
            first.close();
            System.gc();
            assertSame(lib.get(), cache.compilesGet(libId).optUnwrap(), "the second root still holds the import");
            second.close();
            collected(TList.of(lib));
        }
    }
}
