package compilerxyz.main.langhelp.serve;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.ArtifactIdSource;
import compilerxyz.main.artifact.ArtifactJson;
import compilerxyz.main.eval.CompileConfigId;
import compilerxyz.main.eval.CompileId;
import compilerxyz.main.eval.CompileModule;
import compilerxyz.main.eval.CompileRes;
import compilerxyz.main.eval.CompileResResult;
import compilerxyz.main.eval.ExprSubErr;
import compilerxyz.main.eval.ImportRequest;
import compilerxyz.main.eval.SourceId;
import compilerxyz.main.gen.codec.TraceEntryCodec;
import compilerxyz.main.langhelp.CacheDamaged;
import compilerxyz.main.langhelp.Compiles;
import compilerxyz.main.langhelp.GlobalContext;
import compilerxyz.main.langhelp.ImportCredentials;
import compilerxyz.main.langhelp.SourceModuleToModule;
import compilerxyz.main.langhelp.Sources;
import compilerxyz.main.langhelp.cache.CacheReal;
import compilerxyz.main.langhelp.cache.CacheSession;
import compilerxyz.main.langhelp.tools.ToolResult;
import compilerxyz.main.langhelp.tools.Tools;
import compilerxyz.main.langserver.AnnounceCompiled;
import compilerxyz.main.langserver.AnnounceDirty;
import compilerxyz.main.langserver.AnnounceDirtyData;
import compilerxyz.main.langserver.AnnounceRemoved;
import compilerxyz.main.langserver.AnnounceRemovedData;
import compilerxyz.main.langserver.AnnounceSettled;
import compilerxyz.main.langserver.AnnounceSettledData;
import compilerxyz.main.langserver.ClientMessage;
import compilerxyz.main.langserver.CompileError;
import compilerxyz.main.langserver.Compiled;
import compilerxyz.main.langserver.Edit;
import compilerxyz.main.langserver.Export;
import compilerxyz.main.langserver.FileState;
import compilerxyz.main.langserver.Location;
import compilerxyz.main.langserver.Log;
import compilerxyz.main.langserver.Related;
import compilerxyz.main.langserver.RequestArtifactRead;
import compilerxyz.main.langserver.RequestExportList;
import compilerxyz.main.langserver.RequestExportRead;
import compilerxyz.main.langserver.RequestFileState;
import compilerxyz.main.langserver.RequestFlush;
import compilerxyz.main.langserver.RequestPause;
import compilerxyz.main.langserver.RequestRoots;
import compilerxyz.main.langserver.RequestSourceRead;
import compilerxyz.main.langserver.RequestTool;
import compilerxyz.main.langserver.RequestTools;
import compilerxyz.main.langserver.RequestTrace;
import compilerxyz.main.langserver.Response;
import compilerxyz.main.langserver.ResponseArtifactRead;
import compilerxyz.main.langserver.ResponseArtifactReadData;
import compilerxyz.main.langserver.ResponseExportList;
import compilerxyz.main.langserver.ResponseExportListData;
import compilerxyz.main.langserver.ResponseExportRead;
import compilerxyz.main.langserver.ResponseExportReadData;
import compilerxyz.main.langserver.ResponseFailed;
import compilerxyz.main.langserver.ResponseFailedData;
import compilerxyz.main.langserver.ResponseFileState;
import compilerxyz.main.langserver.ResponseFlush;
import compilerxyz.main.langserver.ResponseFlushData;
import compilerxyz.main.langserver.ResponsePause;
import compilerxyz.main.langserver.ResponseRoots;
import compilerxyz.main.langserver.ResponseSourceRead;
import compilerxyz.main.langserver.ResponseSourceReadData;
import compilerxyz.main.langserver.ResponseTool;
import compilerxyz.main.langserver.ResponseToolData;
import compilerxyz.main.langserver.ResponseTools;
import compilerxyz.main.langserver.ResponseToolsData;
import compilerxyz.main.langserver.ResponseTrace;
import compilerxyz.main.langserver.ResponseTraceData;
import compilerxyz.main.langserver.ServerMessageEv;
import compilerxyz.main.langserver.ServerMessageEvData;
import compilerxyz.main.langserver.ServerMessageRes;
import compilerxyz.main.langserver.ServerMessageResData;
import compilerxyz.main.langserver.Source;
import compilerxyz.main.langserver.SourceLocal;
import compilerxyz.main.langserver.SourceLocalData;
import compilerxyz.main.langserver.SourceRemote;
import compilerxyz.main.langserver.SourceRemoteData;
import compilerxyz.main.langserver.Tool;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.main.safejson.JsonValueArray;
import compilerxyz.main.safejson.JsonValueBoolean;
import compilerxyz.main.safejson.JsonValueNull;
import compilerxyz.main.safejson.JsonValueNumber;
import compilerxyz.main.safejson.JsonValueObject;
import compilerxyz.main.safejson.JsonValueString;
import compilerxyz.main.safejson.JsonValues;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import compilerxyz.prelude.util.TSet;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.TreeSet;
import java.util.concurrent.LinkedBlockingQueue;

public final class ServeCompiler {
    public sealed interface Job {
        record Changes(TList<ServeWatcher.Change> changes) implements Job {}

        record Message(ClientMessage message) implements Job {}

        record Stop() implements Job {}
    }

    private final Path dir;
    private final CacheReal cache;
    private final ImportCredentials importCredentials;
    private final TMap<Path, CacheSession> sessions = new TMap<>();
    private final ServeWatcher watcher;
    private final ServeProtocol protocol;
    private final LinkedBlockingQueue<Job> jobs = new LinkedBlockingQueue<>();
    private boolean paused = false;
    private TreeSet<Path> roots = new TreeSet<>();
    private final TreeSet<Path> queued = new TreeSet<>();
    private final TreeSet<Path> dirty = new TreeSet<>();

    public ServeCompiler(
            Path dir,
            CacheReal cache,
            ServeWatcher watcher,
            ServeProtocol protocol,
            ImportCredentials importCredentials) {
        this.dir = dir;
        this.cache = cache;
        this.importCredentials = importCredentials;
        this.watcher = watcher;
        this.protocol = protocol;
    }

    public void compilerPost(Job job) {
        jobs.add(job);
    }

    public void compilerRun() {
        while (true) {
            Job job;
            try {
                job = jobs.take();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            switch (job) {
                case Job.Stop jobVariant -> {
                    for (var entry : sessions.entrySet()) entry.getValue().close();
                    sessions.clear();
                    return;
                }
                case Job.Changes jobVariant -> {
                    applyChanges(jobVariant.changes());
                    if (!paused) runWave();
                }
                case Job.Message jobVariant -> {
                    Response res = switch (jobVariant.message().req()) {
                        case RequestPause request -> {
                            paused = request.value().paused();
                            if (!paused) runWave();
                            yield new ResponsePause();
                        }
                        case RequestFlush request -> {
                            applyChanges(watcher.watcherFlush());
                            yield new ResponseFlush(new ResponseFlushData(runWave()));
                        }
                        case RequestFileState request -> {
                            var compiles = new ArrayList<Compiled>();
                            for (var unit : cache.compilesUnitsOf(cache.sourcesIdFor(
                                    new SourceSpecAbsolute.Local(request.value().path())))) {
                                var stored = cache.compilesGet(unit);
                                if (stored.optIsSome()) compiles.add(compiled(unit, stored.optUnwrap()));
                            }
                            yield new ResponseFileState(new FileState(
                                    compiles,
                                    dirty.contains(Path.of(request.value().path()))));
                        }
                        case RequestRoots request -> {
                            var next = new TreeSet<Path>();
                            for (var root : request.value().roots())
                                next.add(dir.resolve(root).normalize());
                            for (var root : roots) {
                                if (next.contains(root)) continue;
                                rootSessionClose(root);
                                dirty.remove(root);
                                queued.remove(root);
                                protocol.protocolWrite(new ServerMessageEv(new ServerMessageEvData(
                                        new AnnounceRemoved(new AnnounceRemovedData(root.toString())))));
                            }
                            for (var root : next) {
                                if (!roots.contains(root)) markDirty(root);
                            }
                            roots = next;
                            if (!paused) runWave();
                            yield new ResponseRoots();
                        }
                        case RequestExportRead request -> {
                            yield switch (exportArtifact(
                                    request.value().source(), request.value().importState())) {
                                case Result.Ok<Artifact, String> artifact ->
                                    switch (ServeExport.exportRead(
                                            cache,
                                            artifact.value(),
                                            TList.from(request.value().path()))) {
                                        case Result.Ok<byte[], String> result ->
                                            new ResponseExportRead(new ResponseExportReadData(
                                                    Base64.getEncoder().encodeToString(result.value())));
                                        case Result.Err<byte[], String> result ->
                                            new ResponseFailed(new ResponseFailedData(result.error()));
                                    };
                                case Result.Err<Artifact, String> artifact ->
                                    new ResponseFailed(new ResponseFailedData(artifact.error()));
                            };
                        }
                        case RequestExportList request -> {
                            yield switch (exportArtifact(
                                    request.value().source(), request.value().importState())) {
                                case Result.Ok<Artifact, String> artifact ->
                                    switch (ServeExport.exportList(
                                            cache,
                                            artifact.value(),
                                            TList.from(request.value().path()))) {
                                        case Result.Ok<TList<String>, String> result -> {
                                            var entries = new ArrayList<String>();
                                            for (var entry : result.value()) entries.add(entry);
                                            yield new ResponseExportList(new ResponseExportListData(entries));
                                        }
                                        case Result.Err<TList<String>, String> result ->
                                            new ResponseFailed(new ResponseFailedData(result.error()));
                                    };
                                case Result.Err<Artifact, String> artifact ->
                                    new ResponseFailed(new ResponseFailedData(artifact.error()));
                            };
                        }
                        case RequestTrace request -> {
                            var spec = spec(request.value().source());
                            var sourceId = cache.sourcesIdFor(spec);
                            var unit = new CompileId(
                                    new CompileConfigId(request.value().importState()), sourceId);
                            var entries = cache.compilesTraceGet(unit);
                            if (entries.optIsNone()) {
                                yield new ResponseFailed(
                                        new ResponseFailedData("the source has no trace under that compile config"));
                            }
                            var stale = cache.compilesGet(unit).optIsNone();
                            if (!stale) {
                                var seen = new TSet<CompileId>();
                                var pending = new ArrayDeque<CompileId>();
                                pending.add(unit);
                                closure:
                                while (!pending.isEmpty()) {
                                    var at = pending.poll();
                                    if (!seen.add(at)) continue;
                                    var atSpec = cache.sourcesSpecOf(at.source());
                                    if (atSpec.optIsNone()) continue;
                                    switch (atSpec.optUnwrap()) {
                                        case SourceSpecAbsolute.Local sourceSpecAbsolute -> {
                                            if (dirty.contains(Path.of(sourceSpecAbsolute.path()))) {
                                                stale = true;
                                                break closure;
                                            }
                                        }
                                        case SourceSpecAbsolute.Remote sourceSpecAbsolute -> {}
                                        case SourceSpecAbsolute.Virtual sourceSpecAbsolute -> {}
                                    }
                                    for (var dep : cache.compilesDependencies(at)) pending.add(dep);
                                }
                            }
                            var json = new TList<JsonValue>();
                            for (var entry : entries.optUnwrap()) {
                                var at = Opt.some(entry.loc());
                                while (at.optIsSome()) {
                                    var here = at.optUnwrap();
                                    if (here.source() == sourceId.value()
                                            && here.expr()
                                                    .equals(Opt.some(
                                                            request.value().expr()))) {
                                        json.add(TraceEntryCodec.toValue(entry));
                                        break;
                                    }
                                    at = here.site();
                                }
                            }
                            yield new ResponseTrace(
                                    new ResponseTraceData(JsonValues.serialize(new JsonValueArray(json)), stale));
                        }
                        case RequestTools request -> {
                            var tools = new ArrayList<Tool>();
                            for (var tool : Tools.ALL) {
                                tools.add(new Tool(tool.toolArgsSchemaJson(), tool.toolDescription(), tool.toolName()));
                            }
                            yield new ResponseTools(new ResponseToolsData(tools));
                        }
                        case RequestTool request -> {
                            Opt<compilerxyz.main.langhelp.tools.Tool> toolOpt = Opt.none();
                            for (var tool : Tools.ALL) {
                                if (tool.toolName().equals(request.value().name())) toolOpt = Opt.some(tool);
                            }
                            if (toolOpt.optIsNone())
                                yield new ResponseFailed(new ResponseFailedData(
                                        "no tool named " + request.value().name()));
                            JsonValue parsed;
                            try {
                                parsed = JsonValues.parse(request.value().argsJson());
                            } catch (IOException e) {
                                yield new ResponseFailed(
                                        new ResponseFailedData("args_json is not JSON: " + e.getMessage()));
                            }
                            JsonValueObject args;
                            switch (parsed) {
                                case JsonValueObject json -> args = json;
                                case JsonValueArray json -> {
                                    yield new ResponseFailed(new ResponseFailedData("args_json must be an object"));
                                }
                                case JsonValueString json -> {
                                    yield new ResponseFailed(new ResponseFailedData("args_json must be an object"));
                                }
                                case JsonValueNumber json -> {
                                    yield new ResponseFailed(new ResponseFailedData("args_json must be an object"));
                                }
                                case JsonValueBoolean json -> {
                                    yield new ResponseFailed(new ResponseFailedData("args_json must be an object"));
                                }
                                case JsonValueNull json -> {
                                    yield new ResponseFailed(new ResponseFailedData("args_json must be an object"));
                                }
                            }
                            yield switch (toolOpt.optUnwrap().toolRun(cache, args)) {
                                case Result.Err<ToolResult, String> result ->
                                    new ResponseFailed(new ResponseFailedData(result.error()));
                                case Result.Ok<ToolResult, String> result -> {
                                    var edits = new ArrayList<Edit>();
                                    for (var edit : result.value().edits()) {
                                        Source source = switch (edit.source()) {
                                            case SourceSpecAbsolute.Local sourceSpecAbsolute ->
                                                new SourceLocal(new SourceLocalData(sourceSpecAbsolute.path()));
                                            case SourceSpecAbsolute.Remote sourceSpecAbsolute ->
                                                new SourceRemote(new SourceRemoteData(
                                                        edit.source().sourceSpecAbsoluteSpecKey()));
                                            case SourceSpecAbsolute.Virtual sourceSpecAbsolute ->
                                                throw new IllegalStateException(
                                                        "a tool produced an edit in a virtual source");
                                        };
                                        edits.add(new Edit(
                                                new Location(
                                                        switch (edit.expr()) {
                                                            case Opt.Some<Long> expr -> Optional.of(expr.value());
                                                            case Opt.None<Long> expr -> Optional.empty();
                                                        },
                                                        source),
                                                edit.path(),
                                                JsonValues.serialize(edit.value())));
                                    }
                                    yield new ResponseTool(new ResponseToolData(
                                            edits,
                                            JsonValues.serialize(result.value().report())));
                                }
                            };
                        }
                        case RequestArtifactRead request -> {
                            var unit = new CompileId(
                                    new CompileConfigId(request.value().importState()),
                                    cache.sourcesIdFor(spec(request.value().source())));
                            var body = cache.artifactsGet(
                                    new ArtifactIdSource(unit, request.value().index()));
                            if (body.optIsNone())
                                yield new ResponseFailed(
                                        new ResponseFailedData("no artifact with that index in that compile"));
                            yield new ResponseArtifactRead(new ResponseArtifactReadData(
                                    JsonValues.serialize(ArtifactJson.encodeArtifactBody(body.optUnwrap()))));
                        }
                        case RequestSourceRead request -> {
                            var spec = spec(request.value().source());
                            yield new ResponseSourceRead(new ResponseSourceReadData(
                                    switch (cache.sourcesGetText(spec)) {
                                        case Result.Ok<String, String> result -> Optional.of(result.value());
                                        case Result.Err<String, String> result -> Optional.empty();
                                    }));
                        }
                    };
                    protocol.protocolWrite(new ServerMessageRes(
                            new ServerMessageResData(jobVariant.message().id(), res)));
                }
            }
        }
    }

    private static SourceSpecAbsolute spec(Source source) {
        return switch (source) {
            case SourceLocal sourceVariant ->
                new SourceSpecAbsolute.Local(sourceVariant.value().path());
            case SourceRemote sourceVariant ->
                SourceSpecAbsolute.sourceSpecAbsoluteParseKey(
                        sourceVariant.value().spec());
        };
    }

    private Result<Artifact, String> exportArtifact(Source source, long compileConfig) {
        var spec = spec(source);
        var unit = new CompileId(new CompileConfigId(compileConfig), cache.sourcesIdFor(spec));
        var stored = cache.compilesGet(unit);
        if (stored.optIsNone()) return Result.err("the source has no compile under that compile config");
        Opt<Artifact> artifact = switch (stored.optUnwrap().result()) {
            case CompileResResult.Ok compileResResult -> compileResResult.artifact();
            case CompileResResult.Err compileResResult -> Opt.none();
        };
        if (artifact.optIsNone()) return Result.err("the compile exported nothing");
        return Result.ok(artifact.optUnwrap());
    }

    private void applyChanges(TList<ServeWatcher.Change> changes) {
        for (var change : changes) {
            switch (change) {
                case ServeWatcher.Change.Changed changeVariant -> invalidate(changeVariant.path(), false);
                case ServeWatcher.Change.Deleted changeVariant -> invalidate(changeVariant.path(), true);
                case ServeWatcher.Change.Overflow changeVariant -> {
                    for (var root : roots) markDirty(root);
                }
            }
        }
    }

    private void invalidate(Path path, boolean deleted) {
        var paths = new TreeSet<Path>();
        paths.add(path);
        for (var source : cache.compilesInvalidatePaths(TList.of(path.toString()))) {
            var spec = cache.sourcesSpecOf(source);
            if (spec.optIsNone()) continue;
            switch (spec.optUnwrap()) {
                case SourceSpecAbsolute.Local sourceSpecAbsolute -> paths.add(Path.of(sourceSpecAbsolute.path()));
                case SourceSpecAbsolute.Remote sourceSpecAbsolute -> {}
                case SourceSpecAbsolute.Virtual sourceSpecAbsolute -> {}
            }
        }
        for (var p : paths) {
            if (!roots.contains(p)) continue;
            if (p.equals(path) && deleted) {
                rootSessionClose(p);
                dirty.remove(p);
                queued.remove(p);
                protocol.protocolWrite(new ServerMessageEv(
                        new ServerMessageEvData(new AnnounceRemoved(new AnnounceRemovedData(p.toString())))));
            } else {
                markDirty(p);
            }
        }
    }

    private void markDirty(Path path) {
        queued.add(path);
        if (dirty.add(path))
            protocol.protocolWrite(new ServerMessageEv(
                    new ServerMessageEvData(new AnnounceDirty(new AnnounceDirtyData(path.toString())))));
    }

    private List<Compiled> runWave() {
        var wave = new TList<Path>();
        wave.addAll(queued);
        queued.clear();
        cache.compilesPrepare();
        var reported = new HashSet<CompileId>();
        var repaired = new HashSet<Path>();
        var out = new ArrayList<Compiled>();
        for (int rootIndex = 0; rootIndex < wave.size(); rootIndex++) {
            var root = wave.get(rootIndex);
            if (!Files.isRegularFile(root)) continue;
            var spec = new SourceSpecAbsolute.Local(root.toString());
            var session = cache.cacheSession();
            Sources.SourceResolved.Module module;
            switch (session.sourcesGet(ImportRequest.plain(spec))) {
                case Result.Err<Sources.SourceResolved, String> result -> {
                    session.close();
                    rootSessionClose(root);
                    var now = System.currentTimeMillis();
                    var error = new CompileError(
                            new Location(Optional.empty(), new SourceLocal(new SourceLocalData(root.toString()))),
                            result.error(),
                            List.of());
                    var compiled = new Compiled(
                            now,
                            List.of(error),
                            Optional.empty(),
                            0,
                            List.of(),
                            new SourceLocal(new SourceLocalData(root.toString())),
                            now);
                    protocol.protocolWrite(
                            new ServerMessageEv(new ServerMessageEvData(new AnnounceCompiled(compiled))));
                    out.add(compiled);
                    continue;
                }
                case Result.Ok<Sources.SourceResolved, String> result -> {
                    switch (result.value()) {
                        case Sources.SourceResolved.Module sourceResolved -> module = sourceResolved;
                        case Sources.SourceResolved.Bundle sourceResolved ->
                            throw new IllegalStateException("module path resolved to a bundle: " + root);
                    }
                }
            }
            var rootId = new CompileId(new CompileConfigId(0), module.id());
            var gx = GlobalContext.newContext(session, cache, session, cache, importCredentials);
            try {
                session.compilesGetOrCompute(rootId, spec, () -> {
                    var m = SourceModuleToModule.sourceModuleToModule(module.id(), module.module());
                    var cir = CompileModule.compileModuleId(gx, new CompileConfigId(0), m, new TList<>(), spec);
                    return new Compiles.CompileProduct(
                            cir.res(),
                            module.local(),
                            cir.deps(),
                            cir.fetches(),
                            cir.localData(),
                            cir.binds(),
                            cir.sites(),
                            cir.trace());
                });
            } catch (CacheDamaged e) {
                session.close();
                if (!repaired.add(root)) throw e;
                System.err.println("cache damaged (" + e.getMessage() + "): cleared, rebuilding");
                cache.cacheClear();
                reported.clear();
                wave.add(root);
                continue;
            }
            var pending = new ArrayDeque<CompileId>();
            pending.add(rootId);
            while (!pending.isEmpty()) {
                var unit = pending.poll();
                if (!reported.add(unit)) continue;
                for (var dep : cache.compilesDependencies(unit)) pending.add(dep);
                var stored = cache.compilesGet(unit);
                if (stored.optIsNone()) continue;
                var compiled = compiled(unit, stored.optUnwrap());
                protocol.protocolWrite(new ServerMessageEv(new ServerMessageEvData(new AnnounceCompiled(compiled))));
                out.add(compiled);
            }
            rootSessionClose(root);
            sessions.put(root, session);
        }
        for (var p : dirty)
            protocol.protocolWrite(new ServerMessageEv(
                    new ServerMessageEvData(new AnnounceSettled(new AnnounceSettledData(p.toString())))));
        dirty.clear();
        return out;
    }

    private void rootSessionClose(Path root) {
        var prior = sessions.getOpt(root);
        if (prior.optIsNone()) return;
        sessions.remove(root);
        prior.optUnwrap().close();
    }

    private Compiled compiled(CompileId unit, CompileRes res) {
        var errors = new ArrayList<CompileError>();
        var export = Optional.<Export>empty();
        switch (res.result()) {
            case CompileResResult.Ok compileResResult -> {
                if (compileResResult.artifact().optIsSome()) {
                    var described = ServeExport.exportDescribe(
                            cache, compileResResult.artifact().optUnwrap());
                    if (described.optIsSome()) export = Optional.of(described.optUnwrap());
                }
            }
            case CompileResResult.Err compileResResult -> {
                for (var e : compileResResult.errors()) {
                    var expr = e.loc().expr();
                    var location = new Location(
                            expr.optIsSome() ? Optional.of(expr.optUnwrap()) : Optional.empty(),
                            source(e.loc().source()));
                    for (var sub : e.errors()) {
                        errors.add(
                                switch (sub) {
                                    case ExprSubErr.Opaque exprSubErr ->
                                        new CompileError(location, exprSubErr.message(), List.of());
                                    case ExprSubErr.ImportFailed exprSubErr ->
                                        new CompileError(
                                                location,
                                                exprSubErr.reason(),
                                                List.of(new Related(
                                                        "the imported module",
                                                        new Location(Optional.empty(), source(exprSubErr.spec())))));
                                });
                    }
                }
            }
        }
        var logs = new ArrayList<Log>();
        for (var log : res.logs()) logs.add(new Log(log.timestampMs(), log.message()));
        return new Compiled(
                res.endMs(), errors, export, unit.compileConfig().value(), logs, source(unit.source()), res.startMs());
    }

    private Source source(SourceId id) {
        var spec = cache.sourcesSpecOf(id);
        if (spec.optIsNone()) throw new IllegalStateException("compile result names an unknown source id: " + id);
        return source(spec.optUnwrap());
    }

    static Source source(SourceSpecAbsolute spec) {
        return switch (spec) {
            case SourceSpecAbsolute.Local sourceSpecAbsolute ->
                new SourceLocal(new SourceLocalData(sourceSpecAbsolute.path()));
            case SourceSpecAbsolute.Remote sourceSpecAbsolute ->
                new SourceRemote(new SourceRemoteData(sourceSpecAbsolute.sourceSpecAbsoluteSpecKey()));
            case SourceSpecAbsolute.Virtual sourceSpecAbsolute ->
                new SourceRemote(new SourceRemoteData(sourceSpecAbsolute.sourceSpecAbsoluteSpecKey()));
        };
    }
}
