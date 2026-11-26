package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.stream.JsonWriter;
import compilerxyz.main.eval.ExprErr;
import compilerxyz.main.eval.ImportRequest;
import compilerxyz.main.eval.builtin.Zbase32;
import compilerxyz.main.gen.codec.SourceModuleCodec;
import compilerxyz.main.langhelp.Compile;
import compilerxyz.main.langhelp.ImportCredentials;
import compilerxyz.main.langhelp.cache.CacheReal;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.IList;
import compilerxyz.prelude.util.IOrderedMap;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import compilerxyz.prelude.util.TOrderedMap;
import java.io.IOException;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public final class T0230ImportOverrideTest {
    private static final String HTTP_URL = "https://example.invalid/dep.at";
    private static final String HTTP_SHA = "0000000000000000000000000000000000000000000000000000000000000000";
    private static final String HTTP_KEY = "remote:http:" + HTTP_URL + "#sha256:" + HTTP_SHA + "!";

    private static SourceModule module(SourceExpr... exprs) {
        return new SourceModule.V1(TList.of(exprs));
    }

    private static SourceExpr virtual(TestMbShorthand le, String name) {
        return le.call(le.mb.builtin("source", "virtual"), le.s(name));
    }

    private static SourceExpr importVirtual(TestMbShorthand le, String name) {
        return le.mb.importExpr(le.s(name));
    }

    private static SourceExpr importHttp(TestMbShorthand le) {
        var decoded = le.call(
                le.mb.builtin("zbase32", "decode"),
                le.s(Zbase32.encode(HexFormat.of().parseHex(HTTP_SHA))));
        var hash = le.call(le.mb.builtin("source", "sha256"), decoded);
        return le.fld(
                le.mb.importRecord(
                        TList.of(new SourceExpr.RecordEntry(le.s("r"), le.mb.sourceRemote(le.s(HTTP_URL), hash)))),
                "r");
    }

    private static SourceExpr override(TestMbShorthand le, SourceExpr body) {
        return le.mb.importOverride(body);
    }

    private static SourceExpr withHeader(TestMbShorthand le, SourceExpr value) {
        return le.seq(le.ret(request(
                le,
                currentSpec(le),
                le.mapNew(le.mb.typesString(), le.mb.typesString(), le.p("Authorization", value)))));
    }

    private static SourceExpr credentialToken(TestMbShorthand le) {
        return le.fld(le.call(le.mb.builtin("import_credentials"), le.tup()), "token");
    }

    private static ImportCredentials credentials(ImportCredentials.Scope scope) {
        var values = new TOrderedMap<String, String>();
        values.put("token", "Bearer from-credentials");
        return new ImportCredentials(IOrderedMap.from(values), scope);
    }

    private static SourceExpr noHeaders(TestMbShorthand le) {
        return le.mapNew(le.mb.typesString(), le.mb.typesString());
    }

    private static SourceExpr request(TestMbShorthand le, SourceExpr spec, SourceExpr headers) {
        return le.call(le.mb.builtin("source", "request"), le.rec(le.p("spec", spec), le.p("headers", headers)));
    }

    private static SourceExpr current(TestMbShorthand le) {
        return le.v("arg");
    }

    private static SourceExpr currentSpec(TestMbShorthand le) {
        return le.fld(le.v("arg"), "spec");
    }

    private static SourceExpr dynamic(TestMbShorthand le, SourceExpr spec) {
        return le.mb.as(spec, le.mb.builtin("types", "source_spec"));
    }

    private static SourceExpr same(TestMbShorthand le, SourceExpr a, SourceExpr b) {
        return le.call(le.mb.builtin("source", "same"), le.rec(le.p("a", a), le.p("b", b)));
    }

    private static SourceExpr redirect(TestMbShorthand le, SourceExpr from, SourceExpr to) {
        return le.seq(
                le.ifOnly(
                        same(le, currentSpec(le), from),
                        le.ret(request(le, dynamic(le, to), le.fld(le.v("arg"), "headers")))),
                le.ret(current(le)));
    }

    private static SourceExpr log(TestMbShorthand le, SourceExpr value) {
        return le.call(le.mb.log(), value);
    }

    private static TList<String> messages(Compile.CompileResult result) {
        var out = new TList<String>();
        for (var entry : result.logs()) out.add(entry.message());
        return out;
    }

    private static Compile.CompileResult expectOk(Result<Compile.CompileResult, TList<ExprErr>> res) {
        Result.Ok<Compile.CompileResult, TList<ExprErr>> ok;
        switch (res) {
            case Result.Ok<Compile.CompileResult, TList<ExprErr>> result -> ok = result;
            case Result.Err<Compile.CompileResult, TList<ExprErr>> result ->
                throw new AssertionError("compile failed: " + res);
        }
        return ok.value();
    }

    private static TList<ExprErr> expectErr(Result<Compile.CompileResult, TList<ExprErr>> res) {
        Result.Err<Compile.CompileResult, TList<ExprErr>> err;
        switch (res) {
            case Result.Ok<Compile.CompileResult, TList<ExprErr>> result ->
                throw new AssertionError("compile succeeded");
            case Result.Err<Compile.CompileResult, TList<ExprErr>> result -> err = result;
        }
        return err.error();
    }

    private static ImportRequest requestFor(Helpers.GxAndArtifacts gxa, String specKey) {
        for (var request : gxa.sources().requests) {
            if (request.spec().sourceSpecAbsoluteSpecKey().equals(specKey)) return request;
        }
        throw new AssertionError("no request for " + specKey + " in " + gxa.sources().requests);
    }

    private static boolean mentions(TList<ExprErr> errors, String text) {
        for (var err : errors) {
            for (var sub : err.errors()) {
                if (sub.exprSubErrMessage().contains(text)) return true;
            }
        }
        return false;
    }

    @Test
    public void test00100TransitiveRedirectAfterStatement() {
        var le = new TestMbShorthand();
        var modules = new TMap<String, SourceModule>();
        modules.put("dep", module(le.ret(le.s("dep"))));
        modules.put("dep2", module(le.ret(le.s("dep2"))));
        modules.put("mid", module(le.ret(importVirtual(le, "dep"))));
        modules.put(
                "main",
                module(
                        log(le, importVirtual(le, "dep")),
                        override(le, redirect(le, virtual(le, "dep"), virtual(le, "dep2"))),
                        log(le, importVirtual(le, "mid")),
                        log(le, importVirtual(le, "dep"))));
        var gxa = Helpers.newGxWithArtifacts(modules);
        var ok = expectOk(Helpers.compile(gxa.gx(), new SourceSpecAbsolute.Virtual("main")));
        assertIterableEquals(TList.of("dep", "dep2", "dep2"), messages(ok));
    }

    @Test
    public void test00120BlockEndsOverride() {
        var le = new TestMbShorthand();
        var modules = new TMap<String, SourceModule>();
        modules.put("dep", module(le.ret(le.s("dep"))));
        modules.put("dep2", module(le.ret(le.s("dep2"))));
        modules.put(
                "main",
                module(
                        le.seq(
                                override(le, redirect(le, virtual(le, "dep"), virtual(le, "dep2"))),
                                log(le, importVirtual(le, "dep"))),
                        log(le, importVirtual(le, "dep"))));
        var gxa = Helpers.newGxWithArtifacts(modules);
        var ok = expectOk(Helpers.compile(gxa.gx(), new SourceSpecAbsolute.Virtual("main")));
        assertIterableEquals(TList.of("dep2", "dep"), messages(ok));
    }

    @Test
    public void test00150MatchOnSpecVariant() {
        var le = new TestMbShorthand();
        var modules = new TMap<String, SourceModule>();
        modules.put("dep", module(le.ret(le.s("dep"))));
        modules.put("dep2", module(le.ret(le.s("dep2"))));
        modules.put(
                "main",
                module(
                        override(
                                le,
                                le.seq(le.matchOf(
                                        currentSpec(le),
                                        "s",
                                        le.p(
                                                "virtual",
                                                le.ifElse(
                                                        le.mb.operatorEq(le.fld(le.v("s"), "name"), le.s("dep")),
                                                        le.ret(
                                                                request(
                                                                        le,
                                                                        dynamic(le, virtual(le, "dep2")),
                                                                        noHeaders(le))),
                                                        le.ret(current(le)))),
                                        le.p("local", le.ret(current(le))),
                                        le.p("remote", le.ret(current(le)))))),
                        log(le, importVirtual(le, "dep"))));
        var gxa = Helpers.newGxWithArtifacts(modules);
        var ok = expectOk(Helpers.compile(gxa.gx(), new SourceSpecAbsolute.Virtual("main")));
        assertIterableEquals(TList.of("dep2"), messages(ok));
    }

    @Test
    public void test00200OuterSeesInnerResultAndWins() {
        var le = new TestMbShorthand();
        var modules = new TMap<String, SourceModule>();
        modules.put("dep", module(le.ret(le.s("dep"))));
        modules.put("dep2", module(le.ret(le.s("dep2"))));
        modules.put("dep3", module(le.ret(le.s("dep3"))));
        modules.put(
                "mid",
                module(
                        override(le, redirect(le, virtual(le, "dep"), virtual(le, "dep3"))),
                        le.ret(importVirtual(le, "dep"))));
        modules.put(
                "main",
                module(
                        log(le, importVirtual(le, "mid")),
                        override(le, redirect(le, virtual(le, "dep3"), virtual(le, "dep2"))),
                        log(le, importVirtual(le, "mid"))));
        var gxa = Helpers.newGxWithArtifacts(modules);
        var ok = expectOk(Helpers.compile(gxa.gx(), new SourceSpecAbsolute.Virtual("main")));
        assertIterableEquals(TList.of("dep3", "dep2"), messages(ok));
    }

    @Test
    public void test00250LaterStatementRunsFirst() {
        var le = new TestMbShorthand();
        var modules = new TMap<String, SourceModule>();
        modules.put("dep", module(le.ret(le.s("dep"))));
        modules.put("dep2", module(le.ret(le.s("dep2"))));
        modules.put("dep3", module(le.ret(le.s("dep3"))));
        modules.put(
                "main",
                module(
                        override(le, redirect(le, virtual(le, "dep2"), virtual(le, "dep3"))),
                        log(le, importVirtual(le, "dep")),
                        override(le, redirect(le, virtual(le, "dep"), virtual(le, "dep2"))),
                        log(le, importVirtual(le, "dep"))));
        var gxa = Helpers.newGxWithArtifacts(modules);
        var ok = expectOk(Helpers.compile(gxa.gx(), new SourceSpecAbsolute.Virtual("main")));
        assertIterableEquals(TList.of("dep", "dep3"), messages(ok));
    }

    @Test
    public void test00300HeadersReachHttpFetch() {
        var le = new TestMbShorthand();
        var modules = new TMap<String, SourceModule>();
        modules.put("main", module(override(le, withHeader(le, le.s("Bearer secret"))), log(le, importHttp(le))));
        var gxa = Helpers.newGxWithArtifacts(modules);
        var errors = expectErr(Helpers.compile(gxa.gx(), new SourceSpecAbsolute.Virtual("main")));
        assertTrue(mentions(errors, "test sources do not support remote imports"), () -> "errors: " + errors);
        var depRequest = requestFor(gxa, HTTP_KEY);
        assertEquals(
                "Bearer secret", depRequest.headers().getOpt("Authorization").optUnwrap());
    }

    @Test
    public void test00320HeadersRejectedForNonHttp() {
        var le = new TestMbShorthand();
        var modules = new TMap<String, SourceModule>();
        modules.put("dep", module(le.ret(le.s("dep"))));
        modules.put(
                "main", module(override(le, withHeader(le, le.s("Bearer secret"))), log(le, importVirtual(le, "dep"))));
        var gxa = Helpers.newGxWithArtifacts(modules);
        var errors = expectErr(Helpers.compile(gxa.gx(), new SourceSpecAbsolute.Virtual("main")));
        assertTrue(mentions(errors, "only supported for http sources"), () -> "errors: " + errors);
    }

    @Test
    public void test00350CredentialsScopedToPaths() {
        var le = new TestMbShorthand();
        var modules = new TMap<String, SourceModule>();
        modules.put("/t/main.at", module(override(le, withHeader(le, credentialToken(le))), log(le, importHttp(le))));
        var gxa = Helpers.newGxWithArtifacts(modules, credentials(new ImportCredentials.Scope.Paths(IList.of("/t"))));
        expectErr(Helpers.compile(gxa.gx(), new SourceSpecAbsolute.Local("/t/main.at")));
        var depRequest = requestFor(gxa, HTTP_KEY);
        assertEquals(
                "Bearer from-credentials",
                depRequest.headers().getOpt("Authorization").optUnwrap());
    }

    @Test
    public void test00360CredentialsRefusedOutsidePaths() {
        var le = new TestMbShorthand();
        var modules = new TMap<String, SourceModule>();
        modules.put("/t/main.at", module(override(le, withHeader(le, credentialToken(le))), log(le, importHttp(le))));
        var gxa = Helpers.newGxWithArtifacts(
                modules, credentials(new ImportCredentials.Scope.Paths(IList.of("/elsewhere"))));
        var errors = expectErr(Helpers.compile(gxa.gx(), new SourceSpecAbsolute.Local("/t/main.at")));
        assertTrue(mentions(errors, "import credentials are not available to /t/main.at"), () -> "errors: " + errors);
    }

    @Test
    public void test00370CredentialsRefusedForVirtual() {
        var le = new TestMbShorthand();
        var modules = new TMap<String, SourceModule>();
        modules.put("main", module(override(le, withHeader(le, credentialToken(le))), log(le, importHttp(le))));
        var gxa = Helpers.newGxWithArtifacts(modules, credentials(new ImportCredentials.Scope.AllLocal()));
        var errors = expectErr(Helpers.compile(gxa.gx(), new SourceSpecAbsolute.Virtual("main")));
        assertTrue(mentions(errors, "only available to local modules"), () -> "errors: " + errors);
    }

    @Test
    public void test00400LoweredStageRejected() {
        var le = new TestMbShorthand();
        var modules = new TMap<String, SourceModule>();
        modules.put("dep", module(le.ret(le.s("dep"))));
        modules.put(
                "main",
                module(
                        le.let("target", le.s("dep")),
                        override(le, le.seq(le.ret(request(le, le.lower(le.v("target")), noHeaders(le))))),
                        log(le, importVirtual(le, "dep"))));
        var gxa = Helpers.newGxWithArtifacts(modules);
        var errors = expectErr(Helpers.compile(gxa.gx(), new SourceSpecAbsolute.Virtual("main")));
        assertTrue(mentions(errors, "No bound value"), () -> "errors: " + errors);
    }

    @Test
    public void test00500BadRequestRejected() {
        var le = new TestMbShorthand();
        var modules = new TMap<String, SourceModule>();
        modules.put("dep", module(le.ret(le.s("dep"))));
        modules.put("main", module(override(le, le.seq(le.ret(le.s("nope")))), log(le, importVirtual(le, "dep"))));
        var gxa = Helpers.newGxWithArtifacts(modules);
        var errors = expectErr(Helpers.compile(gxa.gx(), new SourceSpecAbsolute.Virtual("main")));
        assertTrue(mentions(errors, "import_request"), () -> "errors: " + errors);
    }

    @Test
    public void test00550BodyPanicReportedAtImport() {
        var le = new TestMbShorthand();
        var modules = new TMap<String, SourceModule>();
        modules.put("dep", module(le.ret(le.s("dep"))));
        modules.put(
                "main",
                module(
                        override(
                                le,
                                le.seq(
                                        le.ifOnly(
                                                same(le, currentSpec(le), virtual(le, "dep")),
                                                le.mb.panic(le.s("no imports allowed"))),
                                        le.ret(current(le)))),
                        log(le, importVirtual(le, "dep"))));
        var gxa = Helpers.newGxWithArtifacts(modules);
        var errors = expectErr(Helpers.compile(gxa.gx(), new SourceSpecAbsolute.Virtual("main")));
        assertTrue(mentions(errors, "no imports allowed"), () -> "errors: " + errors);
    }

    private static void writeModule(Path file, SourceModule module) throws IOException {
        var sw = new StringWriter();
        var writer = new JsonWriter(sw);
        writer.setSerializeNulls(true);
        SourceModuleCodec.encode(writer, module);
        writer.close();
        Files.writeString(file, sw.toString());
    }

    private static TList<String> compileReal(Path cacheDir, SourceSpecAbsolute entry) {
        try (var cache = new CacheReal(cacheDir)) {
            return messages(expectOk(Helpers.compile(Helpers.newGxReal(cache), entry)));
        }
    }

    @Test
    public void test00600LocalRedirectWithRealCache(@TempDir Path tmp) throws IOException {
        var le = new TestMbShorthand();
        var src = tmp.resolve("src");
        Files.createDirectories(src);
        Files.createDirectories(src.resolve("vendor"));
        writeModule(src.resolve("dep.at"), module(le.ret(le.s("dep"))));
        writeModule(src.resolve("vendor").resolve("dep.at"), module(le.ret(le.s("vendored"))));
        writeModule(src.resolve("mid.at"), module(le.ret(le.importLocal("d", "dep.at"))));
        writeModule(
                src.resolve("main.at"),
                module(
                        log(le, le.importLocal("m", "mid.at")),
                        override(
                                le,
                                redirect(
                                        le,
                                        le.mb.sourceLocal(le.s("dep.at")),
                                        le.mb.sourceLocal(le.s("vendor/dep.at")))),
                        log(le, le.importLocal("m", "mid.at")),
                        log(le, le.importLocal("d", "dep.at"))));
        var entry = new SourceSpecAbsolute.Local(src.resolve("main.at").toString());
        var cacheDir = tmp.resolve("cache");
        assertIterableEquals(TList.of("dep", "vendored", "vendored"), compileReal(cacheDir, entry));
        assertIterableEquals(TList.of("dep", "vendored", "vendored"), compileReal(cacheDir, entry));
        Files.writeString(src.resolve("vendor").resolve("dep.at"), Files.readString(src.resolve("dep.at")));
        assertIterableEquals(TList.of("dep", "dep", "dep"), compileReal(cacheDir, entry));
        writeModule(src.resolve("dep.at"), module(le.ret(le.s("changed"))));
        assertIterableEquals(TList.of("changed", "dep", "dep"), compileReal(cacheDir, entry));
        Files.setLastModifiedTime(src.resolve("main.at"), FileTime.fromMillis(System.currentTimeMillis() + 5000));
        assertIterableEquals(TList.of("changed", "dep", "dep"), compileReal(cacheDir, entry));
    }

    @Test
    public void test00700RemoteSubpathRewrite() {
        var le = new TestMbShorthand();
        var modules = new TMap<String, SourceModule>();
        modules.put("dep", module(le.ret(le.s("dep"))));
        modules.put(
                "main",
                module(
                        override(
                                le,
                                le.seq(le.matchOf(
                                        currentSpec(le),
                                        "s",
                                        le.p(
                                                "remote",
                                                le.ret(
                                                        request(
                                                                le,
                                                                le.call(
                                                                        le.mb.builtin("source", "subpath"),
                                                                        le.rec(
                                                                                le.p("spec", currentSpec(le)),
                                                                                le.p("subpath", le.s("patched/x.at")))),
                                                                noHeaders(le)))),
                                        le.p("local", le.ret(current(le))),
                                        le.p("virtual", le.ret(current(le)))))),
                        log(le, le.mb.importExpr(le.s("dep"))),
                        log(
                                le,
                                le.fld(
                                        le.mb.importRecord(TList.of(new SourceExpr.RecordEntry(
                                                le.s("r"),
                                                le.mb.sourceGit(
                                                        le.s("https://example.invalid/repo.git"),
                                                        le.s("0123456789012345678901234567890123456789"))))),
                                        "r"))));
        var gxa = Helpers.newGxWithArtifacts(modules);
        var errors = expectErr(Helpers.compile(gxa.gx(), new SourceSpecAbsolute.Virtual("main")));
        assertTrue(mentions(errors, "test sources do not support remote imports"), () -> "errors: " + errors);
        var remoteRequest = requestFor(
                gxa,
                "remote:git:https://example.invalid/repo.git@0123456789012345678901234567890123456789!patched/x.at");
        assertEquals(0, remoteRequest.headers().size());
    }
}
