package compilerxyz.main.tests;

import static compilerxyz.main.tests.T0130DropThrowTest.makeCanaryInstance;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import compilerxyz.main.eval.CompileId;
import compilerxyz.main.eval.ImportStateId;
import compilerxyz.main.langhelp.UniverseClean;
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

public final class T0276UniverseCleanTest {
    private static String pathOf(Path file) {
        return file.toAbsolutePath().normalize().toString();
    }

    private static CompileId rootId(CacheReal cache, Path root) {
        return new CompileId(new ImportStateId(0), cache.sourcesIdFor(new SourceSpecAbsolute.Local(pathOf(root))));
    }

    private static void universeRun(Path cacheDir, String universe, Path... roots) {
        try (var cache = new CacheReal(cacheDir)) {
            var run = cache.universeBegin(universe);
            for (var root : roots) {
                cache.universeRoot(run, rootId(cache, root));
                T0261CacheConcurrentCompileTest.expectOk(
                        Helpers.compile(Helpers.newGxReal(cache), new SourceSpecAbsolute.Local(pathOf(root))));
            }
            cache.universeComplete(run);
        }
    }

    private static Result<UniverseClean.Cleaned, String> clean(Path cacheDir, String universe, Path dir) {
        try (var cache = new CacheReal(cacheDir)) {
            return UniverseClean.universeClean(cache, universe, TList.of(dir));
        }
    }

    private static UniverseClean.Cleaned cleanOk(Path cacheDir, String universe, Path dir) {
        return switch (clean(cacheDir, universe, dir)) {
            case Result.Ok<UniverseClean.Cleaned, String> result -> result.value();
            case Result.Err<UniverseClean.Cleaned, String> result ->
                throw new AssertionError("clean refused: " + result.error());
        };
    }

    private static boolean refused(Path cacheDir, String universe, Path dir) {
        return switch (clean(cacheDir, universe, dir)) {
            case Result.Ok<UniverseClean.Cleaned, String> result -> false;
            case Result.Err<UniverseClean.Cleaned, String> result -> true;
        };
    }

    private static Path src(Path tmp) throws IOException {
        var src = tmp.resolve("src");
        Files.createDirectories(src);
        return src;
    }

    private static SourceExpr log(TestMbShorthand e, SourceExpr value) {
        return e.call(e.mb.log(), value);
    }

    @Test
    public void test00000UnreadLetIsReportedAndReadLetIsNot(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var src = src(tmp);
        var unread = e.let("x", e.s("unread"));
        var main = src.resolve("main.at");
        Helpers.writeModule(main, TList.of(unread, e.let("y", e.s("read")), log(e, e.v("y"))));
        var cacheDir = tmp.resolve("cache");
        universeRun(cacheDir, "u", main);
        assertIterableEquals(
                TList.of(new UniverseClean.Finding.Unused(
                        pathOf(main), unread.id().value())),
                cleanOk(cacheDir, "u", src).findings());
    }

    @Test
    public void test00100LibraryLetReadByOneInstantiationIsNotReported(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var src = src(tmp);
        Helpers.writeModule(src.resolve("flag.at"), TList.of(e.ret(e.b(true))));
        Helpers.writeModule(src.resolve("noflag.at"), TList.of(e.ret(e.b(false))));
        var x = e.let("x", e.s("lib x"));
        Helpers.writeModule(
                src.resolve("lib.at"),
                TList.of(
                        e.let("flag", e.importLocal("v", "flag.at")),
                        x,
                        e.ifOnly(e.v("flag"), log(e, e.v("x"))),
                        e.ret(e.s("lib"))));
        var reading = src.resolve("reading.at");
        Helpers.writeModule(reading, TList.of(log(e, e.importLocal("v", "lib.at"))));
        var redirect = e.seq(
                e.ifOnly(
                        e.call(
                                e.mb.builtin("source", "same"),
                                e.rec(e.p("a", e.fld(e.v("arg"), "spec")), e.p("b", e.mb.sourceLocal(e.s("flag.at"))))),
                        e.ret(e.call(
                                e.mb.builtin("source", "request"),
                                e.rec(
                                        e.p(
                                                "spec",
                                                e.mb.as(
                                                        e.mb.sourceLocal(e.s("noflag.at")),
                                                        e.mb.builtin("types", "source_spec"))),
                                        e.p("headers", e.fld(e.v("arg"), "headers")))))),
                e.ret(e.v("arg")));
        var skipping = src.resolve("skipping.at");
        Helpers.writeModule(skipping, TList.of(e.mb.importOverride(redirect), log(e, e.importLocal("v", "lib.at"))));
        var cacheDir = tmp.resolve("cache");
        universeRun(cacheDir, "both", reading, skipping);
        universeRun(cacheDir, "skipping", skipping);
        assertIterableEquals(TList.of(), cleanOk(cacheDir, "both", src).findings());
        var lib = pathOf(src.resolve("lib.at"));
        var findings = cleanOk(cacheDir, "skipping", src).findings();
        assertTrue(findings.contains(new UniverseClean.Finding.Unused(lib, x.id().value())), findings::toString);
        assertTrue(findings.contains(new UniverseClean.Finding.Unreachable(pathOf(reading))), findings::toString);
    }

    @Test
    public void test00200LetInAnUntakenConstBranchIsNeverEvaluated(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var src = src(tmp);
        var dead = e.let("z", e.s("dead"));
        var main = src.resolve("main.at");
        Helpers.writeModule(main, TList.of(e.ifOnly(e.b(false), e.seq(dead, log(e, e.v("z"))))));
        var cacheDir = tmp.resolve("cache");
        universeRun(cacheDir, "u", main);
        assertIterableEquals(
                TList.of(new UniverseClean.Finding.Unevaluated(
                        pathOf(main), dead.id().value())),
                cleanOk(cacheDir, "u", src).findings());
    }

    @Test
    public void test00300UnreadLetOfATypeWithADropIsNotReported(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var src = src(tmp);
        var main = src.resolve("main.at");
        Helpers.writeModule(
                main,
                TList.of(
                        mb.bind("canary", mb.lower(makeCanaryInstance(mb, "Canary", "dropped"))),
                        mb.bind("instance", mb.as(mb.as(mb.str("X"), mb.typesString()), mb.scopeUse("canary"))),
                        log(e, e.s("after"))));
        var cacheDir = tmp.resolve("cache");
        universeRun(cacheDir, "u", main);
        assertIterableEquals(TList.of(), cleanOk(cacheDir, "u", src).findings());
    }

    @Test
    public void test00400ModuleNoRootReachesIsReported(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var src = src(tmp);
        var main = src.resolve("main.at");
        Helpers.writeModule(main, TList.of(log(e, e.s("main"))));
        var extra = src.resolve("nested").resolve("extra.at");
        Files.createDirectories(extra.getParent());
        Helpers.writeModule(extra, TList.of(log(e, e.s("extra"))));
        var cacheDir = tmp.resolve("cache");
        universeRun(cacheDir, "u", main);
        assertIterableEquals(
                TList.of(new UniverseClean.Finding.Unreachable(pathOf(extra))),
                cleanOk(cacheDir, "u", src).findings());
    }

    @Test
    public void test00500CollectKeepsEveryUniverseAndDeletesTheRest(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var src = src(tmp);
        var one = src.resolve("one.at");
        var two = src.resolve("two.at");
        var loose = src.resolve("loose.at");
        Helpers.writeModule(one, TList.of(log(e, e.s("one"))));
        Helpers.writeModule(two, TList.of(log(e, e.s("two"))));
        Helpers.writeModule(loose, TList.of(log(e, e.s("loose"))));
        var cacheDir = tmp.resolve("cache");
        universeRun(cacheDir, "one", one);
        universeRun(cacheDir, "two", two);
        Helpers.compileOk(loose, cacheDir);
        var cleaned = cleanOk(cacheDir, "one", one);
        assertEquals(1, cleaned.collected().compiles());
        try (var cache = new CacheReal(cacheDir)) {
            assertTrue(cache.compilesGetStored(rootId(cache, one)).optIsSome());
            assertTrue(cache.compilesGetStored(rootId(cache, two)).optIsSome());
            assertTrue(cache.compilesGetStored(rootId(cache, loose)).optIsNone());
        }
    }

    @Test
    public void test00600CollectKeepsWhatARunningProcessUses(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var src = src(tmp);
        var one = src.resolve("one.at");
        var held = src.resolve("held.at");
        Helpers.writeModule(one, TList.of(log(e, e.s("one"))));
        Helpers.writeModule(held, TList.of(log(e, e.s("held"))));
        var cacheDir = tmp.resolve("cache");
        universeRun(cacheDir, "one", one);
        try (var running = new CacheReal(cacheDir)) {
            T0261CacheConcurrentCompileTest.expectOk(
                    Helpers.compile(Helpers.newGxReal(running), new SourceSpecAbsolute.Local(pathOf(held))));
            assertEquals(0, cleanOk(cacheDir, "one", one).collected().compiles());
            assertTrue(running.compilesGetStored(rootId(running, held)).optIsSome());
        }
        assertEquals(1, cleanOk(cacheDir, "one", one).collected().compiles());
    }

    @Test
    public void test00700IncompleteOrMissingGenerationRefuses(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var src = src(tmp);
        var main = src.resolve("main.at");
        Helpers.writeModule(main, TList.of(log(e, e.s("main"))));
        var cacheDir = tmp.resolve("cache");
        assertTrue(refused(cacheDir, "u", src));
        universeRun(cacheDir, "u", main);
        try (var cache = new CacheReal(cacheDir)) {
            var run = cache.universeBegin("u");
            cache.universeRoot(run, rootId(cache, main));
        }
        assertTrue(refused(cacheDir, "u", src));
        universeRun(cacheDir, "u", main);
        assertIterableEquals(TList.of(), cleanOk(cacheDir, "u", src).findings());
    }

    @Test
    public void test00800ReadsRecordedByACachedCompileStillCount(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var src = src(tmp);
        var lib = src.resolve("lib.at");
        var read = e.let("r", e.s("read"));
        Helpers.writeModule(lib, TList.of(read, e.ret(e.v("r"))));
        var main = src.resolve("main.at");
        Helpers.writeModule(main, TList.of(log(e, e.importLocal("v", "lib.at"))));
        var cacheDir = tmp.resolve("cache");
        universeRun(cacheDir, "first", main);
        universeRun(cacheDir, "second", main);
        assertIterableEquals(TList.of(), cleanOk(cacheDir, "second", src).findings());
        assertIterableEquals(TList.of(), cleanOk(cacheDir, "first", src).findings());
    }

    @Test
    public void test00900ChangedSourceRefusesUntilTheUniverseRunsAgain(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var src = src(tmp);
        var main = src.resolve("main.at");
        Helpers.writeModule(main, TList.of(log(e, e.s("main"))));
        var cacheDir = tmp.resolve("cache");
        universeRun(cacheDir, "u", main);
        var unread = e.let("x", e.s("unread"));
        Helpers.writeModule(main, TList.of(unread, log(e, e.s("main"))));
        Files.setLastModifiedTime(
                main, FileTime.fromMillis(Files.getLastModifiedTime(main).toMillis() + 2000));
        assertTrue(refused(cacheDir, "u", src));
        universeRun(cacheDir, "u", main);
        assertIterableEquals(
                TList.of(new UniverseClean.Finding.Unused(
                        pathOf(main), unread.id().value())),
                cleanOk(cacheDir, "u", src).findings());
    }

    @Test
    public void test01000FailedModuleIsNotReported(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var src = src(tmp);
        var libUnread = e.let("x", e.s("lib unread"));
        Helpers.writeModule(src.resolve("lib.at"), TList.of(libUnread, e.ret(e.s("lib"))));
        var failing = src.resolve("failing.at");
        Helpers.writeModule(
                failing,
                TList.of(
                        e.let("before", e.s("unread")),
                        log(e, e.importLocal("v", "lib.at")),
                        log(e, e.v("missing")),
                        e.let("after", e.s("never evaluated")),
                        log(e, e.v("after"))));
        var cacheDir = tmp.resolve("cache");
        try (var cache = new CacheReal(cacheDir)) {
            var run = cache.universeBegin("u");
            cache.universeRoot(run, rootId(cache, failing));
            assertTrue(
                    switch (Helpers.compile(Helpers.newGxReal(cache), new SourceSpecAbsolute.Local(pathOf(failing)))) {
                        case Result.Ok<?, ?> result -> false;
                        case Result.Err<?, ?> result -> true;
                    });
            cache.universeComplete(run);
        }
        assertIterableEquals(
                TList.of(new UniverseClean.Finding.Unused(
                        pathOf(src.resolve("lib.at")), libUnread.id().value())),
                cleanOk(cacheDir, "u", src).findings());
    }

    @Test
    public void test01100LibraryLetEvaluatedByAFailedCompileIsNotReported(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var src = src(tmp);
        var libUnread = e.let("x", e.s("lib unread"));
        var inFunc = e.let("y", e.v("missing"));
        Helpers.writeModule(
                src.resolve("lib.at"),
                TList.of(
                        libUnread,
                        e.ret(e.lower(e.seq(
                                e.let("d", e.define()),
                                e.let("f", e.callM(e.v("d"), "const_func", e.s("f"))),
                                e.callM(
                                        e.v("f"),
                                        "impl",
                                        e.rec(
                                                e.p(
                                                        "impl_body",
                                                        e.stage(e.call(
                                                                e.evalBuiltin("const_eval"),
                                                                e.rec(
                                                                        e.p("xx", e.fld(e.v("arg"), "xx")),
                                                                        e.p("loc", e.fld(e.v("arg"), "loc")),
                                                                        e.p(
                                                                                "staged",
                                                                                e.stage(e.seq(inFunc, e.v("y")))))))),
                                                e.p("exception_type", e.mb.optNoneType()),
                                                e.p("description", e.optNone(e.mb.typesString())))),
                                e.finish(e.v("d")),
                                e.ret(e.fld(e.v("f"), "func")))))));
        var failing = src.resolve("failing.at");
        Helpers.writeModule(
                failing, TList.of(e.let("f", e.importLocal("v", "lib.at")), log(e, e.call(e.v("f"), e.s("called")))));
        var cacheDir = tmp.resolve("cache");
        try (var cache = new CacheReal(cacheDir)) {
            var run = cache.universeBegin("u");
            cache.universeRoot(run, rootId(cache, failing));
            assertTrue(
                    switch (Helpers.compile(Helpers.newGxReal(cache), new SourceSpecAbsolute.Local(pathOf(failing)))) {
                        case Result.Ok<?, ?> result -> false;
                        case Result.Err<?, ?> result -> true;
                    });
            cache.universeComplete(run);
        }
        assertIterableEquals(
                TList.of(new UniverseClean.Finding.Unused(
                        pathOf(src.resolve("lib.at")), libUnread.id().value())),
                cleanOk(cacheDir, "u", src).findings());
    }
}
