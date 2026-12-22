package compilerxyz.main.tests;

import static compilerxyz.main.tests.T0130DropThrowTest.messages;
import static compilerxyz.main.tests.T0261CacheConcurrentCompileTest.expectOk;
import static compilerxyz.main.tests.T0261CacheConcurrentCompileTest.importLocal;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;

import compilerxyz.main.eval.ExprErr;
import compilerxyz.main.langhelp.Compile;
import compilerxyz.main.langhelp.cache.CacheReal;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public final class T0274CacheDependencyVersionTest {
    private static void rewrite(Path file, TList<SourceExpr> exprs) throws IOException {
        var before = Files.getLastModifiedTime(file).toMillis();
        Helpers.writeModule(file, exprs);
        Files.setLastModifiedTime(file, FileTime.fromMillis(before + 100000));
    }

    @Test
    public void test00000FixingAnImportedModuleRemovesTheImportersError(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var src = tmp.resolve("src");
        Files.createDirectories(src);
        var cacheDir = tmp.resolve("cache");
        var shared = src.resolve("shared.at");
        Helpers.writeModule(shared, TList.of(e.ret(e.v("missing"))));
        var main = src.resolve("main.at");
        Helpers.writeModule(main, TList.of(e.call(e.mb.log(), importLocal(e, "shared.at"))));
        var mainSpec = new SourceSpecAbsolute.Local(main.toString());
        try (var cache = new CacheReal(cacheDir)) {
            switch (Helpers.compile(Helpers.newGxReal(cache), mainSpec)) {
                case Result.Ok<Compile.CompileResult, TList<ExprErr>> result ->
                    throw new AssertionError("the first version of the import must fail: " + result);
                case Result.Err<Compile.CompileResult, TList<ExprErr>> result -> {}
            }
        }
        rewrite(shared, TList.of(e.ret(e.s("shared-v2"))));
        try (var cache = new CacheReal(cacheDir)) {
            assertIterableEquals(
                    TList.of("shared-v2"), messages(expectOk(Helpers.compile(Helpers.newGxReal(cache), mainSpec))));
        }
    }

    @Test
    public void test00100ImporterBuiltOnAReplacedImportIsNotStored(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var src = tmp.resolve("src");
        Files.createDirectories(src);
        var cacheDir = tmp.resolve("cache");
        var shared = src.resolve("shared.at");
        Helpers.writeModule(shared, TList.of(e.ret(e.s("shared-v1"))));
        var main = src.resolve("main.at");
        Helpers.writeModule(main, TList.of(e.call(e.mb.log(), importLocal(e, "shared.at"))));
        var sharedSpec = new SourceSpecAbsolute.Local(shared.toString());
        var mainSpec = new SourceSpecAbsolute.Local(main.toString());
        try (var first = new CacheReal(cacheDir)) {
            expectOk(Helpers.compile(Helpers.newGxReal(first), sharedSpec));
            rewrite(shared, TList.of(e.ret(e.s("shared-v2"))));
            try (var second = new CacheReal(cacheDir)) {
                expectOk(Helpers.compile(Helpers.newGxReal(second), sharedSpec));
            }
            assertIterableEquals(
                    TList.of("shared-v1"), messages(expectOk(Helpers.compile(Helpers.newGxReal(first), mainSpec))));
        }
        try (var third = new CacheReal(cacheDir)) {
            assertIterableEquals(
                    TList.of("shared-v2"), messages(expectOk(Helpers.compile(Helpers.newGxReal(third), mainSpec))));
        }
    }
}
