package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertTrue;

import compilerxyz.main.eval.ExprErr;
import compilerxyz.main.langhelp.Compile;
import compilerxyz.main.langhelp.cache.CacheReal;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.ProcessSpawn;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public final class T0297ExecNixpkgsTest {
    private static String run(Path cwd, String... argv) throws IOException, InterruptedException {
        var process = ProcessSpawn.spawnStart(
                new ProcessBuilder(argv).directory(cwd.toFile()).redirectErrorStream(false));
        var out = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        var err = new String(process.getErrorStream().readAllBytes(), StandardCharsets.UTF_8);
        if (process.waitFor() != 0) throw new AssertionError(String.join(" ", argv) + " failed:\n" + err);
        return out;
    }

    private static Result<Compile.CompileResult, TList<ExprErr>> compile(Path cacheDir, Path entry) {
        try (var cache = new CacheReal(cacheDir)) {
            return Helpers.compile(Helpers.newGxReal(cache), new SourceSpecAbsolute.Local(entry.toString()));
        }
    }

    private static SourceExpr exec(TestMbShorthand e, String command, SourceExpr nixpkgs) {
        return e.call(
                e.mb.builtin("exec"),
                e.rec(
                        e.p("command", e.s(command)),
                        e.p("args", e.strList()),
                        e.p("env", e.mapNew(e.mb.typesString(), e.mb.typesString(), new TestMbShorthand.P[] {})),
                        e.p(
                                "files",
                                e.mapNew(
                                        e.mb.typesString(),
                                        e.call(e.mb.typesArray(), e.mb.typesByte()),
                                        new TestMbShorthand.P[] {})),
                        e.p("executables", e.strList()),
                        e.p("success_codes", e.optNone(e.listType(e.mb.typesInt()))),
                        e.p("nixpkgs", nixpkgs)));
    }

    @Test
    public void test02970RunsToolsFromAPinnedNixpkgs(@TempDir Path tmp) throws IOException, InterruptedException {
        var tree = tmp.resolve("nixpkgs");
        Files.createDirectories(tree);
        Files.writeString(tree.resolve("default.nix"), """
                { ... }: let real = import <nixpkgs> { }; in { hello = real.hello; buildEnv = real.buildEnv; }
                """);
        run(tmp, "tar", "czf", "nixpkgs.tar.gz", "nixpkgs");
        var url = "file://" + tmp.resolve("nixpkgs.tar.gz");
        var hash = run(tmp, "nix-prefetch-url", "--unpack", url).strip();
        var e = new TestMbShorthand();
        var pin = e.call(
                e.mb.builtin("exec_nixpkgs"),
                e.rec(e.p("url", e.s(url)), e.p("sha256", e.s(hash)), e.p("packages", e.strList(e.s("hello")))));
        var some = e.optSome(e.mb.builtin("types", "exec_nixpkgs"), pin);
        var main = tmp.resolve("main.at");
        T0047FileTest.writeModule(main, TList.of(e.call(e.mb.log(), e.callM0(exec(e, "hello", some), "stdout"))));
        switch (compile(tmp.resolve("cache"), main)) {
            case Result.Ok<Compile.CompileResult, TList<ExprErr>> result ->
                assertTrue(
                        result.value().logs().get(0).message().contains("Hello"),
                        result.value().logs().get(0).message());
            case Result.Err<Compile.CompileResult, TList<ExprErr>> result ->
                throw new AssertionError("compile failed: " + result.error());
        }
        var missing = tmp.resolve("missing.at");
        T0047FileTest.writeModule(missing, TList.of(e.call(e.mb.log(), e.callM0(exec(e, "sh", some), "stdout"))));
        assertTrue(compile(tmp.resolve("cache"), missing).resultIsErr(), "tools outside the pin are not on PATH");
    }
}
