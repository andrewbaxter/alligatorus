package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.stream.JsonWriter;
import compilerxyz.main.gen.codec.SourceModuleCodec;
import compilerxyz.main.langhelp.CacheViewLocal;
import compilerxyz.main.langhelp.cache.CacheClient;
import compilerxyz.main.langhelp.cache.CacheReal;
import compilerxyz.main.langhelp.serve.ServeCompiler;
import compilerxyz.main.langhelp.serve.ServeProtocol;
import compilerxyz.main.langhelp.serve.ServeWatcher;
import compilerxyz.main.langserver.Announce;
import compilerxyz.main.langserver.AnnounceCompiled;
import compilerxyz.main.langserver.AnnounceDirty;
import compilerxyz.main.langserver.AnnounceProject;
import compilerxyz.main.langserver.AnnounceRemoved;
import compilerxyz.main.langserver.AnnounceSettled;
import compilerxyz.main.langserver.ClientMessage;
import compilerxyz.main.langserver.ClientMessageCodec;
import compilerxyz.main.langserver.Compiled;
import compilerxyz.main.langserver.Project;
import compilerxyz.main.langserver.Request;
import compilerxyz.main.langserver.RequestArtifactRead;
import compilerxyz.main.langserver.RequestArtifactReadData;
import compilerxyz.main.langserver.RequestCalls;
import compilerxyz.main.langserver.RequestCallsData;
import compilerxyz.main.langserver.RequestFileState;
import compilerxyz.main.langserver.RequestFileStateData;
import compilerxyz.main.langserver.RequestFlush;
import compilerxyz.main.langserver.RequestPause;
import compilerxyz.main.langserver.RequestPauseData;
import compilerxyz.main.langserver.RequestSourceRead;
import compilerxyz.main.langserver.RequestSourceReadData;
import compilerxyz.main.langserver.RequestTool;
import compilerxyz.main.langserver.RequestToolData;
import compilerxyz.main.langserver.RequestTools;
import compilerxyz.main.langserver.RequestTrace;
import compilerxyz.main.langserver.RequestTraceData;
import compilerxyz.main.langserver.Response;
import compilerxyz.main.langserver.ResponseArtifactRead;
import compilerxyz.main.langserver.ResponseCalls;
import compilerxyz.main.langserver.ResponseFailed;
import compilerxyz.main.langserver.ResponseFailedData;
import compilerxyz.main.langserver.ResponseFileState;
import compilerxyz.main.langserver.ResponseFlush;
import compilerxyz.main.langserver.ResponsePause;
import compilerxyz.main.langserver.ResponseSourceRead;
import compilerxyz.main.langserver.ResponseTool;
import compilerxyz.main.langserver.ResponseTools;
import compilerxyz.main.langserver.ResponseTrace;
import compilerxyz.main.langserver.ResponseTraceData;
import compilerxyz.main.langserver.ServerMessage;
import compilerxyz.main.langserver.ServerMessageCodec;
import compilerxyz.main.langserver.ServerMessageEv;
import compilerxyz.main.langserver.ServerMessageRes;
import compilerxyz.main.langserver.SourceLocal;
import compilerxyz.main.langserver.SourceLocalData;
import compilerxyz.main.langserver.SourceRemote;
import compilerxyz.main.langserver.SourceRemoteData;
import compilerxyz.main.safejson.JsonValues;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public final class T0221ServeTest {
    private static void writeModule(Path file, TList<SourceExpr> exprs) throws IOException {
        var sw = new StringWriter();
        var writer = new JsonWriter(sw);
        writer.setSerializeNulls(true);
        writer.setIndent("");
        SourceModuleCodec.encode(writer, new SourceModule.V1(exprs));
        writer.close();
        Files.writeString(file, sw.toString());
    }

    private static final class Harness implements AutoCloseable {
        final PrintWriter toServer;
        final BufferedReader fromServer;
        final ServeCompiler compiler;
        final Thread thread;
        final CacheReal cache;
        final ServeWatcher watcher;
        long nextId = 1;

        Harness(Path dir, Path cacheDir) throws IOException {
            var stdin = new PipedInputStream(1 << 16);
            toServer = new PrintWriter(new PipedOutputStream(stdin), true, StandardCharsets.UTF_8);
            var stdoutIn = new PipedInputStream(1 << 20);
            var stdout = new PipedOutputStream(stdoutIn);
            fromServer = new BufferedReader(new InputStreamReader(stdoutIn, StandardCharsets.UTF_8));
            var protocol = new ServeProtocol(stdin, stdout);
            cache = new CacheReal(cacheDir);
            watcher = new ServeWatcher(dir);
            compiler = new ServeCompiler(
                    dir,
                    new CacheViewLocal(cache, CacheClient.local(), Helpers.emptyImportCredentials()),
                    watcher,
                    protocol);
            var pump = new Thread(() -> {
                while (true) {
                    var changes = watcher.watcherDrain();
                    if (changes.isEmpty()) return;
                    compiler.compilerPost(new ServeCompiler.Job.Changes(changes));
                }
            });
            pump.setDaemon(true);
            pump.start();
            var reader = new Thread(() -> {
                while (true) {
                    var message = protocol.protocolRead();
                    if (message.optIsNone()) {
                        compiler.compilerPost(new ServeCompiler.Job.Stop());
                        return;
                    }
                    compiler.compilerPost(new ServeCompiler.Job.Message(message.optUnwrap()));
                }
            });
            reader.setDaemon(true);
            reader.start();
            thread = new Thread(compiler::compilerRun);
            thread.start();
        }

        ServerMessage read() throws IOException {
            var line = fromServer.readLine();
            if (line == null) throw new AssertionError("server output ended");
            return ServerMessageCodec.deserialize(line);
        }

        List<Announce> readUntil(Predicate<Announce> last) throws IOException {
            var out = new ArrayList<Announce>();
            while (true) {
                var message = read();
                switch (message) {
                    case ServerMessageEv serverMessage -> {
                        out.add(serverMessage.value().ev());
                        if (last.test(serverMessage.value().ev())) return out;
                    }
                    case ServerMessageRes serverMessage ->
                        throw new AssertionError("unexpected reply: " + serverMessage);
                }
            }
        }

        Response request(Request req) throws IOException {
            var id = nextId++;
            toServer.println(
                    ClientMessageCodec.toValue(new ClientMessage(id, req)).toString());
            while (true) {
                var message = read();
                switch (message) {
                    case ServerMessageEv serverMessage ->
                        throw new AssertionError("unexpected announcement: " + serverMessage);
                    case ServerMessageRes serverMessage -> {
                        assertEquals(id, serverMessage.value().id());
                        return serverMessage.value().res();
                    }
                }
            }
        }

        List<Announce> requestAnnouncing(Request req, List<Response> reply) throws IOException {
            var id = nextId++;
            toServer.println(
                    ClientMessageCodec.toValue(new ClientMessage(id, req)).toString());
            var out = new ArrayList<Announce>();
            while (true) {
                var message = read();
                switch (message) {
                    case ServerMessageEv serverMessage ->
                        out.add(serverMessage.value().ev());
                    case ServerMessageRes serverMessage -> {
                        assertEquals(id, serverMessage.value().id());
                        reply.add(serverMessage.value().res());
                        return out;
                    }
                }
            }
        }

        List<Announce> started() throws IOException {
            var out = readUntil(x -> switch (x) {
                case AnnounceSettled announce -> false;
                case AnnounceDirty announce -> false;
                case AnnounceCompiled announce -> false;
                case AnnounceRemoved announce -> false;
                case AnnounceProject announce -> true;
            });
            for (var a : List.copyOf(out)) {
                switch (a) {
                    case AnnounceDirty announce -> {
                        var path = announce.value().path();
                        if (!hasSettled(out, path)) out.addAll(readUntil(x -> settled(x, path)));
                    }
                    case AnnounceSettled announce -> {}
                    case AnnounceCompiled announce -> {}
                    case AnnounceRemoved announce -> {}
                    case AnnounceProject announce -> {}
                }
            }
            return out;
        }

        @Override
        public void close() throws InterruptedException {
            toServer.close();
            thread.join(10000);
            watcher.close();
            cache.close();
        }
    }

    private static boolean settled(Announce a, String path) {
        return switch (a) {
            case AnnounceSettled announce -> announce.value().path().equals(path);
            case AnnounceDirty announce -> false;
            case AnnounceCompiled announce -> false;
            case AnnounceRemoved announce -> false;
            case AnnounceProject announce -> false;
        };
    }

    private static boolean dirty(Announce a, String path) {
        return switch (a) {
            case AnnounceDirty announce -> announce.value().path().equals(path);
            case AnnounceSettled announce -> false;
            case AnnounceCompiled announce -> false;
            case AnnounceRemoved announce -> false;
            case AnnounceProject announce -> false;
        };
    }

    private static List<Compiled> compiledOf(List<Announce> announces, String path) {
        var out = new ArrayList<Compiled>();
        for (var a : announces) {
            switch (a) {
                case AnnounceCompiled announce -> {
                    switch (announce.value().source()) {
                        case SourceLocal source -> {
                            if (source.value().path().equals(path)) out.add(announce.value());
                        }
                        case SourceRemote source -> {}
                    }
                }
                case AnnounceDirty announce -> {}
                case AnnounceSettled announce -> {}
                case AnnounceRemoved announce -> {}
                case AnnounceProject announce -> {}
            }
        }
        return out;
    }

    private static Opt<String> sourceText(Response response) {
        return switch (response) {
            case ResponseSourceRead r -> r.value().text().map(Opt::some).orElseGet(Opt::none);
            default -> throw new AssertionError("expected a source read reply, got " + response);
        };
    }

    private static boolean hasDirty(List<Announce> announces, String path) {
        return announces.stream().anyMatch(a -> switch (a) {
            case AnnounceDirty announce -> announce.value().path().equals(path);
            case AnnounceSettled announce -> false;
            case AnnounceCompiled announce -> false;
            case AnnounceRemoved announce -> false;
            case AnnounceProject announce -> false;
        });
    }

    private static boolean hasSettled(List<Announce> announces, String path) {
        return announces.stream().anyMatch(a -> switch (a) {
            case AnnounceSettled x -> x.value().path().equals(path);
            case AnnounceDirty x -> false;
            case AnnounceCompiled x -> false;
            case AnnounceRemoved x -> false;
            case AnnounceProject x -> false;
        });
    }

    private static boolean hasRemoved(List<Announce> announces, String path) {
        return announces.stream().anyMatch(a -> switch (a) {
            case AnnounceRemoved x -> x.value().path().equals(path);
            case AnnounceDirty x -> false;
            case AnnounceCompiled x -> false;
            case AnnounceSettled x -> false;
            case AnnounceProject x -> false;
        });
    }

    private static boolean mentions(List<Announce> announces, String path) {
        return announces.stream().anyMatch(a -> switch (a) {
            case AnnounceRemoved x -> x.value().path().equals(path);
            case AnnounceDirty x -> x.value().path().equals(path);
            case AnnounceSettled x -> x.value().path().equals(path);
            case AnnounceCompiled x ->
                switch (x.value().source()) {
                    case SourceLocal source -> source.value().path().equals(path);
                    case SourceRemote source -> false;
                };
            case AnnounceProject x -> false;
        });
    }

    private static Project projectOf(List<Announce> announces) {
        Opt<Project> out = Opt.none();
        for (var a : announces) {
            switch (a) {
                case AnnounceProject announce -> out = Opt.some(announce.value());
                case AnnounceDirty announce -> {}
                case AnnounceSettled announce -> {}
                case AnnounceCompiled announce -> {}
                case AnnounceRemoved announce -> {}
            }
        }
        return out.optUnwrap();
    }

    @Test
    public void test00100ServeLifecycle(@TempDir Path tmp) throws Exception {
        var mb = new TestMb();
        var src = tmp.resolve("src");
        Files.createDirectories(src);
        var a = src.resolve("root_a.at").toString();
        var b = src.resolve("b.at").toString();
        writeModule(Path.of(b), TList.of(mb.return_(mb.str("v1"))));
        writeModule(
                Path.of(a),
                TList.of(mb.call(
                        mb.log(),
                        mb.field(
                                mb.importRecord(TList.of(
                                        new SourceExpr.RecordEntry(mb.str("v"), mb.sourceLocal(mb.str("b.at"))))),
                                mb.str("v")))));

        try (var h = new Harness(src, tmp.resolve("cache"))) {
            var initial = h.started();
            assertEquals(new Project(List.of(b, a), List.of(a)), projectOf(initial));
            assertTrue(hasDirty(initial, a) && !hasDirty(initial, b));
            assertEquals(1, compiledOf(initial, a).size());
            assertEquals(1, compiledOf(initial, b).size());
            assertEquals("v1", compiledOf(initial, a).get(0).logs().get(0).message());
            assertTrue(hasSettled(initial, a));

            writeModule(Path.of(b), TList.of(mb.return_(mb.str("v2"))));
            var edited = h.readUntil(x -> settled(x, a));
            assertTrue(hasDirty(edited, a) && !hasDirty(edited, b));
            assertEquals("v2", compiledOf(edited, a).get(0).logs().get(0).message());

            switch (h.request(new RequestFileState(new RequestFileStateData(a)))) {
                case ResponseFileState s -> {
                    assertTrue(!s.value().dirty());
                    assertEquals(1, s.value().compiles().size());
                    assertTrue(s.value().compiles().get(0).errors().isEmpty());
                }
                default -> throw new AssertionError("expected a file state reply");
            }
            switch (h.request(new RequestFileState(new RequestFileStateData(b)))) {
                case ResponseFileState s -> {
                    assertTrue(!s.value().dirty());
                    assertEquals(1, s.value().compiles().size());
                }
                default -> throw new AssertionError("expected a file state reply");
            }

            Files.delete(Path.of(b));
            var deleted = h.readUntil(x -> settled(x, a));
            assertTrue(!hasRemoved(deleted, b));
            assertEquals(new Project(List.of(a), List.of(a)), projectOf(deleted));
            var aCompiled = compiledOf(deleted, a).get(0);
            assertEquals(1, aCompiled.errors().size());
            var error = aCompiled.errors().get(0);
            assertTrue(error.location().expr().isPresent());
            assertEquals(1, error.related().size());
            assertEquals(
                    new SourceLocal(new SourceLocalData(b)),
                    error.related().get(0).location().source());

            assertEquals(new ResponsePause(), h.request(new RequestPause(new RequestPauseData(true))));
            writeModule(Path.of(b), TList.of(mb.return_(mb.str("v3"))));
            h.readUntil(x -> dirty(x, a));
            var reply = new ArrayList<Response>();
            var flushed = h.requestAnnouncing(new RequestFlush(), reply);
            assertTrue(hasSettled(flushed, a) && !hasSettled(flushed, b));
            assertEquals("v3", compiledOf(flushed, a).get(0).logs().get(0).message());
            switch (reply.get(0)) {
                case ResponseFlush f -> assertEquals(2, f.value().compiled().size());
                default -> throw new AssertionError("expected a flush reply, got " + reply.get(0));
            }

            writeModule(Path.of(b), TList.of(mb.return_(mb.str("v4"))));
            h.readUntil(x -> dirty(x, a));
            var unpaused = h.requestAnnouncing(new RequestPause(new RequestPauseData(false)), reply);
            assertEquals("v4", compiledOf(unpaused, a).get(0).logs().get(0).message());

            var local = sourceText(h.request(
                    new RequestSourceRead(new RequestSourceReadData(new SourceLocal(new SourceLocalData(b))))));
            assertTrue(local.optIsSome() && local.optUnwrap().contains("v4"));
            var remote = sourceText(h.request(new RequestSourceRead(new RequestSourceReadData(new SourceRemote(
                    new SourceRemoteData("remote:git:https://example.invalid/x@" + "0".repeat(40) + "!m.at"))))));
            assertTrue(remote.optIsNone());
        }
    }

    private static ResponseTraceData traceOf(Response response) {
        return switch (response) {
            case ResponseTrace trace -> trace.value();
            default -> throw new AssertionError("expected a trace reply, got " + response);
        };
    }

    @Test
    public void test00150TraceIsServedAndFlaggedStale(@TempDir Path tmp) throws Exception {
        var mb = new TestMb();
        var src = tmp.resolve("src");
        Files.createDirectories(src);
        var a = src.resolve("root.at").toString();
        var b = src.resolve("b.at").toString();
        writeModule(Path.of(b), TList.of(mb.return_(mb.str("v1"))));
        var bind = mb.bind(
                "v",
                mb.field(
                        mb.importRecord(
                                TList.of(new SourceExpr.RecordEntry(mb.str("v"), mb.sourceLocal(mb.str("b.at"))))),
                        mb.str("v")));
        writeModule(Path.of(a), TList.of(bind));
        try (var h = new Harness(src, tmp.resolve("cache"))) {
            h.started();
            var fresh = traceOf(h.request(new RequestTrace(
                    new RequestTraceData(bind.id().value(), 0, new SourceLocal(new SourceLocalData(a))))));
            assertTrue(!fresh.stale());
            assertTrue(fresh.entriesJson().contains("\"bind\""), fresh.entriesJson());
            var elsewhere = traceOf(h.request(new RequestTrace(
                    new RequestTraceData(bind.id().value() + 1000, 0, new SourceLocal(new SourceLocalData(a))))));
            assertEquals("[]", elsewhere.entriesJson());
            assertEquals(new ResponsePause(), h.request(new RequestPause(new RequestPauseData(true))));
            writeModule(Path.of(b), TList.of(mb.return_(mb.str("v2"))));
            h.readUntil(x -> dirty(x, a));
            var stale = traceOf(h.request(new RequestTrace(
                    new RequestTraceData(bind.id().value(), 0, new SourceLocal(new SourceLocalData(a))))));
            assertTrue(stale.stale());
            assertEquals(fresh.entriesJson(), stale.entriesJson());
            var reply = new ArrayList<Response>();
            h.requestAnnouncing(new RequestPause(new RequestPauseData(false)), reply);
            var again = traceOf(h.request(new RequestTrace(
                    new RequestTraceData(bind.id().value(), 0, new SourceLocal(new SourceLocalData(a))))));
            assertTrue(!again.stale());
        }
    }

    @Test
    public void test00155CallsDescribeResultTypes(@TempDir Path tmp) throws Exception {
        var e = new TestMbShorthand();
        var src = tmp.resolve("src");
        Files.createDirectories(src);
        var a = src.resolve("root.at").toString();
        var b = src.resolve("color.at").toString();
        writeModule(
                Path.of(b),
                TList.of(e.ret(e.lower(e.seq(
                        e.let("d", e.define()),
                        e.let("color_o", e.defObject(e.v("d"), "color")),
                        e.objectImpl(e.v("color_o"), e.rec(e.p("name", e.mb.typesString()))),
                        e.let("named_b", e.defFunc(e.v("d"), "named")),
                        e.funcImpl(
                                e.v("named_b"),
                                e.mb.typesString(),
                                e.retSome(e.fld(e.v("color_o"), "type")),
                                e.mb.optNoneType(),
                                e.stage(e.call(e.lower(e.fld(e.v("color_o"), "new")), e.rec(e.p("name", e.v("arg")))))),
                        e.finish(e.v("d")),
                        e.ret(e.rec(e.p("named", e.fld(e.v("named_b"), "func")))))))));
        var call = e.call(e.fld(e.v("color"), "named"), e.s("red"));
        writeModule(Path.of(a), TList.of(e.let("color", e.importLocal("color", "color.at")), e.let("red", call)));
        try (var h = new Harness(src, tmp.resolve("cache"))) {
            h.started();
            var reply = h.request(new RequestCalls(new RequestCallsData(0, new SourceLocal(new SourceLocalData(a)))));
            var calls = switch (reply) {
                case ResponseCalls response -> response.value();
                default -> throw new AssertionError("expected a calls reply, got " + reply);
            };
            assertTrue(!calls.stale());
            var found = calls.calls().stream()
                    .filter(c -> c.expr() == call.id().value())
                    .toList();
            assertEquals(1, found.size(), calls.toString());
            assertEquals(Optional.of("color"), found.get(0).typeName());
            assertEquals(
                    Optional.of(new SourceLocal(new SourceLocalData(b))),
                    found.get(0).typeSource());
        }
    }

    @Test
    public void test00160ToolsAreListedAndRenameReturnsEdits(@TempDir Path tmp) throws Exception {
        var mb = new TestMb();
        var src = tmp.resolve("src");
        Files.createDirectories(src);
        var a = src.resolve("root.at").toString();
        var name = mb.str("v");
        var bind = new SourceExpr(mb.id(), new SourceExpr.Bind(name, mb.builtin("types", "artifact")));
        var use = new SourceExpr(mb.id(), new SourceExpr.ScopeUse(mb.str("v")));
        writeModule(Path.of(a), TList.of(bind, mb.bind("w", use), mb.call(mb.log(), mb.str("x"))));
        try (var h = new Harness(src, tmp.resolve("cache"))) {
            h.started();
            var tools = ((ResponseTools) h.request(new RequestTools())).value();
            var names = new ArrayList<String>();
            for (var tool : tools.tools()) {
                names.add(tool.name());
                assertTrue(tool.argsSchemaJson().contains("\"expr\""), tool.argsSchemaJson());
            }
            assertEquals(
                    List.of(
                            "rename",
                            "uses",
                            "definition",
                            "complete",
                            "inline_variable",
                            "extract_variable",
                            "extract_function",
                            "inline_function",
                            "change_signature",
                            "introduce_interface",
                            "inline_interface",
                            "move"),
                    names);
            var args = "{\"source\": {\"local\": {\"path\": \"" + a + "\"}}, \"import_state\": 0, \"expr\": "
                    + use.id().value() + ", \"name\": \"w\"}";
            var renamedRes = h.request(new RequestTool(new RequestToolData(args, "rename")));
            var renamed = switch (renamedRes) {
                case ResponseTool response -> response.value();
                default -> throw new AssertionError(renamedRes.toString());
            };
            assertEquals(2, renamed.edits().size(), renamed.toString());
            assertEquals("{\"uncovered\":[]}", renamed.reportJson());
            for (var edit : renamed.edits()) {
                assertEquals(".variant.literal.str", edit.path());
                assertEquals("\"w\"", edit.valueJson());
                assertEquals(
                        new SourceLocal(new SourceLocalData(a)), edit.location().source());
            }
            assertEquals(
                    Optional.of(name.id().value()),
                    renamed.edits().get(0).location().expr());
            var missing = h.request(new RequestTool(new RequestToolData("{}", "nope")));
            assertEquals(new ResponseFailed(new ResponseFailedData("no tool named nope")), missing);
            var uses = ((ResponseTool) h.request(new RequestTool(new RequestToolData(args, "uses")))).value();
            assertTrue(uses.edits().isEmpty());
            assertTrue(uses.reportJson().contains("\"scope_use\""), uses.reportJson());
            assertTrue(uses.reportJson().contains("\"bind\""), uses.reportJson());
            var definition =
                    ((ResponseTool) h.request(new RequestTool(new RequestToolData(args, "definition")))).value();
            assertTrue(definition.reportJson().contains("\"expr\":" + bind.id().value()), definition.reportJson());
            var trace = traceOf(h.request(new RequestTrace(
                    new RequestTraceData(bind.id().value(), 0, new SourceLocal(new SourceLocalData(a))))));
            var ref = JsonValues.parse(trace.entriesJson()).toString();
            assertTrue(ref.contains("\"index\""), ref);
            var index = Long.parseLong(ref.replaceAll("(?s).*\"index\":\\s*(\\d+).*", "$1"));
            var artifactRes = h.request(new RequestArtifactRead(
                    new RequestArtifactReadData(0, index, new SourceLocal(new SourceLocalData(a)))));
            var artifact = switch (artifactRes) {
                case ResponseArtifactRead response -> response.value();
                default -> throw new AssertionError(artifactRes.toString());
            };
            assertTrue(artifact.bodyJson().contains("\"alligatorus/display\""), artifact.bodyJson());
            assertTrue(artifact.bodyJson().contains("type_metadata"), artifact.bodyJson());
            assertEquals(
                    new ResponseFailed(new ResponseFailedData("no artifact with that index in that compile")),
                    h.request(new RequestArtifactRead(
                            new RequestArtifactReadData(0, 100000, new SourceLocal(new SourceLocalData(a))))));
        }
    }

    @Test
    public void test00200Roots(@TempDir Path tmp) throws Exception {
        var mb = new TestMb();
        var src = tmp.resolve("src");
        Files.createDirectories(src.resolve("sub"));
        Files.createDirectories(src.resolve(".hidden"));
        var a = src.resolve("root.at").toString();
        var c = src.resolve("sub").resolve("root_c.at").toString();
        var d = src.resolve("d.at").toString();
        var hidden = src.resolve(".hidden").resolve("root.at").toString();
        var notRoot = src.resolve("rooted.at").toString();
        writeModule(Path.of(a), TList.of(mb.call(mb.log(), mb.str("a1"))));
        writeModule(Path.of(d), TList.of(mb.call(mb.log(), mb.str("d1"))));
        writeModule(Path.of(hidden), TList.of(mb.call(mb.log(), mb.str("h1"))));
        writeModule(Path.of(notRoot), TList.of(mb.call(mb.log(), mb.str("n1"))));

        try (var h = new Harness(src, tmp.resolve("cache"))) {
            var initial = h.started();
            assertEquals(new Project(List.of(a), List.of(a)), projectOf(initial));
            assertTrue(hasDirty(initial, a) && hasSettled(initial, a));
            assertTrue(!mentions(initial, d) && !mentions(initial, hidden) && !mentions(initial, notRoot));
            assertEquals("a1", compiledOf(initial, a).get(0).logs().get(0).message());

            writeModule(Path.of(c), TList.of(mb.call(mb.log(), mb.str("c1"))));
            var added = h.readUntil(x -> settled(x, c));
            assertTrue(!mentions(added, a));
            assertTrue(hasDirty(added, c));
            assertEquals("c1", compiledOf(added, c).get(0).logs().get(0).message());
            assertEquals(new Project(List.of(a, c), List.of(a, c)), projectOf(added));

            writeModule(Path.of(d), TList.of(mb.call(mb.log(), mb.str("d2"))));
            writeModule(Path.of(c), TList.of(mb.call(mb.log(), mb.str("c2"))));
            var edited = h.readUntil(x -> settled(x, c));
            assertTrue(!mentions(edited, d) && !mentions(edited, a));
            assertEquals("c2", compiledOf(edited, c).get(0).logs().get(0).message());

            Files.delete(Path.of(c));
            var dropped = h.started();
            assertTrue(hasRemoved(dropped, c) && !mentions(dropped, a));
            assertEquals(new Project(List.of(a), List.of(a)), projectOf(dropped));

            Files.delete(Path.of(a));
            var deleted = h.started();
            assertTrue(hasRemoved(deleted, a));
            assertEquals(new Project(List.of(), List.of()), projectOf(deleted));

            writeModule(Path.of(a), TList.of(mb.call(mb.log(), mb.str("a2"))));
            var restored = h.readUntil(x -> settled(x, a));
            assertTrue(hasDirty(restored, a));
            assertEquals("a2", compiledOf(restored, a).get(0).logs().get(0).message());
        }
    }
}
