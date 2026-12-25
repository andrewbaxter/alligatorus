package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.stream.JsonWriter;
import compilerxyz.main.eval.ImportRequest;
import compilerxyz.main.eval.builtin.Zbase32;
import compilerxyz.main.gen.codec.SourceModuleCodec;
import compilerxyz.main.langhelp.Compile;
import compilerxyz.main.langhelp.Sources;
import compilerxyz.main.langhelp.cache.CacheClient;
import compilerxyz.main.langhelp.cache.CacheReal;
import compilerxyz.main.langhelp.cache.CacheSession;
import compilerxyz.main.syntax.HashValue;
import compilerxyz.main.syntax.RemoteOrigin;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringWriter;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public final class T0239ZipBundleImportTest {

    private record Served(ServerSocket server, AtomicInteger requests, RemoteOrigin.Http origin)
            implements AutoCloseable {
        @Override
        public void close() throws IOException {
            server.close();
        }
    }

    private static String readLine(InputStream in) throws IOException {
        var sb = new StringBuilder();
        int c;
        while ((c = in.read()) != -1) {
            if (c == '\r') continue;
            if (c == '\n') break;
            sb.append((char) c);
        }
        return sb.toString();
    }

    private static Served serve(byte[] body) throws Exception {
        var server = new ServerSocket(0, 0, InetAddress.getLoopbackAddress());
        var requests = new AtomicInteger();
        var thread = new Thread(() -> {
            while (!server.isClosed()) {
                try (var sock = server.accept()) {
                    var in = sock.getInputStream();
                    readLine(in);
                    while (!readLine(in).isEmpty()) {}
                    requests.incrementAndGet();
                    var out = sock.getOutputStream();
                    out.write(("HTTP/1.1 200 OK\r\nContent-Length: " + body.length + "\r\nConnection: close\r\n\r\n")
                            .getBytes(StandardCharsets.US_ASCII));
                    out.write(body);
                    out.flush();
                } catch (IOException e) {
                    return;
                }
            }
        });
        thread.setDaemon(true);
        thread.start();
        var digest = MessageDigest.getInstance("SHA-256").digest(body);
        var url = "http://127.0.0.1:" + server.getLocalPort() + "/bundle.zip";
        return new Served(server, requests, new RemoteOrigin.Http(url, new HashValue.Sha256(digest)));
    }

    private static TOrderedMap<String, byte[]> oracle(byte[] zip) throws IOException {
        var out = new TOrderedMap<String, byte[]>();
        try (var zin = new ZipInputStream(new ByteArrayInputStream(zip))) {
            ZipEntry entry;
            while ((entry = zin.getNextEntry()) != null) {
                out.putIfAbsent(entry.getName(), zin.readAllBytes());
            }
        }
        return out;
    }

    private static void putDeflated(ZipOutputStream zip, String name, byte[] data) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(data);
        zip.closeEntry();
    }

    private static byte[] moduleBytes(TList<SourceExpr> exprs) throws IOException {
        var sw = new StringWriter();
        var writer = new JsonWriter(sw);
        writer.setSerializeNulls(true);
        writer.setIndent("");
        SourceModuleCodec.encode(writer, new SourceModule.V1(exprs));
        writer.close();
        return sw.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] mixedZip() throws IOException {
        var mb = new TestMb();
        var random = new Random(239);
        var big = new byte[200_000];
        random.nextBytes(big);
        var text = "line\n".repeat(10_000).getBytes(StandardCharsets.UTF_8);
        var stored = "stored entry bytes".getBytes(StandardCharsets.UTF_8);
        var zipOut = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(zipOut)) {
            putDeflated(zip, "mod.at", moduleBytes(TList.of(mb.return_(mb.str("from-mod")))));
            putDeflated(
                    zip,
                    "lens.at",
                    moduleBytes(TList.of(mb.return_(mb.tuple(TList.of(
                            len(mb, openRel(mb, "data/big.bin")),
                            len(mb, openRel(mb, "data/stored.bin")),
                            len(mb, openRel(mb, "data/empty.bin")),
                            len(mb, openRel(mb, "deep/x/y.txt"))))))));
            putDeflated(zip, "data/big.bin", big);
            putDeflated(zip, "data/text.txt", text);
            putDeflated(zip, "data/empty.bin", new byte[0]);
            var storedEntry = new ZipEntry("data/stored.bin");
            storedEntry.setMethod(ZipEntry.STORED);
            storedEntry.setSize(stored.length);
            var crc = new CRC32();
            crc.update(stored);
            storedEntry.setCrc(crc.getValue());
            zip.putNextEntry(storedEntry);
            zip.write(stored);
            zip.closeEntry();
            putDeflated(zip, "deep/x/y.txt", "deep".getBytes(StandardCharsets.UTF_8));
            putDeflated(zip, "dup", "dup-file".getBytes(StandardCharsets.UTF_8));
            putDeflated(zip, "dup/inner.txt", "dup-inner".getBytes(StandardCharsets.UTF_8));
            zip.putNextEntry(new ZipEntry("emptydir/"));
            zip.closeEntry();
            putDeflated(zip, "top.txt", "first".getBytes(StandardCharsets.UTF_8));
        }
        return zipOut.toByteArray();
    }

    private static Sources.SourceResolved resolved(CacheSession session, RemoteOrigin origin, String subpath) {
        return switch (session.sourcesGet(ImportRequest.plain(new SourceSpecAbsolute.Remote(origin, subpath)))) {
            case Result.Ok<Sources.SourceResolved, String> result -> result.value();
            case Result.Err<Sources.SourceResolved, String> result ->
                throw new AssertionError("resolve " + subpath + " failed: " + result.error());
        };
    }

    private static boolean resolveFails(CacheSession session, RemoteOrigin origin, String subpath) {
        return switch (session.sourcesGet(ImportRequest.plain(new SourceSpecAbsolute.Remote(origin, subpath)))) {
            case Result.Ok<Sources.SourceResolved, String> result -> false;
            case Result.Err<Sources.SourceResolved, String> result -> true;
        };
    }

    private static byte[] data(CacheSession session, RemoteOrigin origin, String subpath) {
        return switch (session.sourcesGetData(ImportRequest.plain(new SourceSpecAbsolute.Remote(origin, subpath)))) {
            case Result.Ok<Sources.SourceData, String> result -> result.value().bytes();
            case Result.Err<Sources.SourceData, String> result ->
                throw new AssertionError("data " + subpath + " failed: " + result.error());
        };
    }

    private static boolean dataFails(CacheSession session, RemoteOrigin origin, String subpath) {
        return switch (session.sourcesGetData(ImportRequest.plain(new SourceSpecAbsolute.Remote(origin, subpath)))) {
            case Result.Ok<Sources.SourceData, String> result -> false;
            case Result.Err<Sources.SourceData, String> result -> true;
        };
    }

    private static String kind(Sources.SourceResolved resolved) {
        return switch (resolved) {
            case Sources.SourceResolved.Bundle sourceResolved -> "bundle";
            case Sources.SourceResolved.Module sourceResolved -> "module";
        };
    }

    @Test
    public void test00100FilesDirectoriesAndMissing(@TempDir Path tmp) throws Exception {
        var zip = mixedZip();
        var expected = oracle(zip);
        try (var served = serve(zip);
                var cache = new CacheReal(tmp.resolve("cache"));
                var session = cache.cacheSession(CacheClient.local())) {
            var origin = served.origin();
            assertEquals("bundle", kind(resolved(session, origin, "")));
            assertArrayEquals(zip, data(session, origin, ""));
            assertEquals("module", kind(resolved(session, origin, "mod.at")));
            for (var dir : TList.of("data", "data/", "deep", "deep/x", "deep/x/", "emptydir", "emptydir/")) {
                assertEquals("bundle", kind(resolved(session, origin, dir)), dir);
                assertTrue(dataFails(session, origin, dir), dir);
            }
            assertTrue(resolveFails(session, origin, "dup"));
            assertEquals("bundle", kind(resolved(session, origin, "dup/")));
            for (var file : TList.of(
                    "data/big.bin",
                    "data/text.txt",
                    "data/empty.bin",
                    "data/stored.bin",
                    "deep/x/y.txt",
                    "top.txt",
                    "dup",
                    "dup/inner.txt")) {
                assertTrue(resolveFails(session, origin, file), file);
                assertArrayEquals(expected.getOpt(file).optUnwrap(), data(session, origin, file), file);
            }
            for (var missing : TList.of(
                    "nope.bin", "dat", "data/big", "data/big.bin/", "deep/x/y", "missing.at", "data/missing.at")) {
                assertTrue(resolveFails(session, origin, missing), missing);
                assertTrue(dataFails(session, origin, missing), missing);
            }
            assertEquals(1, served.requests().get());
        }
    }

    @Test
    public void test00150AnotherProcessPartialFetchSurvivesOpenAndFetch(@TempDir Path tmp) throws Exception {
        var cacheDir = tmp.resolve("cache");
        var zip = mixedZip();
        try (var served = serve(zip);
                var first = new CacheReal(cacheDir);
                var session = first.cacheSession(CacheClient.local())) {
            var partial = cacheDir.resolve("partial").resolve("1-0.partial");
            Files.write(partial, new byte[] {1, 2, 3});
            try (var second = new CacheReal(cacheDir);
                    var secondSession = second.cacheSession(CacheClient.local())) {
                assertTrue(Files.isRegularFile(partial));
                assertArrayEquals(zip, data(secondSession, served.origin(), ""));
                assertArrayEquals(new byte[] {1, 2, 3}, Files.readAllBytes(partial));
                try (var left = Files.list(cacheDir.resolve("partial"))) {
                    assertIterableEquals(TList.of(partial), TList.from(left.toList()));
                }
            }
            assertArrayEquals(zip, data(session, served.origin(), ""));
            assertEquals(1, served.requests().get());
        }
    }

    @Test
    public void test00200ManyImportsOneBundle(@TempDir Path tmp) throws Exception {
        var random = new Random(2390);
        var zipOut = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(zipOut)) {
            for (var i = 0; i < 3000; i++) {
                var data = new byte[random.nextInt(4000)];
                random.nextBytes(data);
                putDeflated(zip, "ed/events/" + (i % 7) + "/f" + i + ".json", data);
            }
        }
        var zip = zipOut.toByteArray();
        var expected = oracle(zip);
        var cacheDir = tmp.resolve("cache");
        try (var served = serve(zip)) {
            try (var cache = new CacheReal(cacheDir);
                    var session = cache.cacheSession(CacheClient.local())) {
                for (var e : expected.entrySet()) {
                    assertTrue(resolveFails(session, served.origin(), e.getKey()));
                    assertArrayEquals(e.getValue(), data(session, served.origin(), e.getKey()), e.getKey());
                }
                assertEquals("bundle", kind(resolved(session, served.origin(), "ed/events/3")));
            }
            assertEquals(1, served.requests().get());
            served.close();
            try (var cache = new CacheReal(cacheDir);
                    var session = cache.cacheSession(CacheClient.local())) {
                for (var e : expected.entrySet()) {
                    assertArrayEquals(e.getValue(), data(session, served.origin(), e.getKey()), e.getKey());
                }
            }
        }
    }

    @Test
    public void test00300Zip64EntryCount(@TempDir Path tmp) throws Exception {
        var count = 70_000;
        var zipOut = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(zipOut)) {
            for (var i = 0; i < count; i++) {
                putDeflated(zip, "d" + (i % 100) + "/e" + i, ("entry " + i).getBytes(StandardCharsets.UTF_8));
            }
        }
        var zip = zipOut.toByteArray();
        try (var served = serve(zip);
                var cache = new CacheReal(tmp.resolve("cache"));
                var session = cache.cacheSession(CacheClient.local())) {
            for (var i = 0; i < count; i += 997) {
                var name = "d" + (i % 100) + "/e" + i;
                assertTrue(resolveFails(session, served.origin(), name));
                assertArrayEquals(
                        ("entry " + i).getBytes(StandardCharsets.UTF_8), data(session, served.origin(), name), name);
            }
            assertTrue(resolveFails(session, served.origin(), "d99/e" + (count - 1)));
            assertEquals("bundle", kind(resolved(session, served.origin(), "d42")));
            assertTrue(resolveFails(session, served.origin(), "d0/e" + count));
        }
    }

    @Test
    public void test00350ClearRefetches(@TempDir Path tmp) throws Exception {
        var zip = mixedZip();
        var expected = oracle(zip);
        try (var served = serve(zip);
                var cache = new CacheReal(tmp.resolve("cache"));
                var session = cache.cacheSession(CacheClient.local())) {
            assertArrayEquals(expected.getOpt("top.txt").optUnwrap(), data(session, served.origin(), "top.txt"));
            cache.cacheClear();
            assertArrayEquals(
                    expected.getOpt("data/big.bin").optUnwrap(), data(session, served.origin(), "data/big.bin"));
            assertEquals("bundle", kind(resolved(session, served.origin(), "deep/x")));
            assertEquals(2, served.requests().get());
        }
    }

    private static SourceExpr openRel(TestMb mb, String path) {
        return mb.call(mb.builtin("open"), mb.sourceLocal(mb.str(path)));
    }

    private static SourceExpr len(TestMb mb, SourceExpr file) {
        return mb.call(mb.field(mb.field(file, mb.str("len")), mb.str("to_string")), mb.tupleOf());
    }

    @Test
    public void test00400CompileImportsFromBundle(@TempDir Path tmp) throws Exception {
        var mb = new TestMb();
        var zip = mixedZip();
        try (var served = serve(zip)) {
            var digest = MessageDigest.getInstance("SHA-256").digest(zip);
            var spec = mb.sourceRemote(
                    mb.str(served.origin().url()),
                    mb.call(
                            mb.builtin("source", "sha256"),
                            mb.call(mb.builtin("zbase32", "decode"), mb.str(Zbase32.encode(digest)))));
            var bundle =
                    mb.field(mb.importRecord(TList.of(new SourceExpr.RecordEntry(mb.str("b"), spec))), mb.str("b"));
            var data = mb.field(bundle, mb.str("data"));
            var lens = mb.field(bundle, mb.str("lens"));
            var src = tmp.resolve("src");
            Files.createDirectories(src);
            var mainFile = src.resolve("main.at");
            Files.write(
                    mainFile,
                    moduleBytes(TList.of(mb.seqOf(
                            mb.call(mb.log(), mb.field(bundle, mb.str("mod"))),
                            mb.call(mb.log(), mb.field(lens, mb.num(0))),
                            mb.call(mb.log(), mb.field(lens, mb.num(1))),
                            mb.call(mb.log(), mb.field(lens, mb.num(2))),
                            mb.call(mb.log(), mb.field(lens, mb.num(3)))))));
            var badFile = src.resolve("bad.at");
            Files.write(badFile, moduleBytes(TList.of(mb.call(mb.log(), len(mb, mb.field(data, mb.str("nope.bin")))))));
            var fileImport = src.resolve("file_import.at");
            Files.write(
                    fileImport, moduleBytes(TList.of(mb.call(mb.log(), len(mb, mb.field(data, mb.str("big.bin")))))));
            try (var cache = new CacheReal(tmp.resolve("cache"))) {
                Compile.CompileResult ok;
                switch (Helpers.compile(Helpers.newGxReal(cache), new SourceSpecAbsolute.Local(mainFile.toString()))) {
                    case Result.Ok<Compile.CompileResult, ?> result -> ok = result.value();
                    case Result.Err<Compile.CompileResult, ?> result ->
                        throw new AssertionError("compile failed: " + result);
                }
                var logs = TList.of("from-mod", "200000", "18", "0", "4");
                assertEquals(logs.size(), ok.logs().size());
                for (var i = 0; i < logs.size(); i++)
                    assertEquals(logs.get(i), ok.logs().get(i).message());
                assertTrue(
                        switch (Helpers.compile(
                                Helpers.newGxReal(cache), new SourceSpecAbsolute.Local(badFile.toString()))) {
                            case Result.Ok<?, ?> result -> false;
                            case Result.Err<?, ?> result -> true;
                        });
                var fileImportRes =
                        Helpers.compile(Helpers.newGxReal(cache), new SourceSpecAbsolute.Local(fileImport.toString()));
                assertTrue(
                        switch (fileImportRes) {
                            case Result.Ok<?, ?> result -> false;
                            case Result.Err<?, ?> result ->
                                result.error().toString().contains("neither a module nor a bundle");
                        },
                        () -> "" + fileImportRes);
            }
            assertEquals(1, served.requests().get());
        }
    }
}
