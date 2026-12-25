package compilerxyz.main.tests;

import static compilerxyz.main.tests.T0130DropThrowTest.makeCanaryConstructor;
import static compilerxyz.main.tests.T0130DropThrowTest.makeCanaryInstance;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import compilerxyz.main.eval.CompileConfigId;
import compilerxyz.main.eval.CompileId;
import compilerxyz.main.eval.ExprErr;
import compilerxyz.main.langhelp.CacheViewLocal;
import compilerxyz.main.langhelp.Compile;
import compilerxyz.main.langhelp.UniverseClean;
import compilerxyz.main.langhelp.cache.CacheClient;
import compilerxyz.main.langhelp.cache.CacheReal;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;

public final class T0276UniverseCleanTest {
    private static String pathOf(Path file) {
        return file.toAbsolutePath().normalize().toString();
    }

    private static CompileId rootId(CacheReal cache, Path root) {
        return new CompileId(
                new CompileConfigId(0),
                cache.sourcesIdFor(CacheClient.local(), new SourceSpecAbsolute.Local(pathOf(root))));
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
            return UniverseClean.universeClean(
                    new CacheViewLocal(cache, CacheClient.local(), Helpers.emptyImportCredentials()),
                    universe,
                    TList.of(dir));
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
    public void test00200LetInAnUntakenConstBranchIsPartOfTheBranchFinding(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var src = src(tmp);
        var body = e.seq(e.let("z", e.s("dead")), log(e, e.v("z")));
        var main = src.resolve("main.at");
        Helpers.writeModule(main, TList.of(e.ifOnly(e.b(false), body)));
        var cacheDir = tmp.resolve("cache");
        universeRun(cacheDir, "u", main);
        assertIterableEquals(
                TList.of(new UniverseClean.Finding.Dead(pathOf(main), body.id().value())),
                cleanOk(cacheDir, "u", src).findings());
    }

    @Test
    public void test00300UnreadLetOfATypeWithADropIsNotReported(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var src = src(tmp);
        var main = src.resolve("main.at");
        var instance = mb.bind("instance", mb.as(mb.as(mb.str("X"), mb.typesString()), mb.scopeUse("canary")));
        Helpers.writeModule(
                main,
                TList.of(
                        mb.bind("canary", mb.lower(makeCanaryInstance(mb, "Canary", "dropped"))),
                        instance,
                        log(e, e.s("after"))));
        var cacheDir = tmp.resolve("cache");
        universeRun(cacheDir, "u", main);
        var findings = cleanOk(cacheDir, "u", src).findings();
        assertTrue(
                !findings.contains(new UniverseClean.Finding.Unused(
                        pathOf(main), instance.id().value())),
                findings::toString);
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

    private static void universeRunFailing(Path cacheDir, Path failing) {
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
        universeRunFailing(cacheDir, failing);
        assertIterableEquals(
                TList.of(new UniverseClean.Finding.Unused(
                        pathOf(src.resolve("lib.at")), libUnread.id().value())),
                cleanOk(cacheDir, "u", src).findings());
    }

    @Test
    public void test01100LibraryLetEvaluatedByAFailedCompileAndStatementsAfterItsErrorAreNotReported(@TempDir Path tmp)
            throws IOException {
        var e = new TestMbShorthand();
        var src = src(tmp);
        var libUnread = e.let("x", e.s("lib unread"));
        var inFunc = e.let("y", e.v("missing"));
        var after = e.let("after", e.s("after the error"));
        var afterUse = e.v("after");
        Helpers.writeModule(
                src.resolve("lib.at"),
                TList.of(
                        libUnread,
                        e.ret(libStaged(e, constFuncDeclaration(e), implBody(e, e.seq(inFunc, after, afterUse))))));
        var failing = src.resolve("failing.at");
        Helpers.writeModule(
                failing, TList.of(e.let("f", e.importLocal("v", "lib.at")), log(e, e.call(e.v("f"), e.s("called")))));
        var cacheDir = tmp.resolve("cache");
        universeRunFailing(cacheDir, failing);
        var lib = pathOf(src.resolve("lib.at"));
        assertIterableEquals(
                TList.of(new UniverseClean.Finding.Unused(lib, libUnread.id().value())),
                cleanOk(cacheDir, "u", src).findings());
    }

    private static SourceExpr implBody(TestMbShorthand e, SourceExpr staged) {
        return e.call(
                e.evalBuiltin("const_eval"),
                e.rec(
                        e.p("xx", e.fld(e.v("arg"), "xx")),
                        e.p("loc", e.fld(e.v("arg"), "loc")),
                        e.p("staged", e.stage(staged))));
    }

    private static SourceExpr constFuncDeclaration(TestMbShorthand e) {
        return e.callM(e.v("d"), "const_func", e.s("f"));
    }

    private static SourceExpr libStaged(TestMbShorthand e, SourceExpr declaration, SourceExpr implBody) {
        return e.lower(e.seq(
                e.let("d", e.define()),
                e.let("f", declaration),
                e.callM(
                        e.v("f"),
                        "impl",
                        e.rec(
                                e.p("impl_body", e.stage(implBody)),
                                e.p("exception_type", e.mb.optNoneType()),
                                e.p("description", e.optNone(e.mb.typesString())))),
                e.finish(e.v("d")),
                e.ret(e.fld(e.v("f"), "func"))));
    }

    @Test
    public void test01200UntakenConstBranchWithoutBindingsIsReportedOnce(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var src = src(tmp);
        var body = e.seq(log(e, e.s("one")), log(e, e.s("two")));
        var main = src.resolve("main.at");
        Helpers.writeModule(main, TList.of(e.ifOnly(e.b(false), body), log(e, e.s("after"))));
        var cacheDir = tmp.resolve("cache");
        universeRun(cacheDir, "u", main);
        assertIterableEquals(
                TList.of(new UniverseClean.Finding.Dead(pathOf(main), body.id().value())),
                cleanOk(cacheDir, "u", src).findings());
    }

    @Test
    public void test01300NeverTakenMatchArmIsReported(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var src = src(tmp);
        var none = log(e, e.s("none"));
        var main = src.resolve("main.at");
        Helpers.writeModule(
                main,
                TList.of(e.matchOf(
                        e.lower(e.optSome(e.mb.typesString(), e.s("x"))),
                        "p",
                        e.p("some", log(e, e.v("p"))),
                        e.p("none", none))));
        var cacheDir = tmp.resolve("cache");
        universeRun(cacheDir, "u", main);
        assertIterableEquals(
                TList.of(new UniverseClean.Finding.Dead(pathOf(main), none.id().value())),
                cleanOk(cacheDir, "u", src).findings());
    }

    @Test
    public void test01400NestedNeverEvaluatedSitesCollapseIntoTheOutermost(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var src = src(tmp);
        var outer = e.seq(
                e.ifElse(
                        e.b(true),
                        e.seq(e.let("z", e.s("z")), log(e, e.v("z"))),
                        e.seq(log(e, e.s("else")), log(e, e.s("else again")))),
                e.matchOf(
                        e.optNone(e.mb.typesString()),
                        "p",
                        e.p("some", log(e, e.v("p"))),
                        e.p("none", log(e, e.s("n")))),
                log(e, e.s("last")));
        var main = src.resolve("main.at");
        Helpers.writeModule(main, TList.of(e.ifOnly(e.b(false), outer), log(e, e.s("after"))));
        var cacheDir = tmp.resolve("cache");
        universeRun(cacheDir, "u", main);
        assertIterableEquals(
                TList.of(new UniverseClean.Finding.Dead(pathOf(main), outer.id().value())),
                cleanOk(cacheDir, "u", src).findings());
    }

    @Test
    public void test01500LibraryStatementReachedOnlyThroughAnImporterCounts(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var src = src(tmp);
        var branch = e.ifOnly(e.b(true), log(e, e.s("in the library")));
        var result = e.ret(e.s("r"));
        var body = e.seq(branch, result);
        var libDeclaration = constFuncDeclaration(e);
        Helpers.writeModule(src.resolve("lib.at"), TList.of(e.ret(libStaged(e, libDeclaration, implBody(e, body)))));
        var calling = src.resolve("calling.at");
        Helpers.writeModule(
                calling, TList.of(e.let("f", e.importLocal("v", "lib.at")), log(e, e.call(e.v("f"), e.s("called")))));
        var importing = src.resolve("importing.at");
        Helpers.writeModule(importing, TList.of(e.importLocal("v", "lib.at"), log(e, e.s("not called"))));
        var cacheDir = tmp.resolve("cache");
        universeRun(cacheDir, "calling", calling, importing);
        universeRun(cacheDir, "importing", importing);
        assertIterableEquals(TList.of(), cleanOk(cacheDir, "calling", src).findings());
        var lib = pathOf(src.resolve("lib.at"));
        assertIterableEquals(
                TList.of(
                        new UniverseClean.Finding.Unreachable(pathOf(calling)),
                        new UniverseClean.Finding.Uncalled(
                                lib, libDeclaration.id().value())),
                cleanOk(cacheDir, "importing", src).findings());
    }

    @Test
    public void test01550UncalledLibraryFunctionIsOneFindingAtItsDeclaration(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var src = src(tmp);
        var calledBody =
                e.seq(e.let("a", e.s("called a")), log(e, e.v("a")), log(e, e.s("called b")), e.ret(e.s("called")));
        var uncalledBody = e.seq(
                e.let("a", e.s("uncalled a")),
                log(e, e.v("a")),
                e.ifOnly(e.b(true), log(e, e.s("uncalled b"))),
                e.ret(e.s("uncalled")));
        var uncalledDeclaration = constFuncDeclaration(e);
        Helpers.writeModule(
                src.resolve("called.at"),
                TList.of(e.ret(libStaged(e, constFuncDeclaration(e), implBody(e, calledBody)))));
        Helpers.writeModule(
                src.resolve("uncalled.at"),
                TList.of(e.ret(libStaged(e, uncalledDeclaration, implBody(e, uncalledBody)))));
        var main = src.resolve("main.at");
        Helpers.writeModule(
                main,
                TList.of(
                        e.let("called", e.importLocal("v", "called.at")),
                        e.importLocal("v", "uncalled.at"),
                        log(e, e.call(e.v("called"), e.s("arg")))));
        var cacheDir = tmp.resolve("cache");
        universeRun(cacheDir, "u", main);
        assertIterableEquals(
                TList.of(new UniverseClean.Finding.Uncalled(
                        pathOf(src.resolve("uncalled.at")),
                        uncalledDeclaration.id().value())),
                cleanOk(cacheDir, "u", src).findings());
    }

    @Test
    public void test01600StatementsEvaluatedByAFailedCompileAreNotReported(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var src = src(tmp);
        Helpers.writeModule(
                src.resolve("lib.at"),
                TList.of(e.ret(libStaged(
                        e,
                        constFuncDeclaration(e),
                        implBody(e, e.seq(e.ifOnly(e.b(true), log(e, e.v("missing"))), e.ret(e.s("r"))))))));
        var failing = src.resolve("failing.at");
        Helpers.writeModule(
                failing, TList.of(e.let("f", e.importLocal("v", "lib.at")), log(e, e.call(e.v("f"), e.s("called")))));
        var cacheDir = tmp.resolve("cache");
        universeRunFailing(cacheDir, failing);
        assertIterableEquals(TList.of(), cleanOk(cacheDir, "u", src).findings());
    }

    private static SourceExpr unusedDeclaration(TestMbShorthand e) {
        return e.defFunc(e.v("d"), "unused");
    }

    private static SourceExpr twoFunctions(
            TestMbShorthand e, SourceExpr usedBody, SourceExpr unusedDeclaration, SourceExpr unusedBody) {
        return e.lower(e.seq(
                e.let("d", e.define()),
                e.let("used", e.defFunc(e.v("d"), "used")),
                e.funcImpl(
                        e.v("used"),
                        e.mb.tupleOf(),
                        e.retSome(e.mb.typesString()),
                        e.mb.optNoneType(),
                        e.stage(usedBody)),
                e.let("unused", unusedDeclaration),
                e.funcImpl(
                        e.v("unused"),
                        e.mb.tupleOf(),
                        e.retSome(e.mb.typesString()),
                        e.mb.optNoneType(),
                        e.stage(unusedBody)),
                e.finish(e.v("d")),
                e.ret(e.fld(e.v("used"), "func"))));
    }

    @Test
    public void test01700UncalledSourceFunctionIsOneFindingAndACalledOneIsNone(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var src = src(tmp);
        var unusedBody = e.seq(log(e, e.s("unused")), e.ret(e.s("unused")));
        var unused = unusedDeclaration(e);
        var main = src.resolve("main.at");
        Helpers.writeModule(
                main,
                TList.of(
                        e.let(
                                "used",
                                twoFunctions(e, e.seq(log(e, e.s("used")), e.ret(e.s("used"))), unused, unusedBody)),
                        log(e, e.call(e.v("used"), e.tup()))));
        var cacheDir = tmp.resolve("cache");
        universeRun(cacheDir, "u", main);
        assertIterableEquals(
                TList.of(new UniverseClean.Finding.Uncalled(
                        pathOf(main), unused.id().value())),
                cleanOk(cacheDir, "u", src).findings());
    }

    private static SourceExpr methodHolder(TestMbShorthand e, SourceExpr unusedImpl) {
        return e.lower(e.seq(
                e.let("d", e.define()),
                e.let("obj", e.defObject(e.v("d"), "holder")),
                e.objectImpl(e.v("obj"), e.rec(e.p("out", e.strListType()))),
                e.methodImpl(
                        e.v("obj"),
                        "used",
                        e.mb.tupleOf(),
                        e.retSome(e.mb.typesString()),
                        e.mb.optNoneType(),
                        e.stage(e.seq(
                                e.push(e.fld(e.v("inner"), "out"), e.s("used")),
                                e.ret(e.join(e.fld(e.v("inner"), "out"), ","))))),
                unusedImpl,
                e.let("mk", e.defFunc(e.v("d"), "mk")),
                e.funcImpl(
                        e.v("mk"),
                        e.mb.tupleOf(),
                        e.retSome(e.fld(e.v("obj"), "type")),
                        e.mb.optNoneType(),
                        e.stage(e.call(
                                e.lower(e.fld(e.v("obj"), "new")),
                                e.rec(e.p("out", e.listNew(e.mb.typesString(), e.s("start"))))))),
                e.finish(e.v("d")),
                e.ret(e.fld(e.v("mk"), "func"))));
    }

    private static SourceExpr unusedMethodImpl(TestMbShorthand e, SourceExpr unusedBody) {
        return e.methodImpl(
                e.v("obj"), "unused", e.mb.tupleOf(), e.mb.optNoneType(), e.mb.optNoneType(), e.stage(unusedBody));
    }

    @Test
    public void test01800UncalledMethodIsOneFindingAndACalledOneIsNone(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var src = src(tmp);
        var unusedImpl = unusedMethodImpl(e, e.seq(e.push(e.fld(e.v("inner"), "out"), e.s("unused"))));
        var unusedDeclaration = MustCast.mustCast(
                        SourceExpr.Field.class,
                        MustCast.mustCast(SourceExpr.Call.class, unusedImpl.variant())
                                .func()
                                .variant())
                .base();
        var holder = methodHolder(e, unusedImpl);
        var main = src.resolve("main.at");
        Helpers.writeModule(
                main,
                TList.of(
                        e.let("mk", holder),
                        e.let("o", e.call(e.v("mk"), e.tup())),
                        log(e, e.callM(e.v("o"), "used", e.tup()))));
        var cacheDir = tmp.resolve("cache");
        universeRun(cacheDir, "u", main);
        assertIterableEquals(
                TList.of(new UniverseClean.Finding.Uncalled(
                        pathOf(main), unusedDeclaration.id().value())),
                cleanOk(cacheDir, "u", src).findings());
    }

    @Test
    public void test01900LibrarySourceFunctionCalledOnlyFromAnImporterCounts(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var src = src(tmp);
        var unusedBody = e.seq(log(e, e.s("unused")), e.ret(e.s("unused")));
        var unused = unusedDeclaration(e);
        var lib = src.resolve("lib.at");
        Helpers.writeModule(
                lib,
                TList.of(e.ret(twoFunctions(e, e.seq(log(e, e.s("used")), e.ret(e.s("used"))), unused, unusedBody))));
        var main = src.resolve("main.at");
        Helpers.writeModule(
                main, TList.of(e.let("used", e.importLocal("v", "lib.at")), log(e, e.call(e.v("used"), e.tup()))));
        var cacheDir = tmp.resolve("cache");
        universeRun(cacheDir, "u", main);
        assertIterableEquals(
                TList.of(new UniverseClean.Finding.Uncalled(
                        pathOf(lib), unused.id().value())),
                cleanOk(cacheDir, "u", src).findings());
    }

    @Test
    public void test02000LibraryFunctionLogsToTheImportersRunningEvaluation(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var src = src(tmp);
        var lib = src.resolve("lib.at");
        Helpers.writeModule(
                lib,
                TList.of(e.ret(twoFunctions(
                        e,
                        e.seq(log(e, e.s("lib used")), e.ret(e.s("used"))),
                        unusedDeclaration(e),
                        e.seq(log(e, e.s("lib unused")), e.ret(e.s("unused")))))));
        var main = src.resolve("main.at");
        Helpers.writeModule(
                main,
                TList.of(
                        e.let(
                                "used",
                                e.lower(e.seq(
                                        e.let("staged", e.importLocal("v", "lib.at")),
                                        log(e, e.call(e.v("staged"), e.tup())),
                                        e.ret(e.v("staged"))))),
                        log(e, e.call(e.v("used"), e.tup()))));
        var logs = new TList<String>();
        for (var entry : Helpers.compileOk(main, tmp.resolve("cache")).logs()) logs.add(entry.message());
        assertIterableEquals(TList.of("lib used", "used", "lib used", "used"), logs);
    }

    @Test
    public void test02100GeneratedCodeWritesNoStaticFieldAfterLoad(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var src = src(tmp);
        var main = src.resolve("main.at");
        Helpers.writeModule(
                main,
                TList.of(
                        e.let(
                                "mk",
                                methodHolder(
                                        e,
                                        unusedMethodImpl(e, e.seq(e.push(e.fld(e.v("inner"), "out"), e.s("unused")))))),
                        e.let("o", e.call(e.v("mk"), e.tup())),
                        log(e, e.callM(e.v("o"), "used", e.tup())),
                        e.let(
                                "used",
                                twoFunctions(
                                        e,
                                        e.seq(log(e, e.s("used")), e.ret(e.s("used"))),
                                        unusedDeclaration(e),
                                        e.seq(log(e, e.s("unused")), e.ret(e.s("unused"))))),
                        log(e, e.call(e.v("used"), e.tup()))));
        try (var cache = new CacheReal(tmp.resolve("cache"))) {
            var gx = Helpers.newGxReal(cache);
            gx.captureBytecode = true;
            var compiled = T0261CacheConcurrentCompileTest.expectOk(
                    Helpers.compile(gx, new SourceSpecAbsolute.Local(pathOf(main))));
            var writes = new TList<String>();
            for (var entry : compiled.bytecode().entrySet()) {
                var node = new ClassNode();
                new ClassReader(entry.getValue()).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                for (var method : node.methods) {
                    if (method.name.equals("<clinit>")) continue;
                    for (var insn : method.instructions) {
                        if (insn.getOpcode() == Opcodes.PUTSTATIC) {
                            writes.add(entry.getKey() + "." + method.name + " writes "
                                    + MustCast.mustCast(FieldInsnNode.class, insn).name);
                        }
                    }
                }
            }
            assertTrue(compiled.bytecode().size() > 2, compiled.bytecode().keySet()::toString);
            assertIterableEquals(TList.of(), writes);
        }
    }

    private static SourceExpr stagedFunctionDeclaration(TestMbShorthand e) {
        return e.defFunc(e.v("d"), "f");
    }

    private static SourceExpr stagedFunction(
            TestMbShorthand e, SourceExpr stagedValue, SourceExpr declaration, SourceExpr body) {
        return e.lower(e.seq(
                e.let("s", stagedValue),
                e.let("d", e.define()),
                e.let("fb", declaration),
                e.funcImpl(e.v("fb"), e.mb.tupleOf(), e.retSome(e.mb.typesString()), e.mb.optNoneType(), e.stage(body)),
                e.finish(e.v("d")),
                e.ret(e.fld(e.v("fb"), "func"))));
    }

    @Test
    public void test02200SplicedConstantStageIsEvaluatedAtTheSpliceAndAtItsOwnNodes(@TempDir Path tmp)
            throws IOException {
        var e = new TestMbShorthand();
        var src = src(tmp);
        var dead = log(e, e.s("spliced dead"));
        var main = src.resolve("main.at");
        Helpers.writeModule(
                main,
                TList.of(
                        e.let(
                                "f",
                                stagedFunction(
                                        e,
                                        e.stage(e.seq(log(e, e.s("spliced a")), e.ifOnly(e.b(false), dead))),
                                        stagedFunctionDeclaration(e),
                                        e.seq(e.lowerV("s"), e.ret(e.s("r"))))),
                        log(e, e.call(e.v("f"), e.tup()))));
        var cacheDir = tmp.resolve("cache");
        universeRun(cacheDir, "u", main);
        assertIterableEquals(
                TList.of(new UniverseClean.Finding.Dead(pathOf(main), dead.id().value())),
                cleanOk(cacheDir, "u", src).findings());
    }

    @Test
    public void test02300ModuleRootSpliceIsEvaluated(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var src = src(tmp);
        var main = src.resolve("main.at");
        Helpers.writeModule(
                main,
                TList.of(
                        e.lower(e.stage(e.seq(log(e, e.s("spliced a")), log(e, e.s("spliced b"))))),
                        log(e, e.s("after"))));
        var cacheDir = tmp.resolve("cache");
        universeRun(cacheDir, "u", main);
        assertIterableEquals(TList.of(), cleanOk(cacheDir, "u", src).findings());
    }

    @Test
    public void test02400SpliceInsideASplicedStageIsEvaluated(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var src = src(tmp);
        var main = src.resolve("main.at");
        Helpers.writeModule(
                main,
                TList.of(
                        e.let(
                                "f",
                                stagedFunction(
                                        e,
                                        e.seq(
                                                e.let("inner", e.stage(e.seq(log(e, e.s("inner a"))))),
                                                e.ret(e.stage(e.seq(e.lowerV("inner"), log(e, e.s("outer b")))))),
                                        stagedFunctionDeclaration(e),
                                        e.seq(e.lowerV("s"), e.ret(e.s("r"))))),
                        log(e, e.call(e.v("f"), e.tup()))));
        var cacheDir = tmp.resolve("cache");
        universeRun(cacheDir, "u", main);
        assertIterableEquals(TList.of(), cleanOk(cacheDir, "u", src).findings());
    }

    @Test
    public void test02500SplicedFunctionIsCalledAtTheSplice(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var src = src(tmp);
        var calledMain = src.resolve("called.at");
        Helpers.writeModule(
                calledMain,
                TList.of(
                        e.let(
                                "f",
                                stagedFunction(
                                        e,
                                        e.stage(e.seq(log(e, e.s("spliced")), e.ret(e.s("r")))),
                                        stagedFunctionDeclaration(e),
                                        e.lowerV("s"))),
                        log(e, e.call(e.v("f"), e.tup()))));
        var uncalledDeclaration = stagedFunctionDeclaration(e);
        var uncalledMain = src.resolve("uncalled.at");
        Helpers.writeModule(
                uncalledMain,
                TList.of(
                        stagedFunction(
                                e,
                                e.stage(e.seq(log(e, e.s("spliced")), e.ret(e.s("r")))),
                                uncalledDeclaration,
                                e.lowerV("s")),
                        log(e, e.s("after"))));
        var cacheDir = tmp.resolve("cache");
        universeRun(cacheDir, "u", calledMain, uncalledMain);
        assertIterableEquals(
                TList.of(new UniverseClean.Finding.Uncalled(
                        pathOf(uncalledMain), uncalledDeclaration.id().value())),
                cleanOk(cacheDir, "u", src).findings());
    }

    @Test
    public void test02600GraftStatementIsEvaluated(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var src = src(tmp);
        Helpers.writeModule(
                src.resolve("lib.at"),
                TList.of(e.ret(libStaged(
                        e,
                        constFuncDeclaration(e),
                        implBody(e, e.seq(e.mb.graft(e.fld(e.v("arg"), "argument")), e.ret(e.s("r"))))))));
        var main = src.resolve("main.at");
        Helpers.writeModule(
                main, TList.of(e.let("f", e.importLocal("v", "lib.at")), log(e, e.call(e.v("f"), e.s("called")))));
        var cacheDir = tmp.resolve("cache");
        universeRun(cacheDir, "u", main);
        assertIterableEquals(TList.of(), cleanOk(cacheDir, "u", src).findings());
    }

    @Test
    public void test02700SplicedImportOverrideIsEvaluatedAndApplies(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var src = src(tmp);
        Helpers.writeModule(src.resolve("lib.at"), TList.of(e.ret(e.s("lib"))));
        Helpers.writeModule(src.resolve("other.at"), TList.of(e.ret(e.s("other"))));
        var redirect = e.seq(e.ret(e.call(
                e.mb.builtin("source", "request"),
                e.rec(
                        e.p("spec", e.mb.as(e.mb.sourceLocal(e.s("other.at")), e.mb.builtin("types", "source_spec"))),
                        e.p("headers", e.fld(e.v("arg"), "headers"))))));
        var main = src.resolve("main.at");
        Helpers.writeModule(
                main, TList.of(e.lower(e.stage(e.mb.importOverride(redirect))), log(e, e.importLocal("v", "lib.at"))));
        var cacheDir = tmp.resolve("cache");
        var logs = new TList<String>();
        for (var entry : Helpers.compileOk(main, cacheDir).logs()) logs.add(entry.message());
        assertIterableEquals(TList.of("other"), logs);
        universeRun(cacheDir, "u", main);
        assertIterableEquals(
                TList.of(new UniverseClean.Finding.Unreachable(pathOf(src.resolve("lib.at")))),
                cleanOk(cacheDir, "u", src).findings());
    }

    private static SourceExpr callFunc(TestMbShorthand e, String builder) {
        return e.call(e.lower(e.fld(e.v(builder), "func")), e.tup());
    }

    private static SourceExpr stringFunction(TestMbShorthand e, String builder, SourceExpr body) {
        return e.funcImpl(
                e.v(builder), e.mb.tupleOf(), e.retSome(e.mb.typesString()), e.mb.optNoneType(), e.stage(body));
    }

    @Test
    public void test02800FunctionOnlyCalledByItselfIsReported(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var src = src(tmp);
        var recursive = e.defFunc(e.v("d"), "recursive");
        var main = src.resolve("main.at");
        Helpers.writeModule(
                main,
                TList.of(
                        e.let(
                                "used",
                                e.lower(e.seq(
                                        e.let("d", e.define()),
                                        e.let("used", e.defFunc(e.v("d"), "used")),
                                        stringFunction(e, "used", e.seq(e.ret(e.s("used")))),
                                        e.let("recursive", recursive),
                                        stringFunction(
                                                e,
                                                "recursive",
                                                e.seq(log(e, e.s("again")), e.ret(callFunc(e, "recursive")))),
                                        e.finish(e.v("d")),
                                        e.ret(e.fld(e.v("used"), "func"))))),
                        log(e, e.call(e.v("used"), e.tup()))));
        var cacheDir = tmp.resolve("cache");
        universeRun(cacheDir, "u", main);
        assertIterableEquals(
                TList.of(new UniverseClean.Finding.Uncalled(
                        pathOf(main), recursive.id().value())),
                cleanOk(cacheDir, "u", src).findings());
    }

    @Test
    public void test02900FunctionOnlyCalledFromAnUncalledFunctionIsReportedWithIt(@TempDir Path tmp)
            throws IOException {
        var e = new TestMbShorthand();
        var src = src(tmp);
        var inner = e.defFunc(e.v("d"), "inner");
        var outer = e.defFunc(e.v("d"), "outer");
        var main = src.resolve("main.at");
        Helpers.writeModule(
                main,
                TList.of(
                        e.let(
                                "used",
                                e.lower(e.seq(
                                        e.let("d", e.define()),
                                        e.let("used", e.defFunc(e.v("d"), "used")),
                                        stringFunction(e, "used", e.seq(e.ret(e.s("used")))),
                                        e.let("inner", inner),
                                        stringFunction(e, "inner", e.seq(log(e, e.s("inner")), e.ret(e.s("inner")))),
                                        e.let("outer", outer),
                                        stringFunction(
                                                e, "outer", e.seq(log(e, e.s("outer")), e.ret(callFunc(e, "inner")))),
                                        e.finish(e.v("d")),
                                        e.ret(e.fld(e.v("used"), "func"))))),
                        log(e, e.call(e.v("used"), e.tup()))));
        var cacheDir = tmp.resolve("cache");
        universeRun(cacheDir, "u", main);
        assertIterableEquals(
                TList.of(
                        new UniverseClean.Finding.Uncalled(
                                pathOf(main), inner.id().value()),
                        new UniverseClean.Finding.Uncalled(
                                pathOf(main), outer.id().value())),
                cleanOk(cacheDir, "u", src).findings());
    }

    private static SourceExpr exportedFunctions(
            TestMbShorthand e, SourceExpr usedBody, SourceExpr unusedDeclaration, SourceExpr unusedBody) {
        return e.lower(e.seq(
                e.let("d", e.define()),
                e.let("used", e.defFunc(e.v("d"), "used")),
                stringFunction(e, "used", usedBody),
                e.let("unused", unusedDeclaration),
                stringFunction(e, "unused", unusedBody),
                e.finish(e.v("d")),
                e.ret(e.rec(e.p("used", e.fld(e.v("used"), "func")), e.p("unused", e.fld(e.v("unused"), "func"))))));
    }

    @Test
    public void test03000ExportedFunctionNoImporterCallsIsReported(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var src = src(tmp);
        var unusedBody = e.seq(log(e, e.s("unused")), e.ret(e.s("unused")));
        var unused = unusedDeclaration(e);
        var lib = src.resolve("lib.at");
        Helpers.writeModule(lib, TList.of(e.ret(exportedFunctions(e, e.seq(e.ret(e.s("used"))), unused, unusedBody))));
        var main = src.resolve("main.at");
        Helpers.writeModule(
                main,
                TList.of(
                        e.let("lib", e.importLocal("v", "lib.at")),
                        log(e, e.call(e.fld(e.v("lib"), "used"), e.tup()))));
        var cacheDir = tmp.resolve("cache");
        universeRun(cacheDir, "u", main);
        assertIterableEquals(
                TList.of(new UniverseClean.Finding.Uncalled(
                        pathOf(lib), unused.id().value())),
                cleanOk(cacheDir, "u", src).findings());
    }

    @Test
    public void test03100FunctionCalledThroughAConstRecordIsNotReported(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var src = src(tmp);
        var unusedBody = e.seq(log(e, e.s("unused")), e.ret(e.s("unused")));
        var unused = unusedDeclaration(e);
        var main = src.resolve("main.at");
        Helpers.writeModule(
                main,
                TList.of(
                        e.let("fs", exportedFunctions(e, e.seq(e.ret(e.s("used"))), unused, unusedBody)),
                        e.let("holder", e.rec(e.p("inner", e.rec(e.p("f", e.fld(e.v("fs"), "used")))))),
                        log(e, e.call(e.fld(e.v("holder"), "inner", "f"), e.tup()))));
        var cacheDir = tmp.resolve("cache");
        universeRun(cacheDir, "u", main);
        assertIterableEquals(
                TList.of(new UniverseClean.Finding.Uncalled(
                        pathOf(main), unused.id().value())),
                cleanOk(cacheDir, "u", src).findings());
    }

    private static SourceExpr interfaceMethod(TestMbShorthand e, String name) {
        return e.callM(
                e.v("iface"),
                "func",
                e.rec(
                        e.p("name", e.s(name)),
                        e.p("arg", e.rec(e.p("label", e.mb.typesString()))),
                        e.p("ret", e.retSome(e.mb.typesString())),
                        e.p("exception_type", e.mb.optNoneType())));
    }

    @Test
    public void test03200InterfaceMethodNeverCalledIsOneFindingAndCalledImplsAreChecked(@TempDir Path tmp)
            throws IOException {
        var e = new TestMbShorthand();
        var src = src(tmp);
        var uncalledMethod = interfaceMethod(e, "uncalled");
        var dead = log(e, e.s("dead"));
        var lib = e.lower(e.seq(
                e.let("d", e.define()),
                e.let("iface", e.callM0(e.v("d"), "interface")),
                e.interfaceImpl(e.v("iface")),
                interfaceMethod(e, "called"),
                uncalledMethod,
                e.let("counter", e.defObject(e.v("d"), "counter")),
                e.objectImpl(e.v("counter"), e.mb.typesInt()),
                e.implInterface(
                        e.v("counter"),
                        e.fld(e.v("iface"), "type"),
                        e.p(
                                "called",
                                e.seq(
                                        e.ifOnly(e.b(false), dead),
                                        e.ret(e.cat(e.fld(e.v("arg"), "label"), e.toStr(e.v("inner")))))),
                        e.p("uncalled", e.seq(log(e, e.s("uncalled impl")), e.ret(e.fld(e.v("arg"), "label"))))),
                e.finish(e.v("d")),
                e.ret(e.rec(e.p("make", e.fld(e.v("counter"), "new")), e.p("iface_t", e.fld(e.v("iface"), "type"))))));
        var main = src.resolve("main.at");
        Helpers.writeModule(
                main,
                TList.of(
                        e.let("lib", lib),
                        e.let("c", e.call(e.fld(e.v("lib"), "make"), e.intOf(7))),
                        log(
                                e,
                                e.call(
                                        e.fld(e.v("lib"), "iface_t", "called"),
                                        e.rec(e.p("self", e.v("c")), e.p("label", e.s("x")))))));
        var cacheDir = tmp.resolve("cache");
        universeRun(cacheDir, "u", main);
        assertIterableEquals(
                TList.of(
                        new UniverseClean.Finding.UncalledInterfaceMethod(
                                pathOf(main), uncalledMethod.id().value()),
                        new UniverseClean.Finding.Dead(pathOf(main), dead.id().value())),
                cleanOk(cacheDir, "u", src).findings());
    }

    @Test
    public void test03300CompilerDefinedInterfaceImplIsNotReported(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var src = src(tmp);
        var main = src.resolve("main.at");
        Helpers.writeModule(
                main,
                TList.of(log(
                        e,
                        e.lower(e.seq(
                                e.let("d", e.define()),
                                e.let("upper", e.defObject(e.v("d"), "upper")),
                                e.objectImpl(e.v("upper"), mb.typesString()),
                                e.implInterface(
                                        e.v("upper"),
                                        mb.evalAspectConsumeDynamic(),
                                        e.p(
                                                "to_dynamic",
                                                mb.delegateAspect(
                                                        mb.typesString(),
                                                        mb.evalAspectConsumeDynamic(),
                                                        "to_dynamic",
                                                        "xx",
                                                        "loc",
                                                        "cv"))),
                                e.finish(e.v("d")),
                                e.ret(e.s("defined")))))));
        var cacheDir = tmp.resolve("cache");
        universeRun(cacheDir, "u", main);
        assertIterableEquals(TList.of(), cleanOk(cacheDir, "u", src).findings());
    }

    @Test
    public void test03400ErrorInAnIfConditionLeavesItsBodyUnreported(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var src = src(tmp);
        Helpers.writeModule(
                src.resolve("lib.at"),
                TList.of(e.ret(libStaged(
                        e,
                        constFuncDeclaration(e),
                        implBody(
                                e,
                                e.seq(
                                        e.ifOnly(e.v("missing"), log(e, e.s("required body"))),
                                        log(e, e.s("after the if")),
                                        e.ret(e.s("r"))))))));
        var failing = src.resolve("failing.at");
        Helpers.writeModule(
                failing, TList.of(e.let("f", e.importLocal("v", "lib.at")), log(e, e.call(e.v("f"), e.s("called")))));
        var cacheDir = tmp.resolve("cache");
        universeRunFailing(cacheDir, failing);
        assertIterableEquals(TList.of(), cleanOk(cacheDir, "u", src).findings());
    }

    @Test
    public void test03500ParameterBindingErrorIsLocatedAtTheDeclaration() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var refusing = mb.call(
                mb.lower(makeCanaryConstructor(
                        mb,
                        "Refusing",
                        "dropped",
                        mb.call(
                                mb.field(mb.call(mb.typesEresult(), mb.evalBinding()), mb.str("err")),
                                mb.tupleOf(mb.field(mb.scopeUse("arg"), mb.str("loc")), mb.str("refused"))),
                        TList.of(),
                        Opt.none(),
                        mb.tupleOf(),
                        Opt.none(),
                        Opt.none())),
                mb.tupleOf());
        var declaration = e.defFunc(e.v("d"), "takes");
        var modules = new TMap<String, SourceModule>();
        modules.put(
                "main",
                new SourceModule.V1(TList.of(
                        e.let(
                                "m",
                                e.lower(e.seq(
                                        e.let("refusing", refusing),
                                        e.let("d", e.define()),
                                        e.let("takes", declaration),
                                        e.funcImpl(
                                                e.v("takes"),
                                                e.v("refusing"),
                                                e.retSome(mb.typesString()),
                                                mb.optNoneType(),
                                                e.stage(e.seq(e.ret(e.s("taken"))))),
                                        e.finish(e.v("d")),
                                        e.ret(e.rec(
                                                e.p("takes", e.fld(e.v("takes"), "func")),
                                                e.p("refusing", e.v("refusing"))))))),
                        log(
                                e,
                                e.call(
                                        e.fld(e.v("m"), "takes"),
                                        mb.as(mb.as(e.s("X"), mb.typesString()), e.fld(e.v("m"), "refusing")))))));
        var errs = switch (Helpers.compile(Helpers.newGx(modules), new SourceSpecAbsolute.Virtual("main"))) {
            case Result.Ok<Compile.CompileResult, TList<ExprErr>> result ->
                throw new AssertionError("expected the parameter binding to fail");
            case Result.Err<Compile.CompileResult, TList<ExprErr>> result -> result.error();
        };
        assertEquals(1, errs.size(), () -> "expected one error; got: " + errs);
        assertEquals(declaration.id().value(), errs.get(0).loc().expr().optUnwrap(), () -> "got: " + errs);
    }
}
