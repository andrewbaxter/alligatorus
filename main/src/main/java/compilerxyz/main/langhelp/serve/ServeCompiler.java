package compilerxyz.main.langhelp.serve;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.ArtifactBody;
import compilerxyz.main.artifact.ArtifactIdSource;
import compilerxyz.main.artifact.ArtifactJson;
import compilerxyz.main.eval.CompileConfigId;
import compilerxyz.main.eval.CompileId;
import compilerxyz.main.eval.CompileRes;
import compilerxyz.main.eval.CompileResResult;
import compilerxyz.main.eval.ExprSubErr;
import compilerxyz.main.eval.SourceId;
import compilerxyz.main.eval.TraceEntry;
import compilerxyz.main.eval.TypeMetadata;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.gen.codec.ArtifactTypeMetadataTypedCodec;
import compilerxyz.main.gen.codec.TraceEntryCodec;
import compilerxyz.main.langhelp.ArtifactResolve;
import compilerxyz.main.langhelp.CacheView;
import compilerxyz.main.langhelp.cache.CacheReal;
import compilerxyz.main.langhelp.tools.ToolResult;
import compilerxyz.main.langhelp.tools.Tools;
import compilerxyz.main.langserver.AnnounceCompiled;
import compilerxyz.main.langserver.AnnounceDirty;
import compilerxyz.main.langserver.AnnounceDirtyData;
import compilerxyz.main.langserver.AnnounceProject;
import compilerxyz.main.langserver.AnnounceRemoved;
import compilerxyz.main.langserver.AnnounceRemovedData;
import compilerxyz.main.langserver.AnnounceSettled;
import compilerxyz.main.langserver.AnnounceSettledData;
import compilerxyz.main.langserver.Call;
import compilerxyz.main.langserver.ClientMessage;
import compilerxyz.main.langserver.CompileError;
import compilerxyz.main.langserver.Compiled;
import compilerxyz.main.langserver.Edit;
import compilerxyz.main.langserver.Export;
import compilerxyz.main.langserver.FileState;
import compilerxyz.main.langserver.Location;
import compilerxyz.main.langserver.Log;
import compilerxyz.main.langserver.Project;
import compilerxyz.main.langserver.Related;
import compilerxyz.main.langserver.RequestArtifactRead;
import compilerxyz.main.langserver.RequestCalls;
import compilerxyz.main.langserver.RequestExportList;
import compilerxyz.main.langserver.RequestExportRead;
import compilerxyz.main.langserver.RequestFileState;
import compilerxyz.main.langserver.RequestFlush;
import compilerxyz.main.langserver.RequestPause;
import compilerxyz.main.langserver.RequestSourceRead;
import compilerxyz.main.langserver.RequestTool;
import compilerxyz.main.langserver.RequestTools;
import compilerxyz.main.langserver.RequestTrace;
import compilerxyz.main.langserver.Response;
import compilerxyz.main.langserver.ResponseArtifactRead;
import compilerxyz.main.langserver.ResponseArtifactReadData;
import compilerxyz.main.langserver.ResponseCalls;
import compilerxyz.main.langserver.ResponseCallsData;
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
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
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
    private final CacheView cache;
    private final ServeWatcher watcher;
    private final ServeProtocol protocol;
    private final LinkedBlockingQueue<Job> jobs = new LinkedBlockingQueue<>();
    private boolean paused = false;
    private final TreeSet<Path> roots = new TreeSet<>();
    private final TMap<Path, TreeSet<String>> rootModules = new TMap<>();
    private Opt<Project> announced = Opt.none();
    private final TreeSet<Path> queued = new TreeSet<>();
    private final TreeSet<Path> dirty = new TreeSet<>();

    public ServeCompiler(Path dir, CacheView cache, ServeWatcher watcher, ServeProtocol protocol) {
        this.dir = dir;
        this.cache = cache;
        this.watcher = watcher;
        this.protocol = protocol;
    }

    public void compilerPost(Job job) {
        jobs.add(job);
    }

    public void compilerRun() {
        rootsSet(rootsScan());
        runWave();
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
                    for (var root : roots) cache.cacheViewRootForget(root.toString());
                    return;
                }
                case Job.Changes jobVariant -> {
                    applyChanges(jobVariant.changes());
                    if (paused) announceProject();
                    else runWave();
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
                            for (var unit : cache.cacheViewUnitsOf(cache.cacheViewSourceId(
                                    new SourceSpecAbsolute.Local(request.value().path())))) {
                                var stored = cache.cacheViewCompile(unit);
                                if (stored.optIsSome()) compiles.add(compiled(unit, stored.optUnwrap()));
                            }
                            yield new ResponseFileState(new FileState(
                                    compiles,
                                    dirty.contains(Path.of(request.value().path()))));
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
                        case RequestCalls request -> {
                            var spec = spec(request.value().source());
                            var sourceId = cache.cacheViewSourceId(spec);
                            var unit = new CompileId(
                                    new CompileConfigId(request.value().importState()), sourceId);
                            var entries = cache.cacheViewTrace(unit);
                            if (entries.optIsNone()) {
                                yield new ResponseFailed(
                                        new ResponseFailedData("the source has no trace under that compile config"));
                            }
                            var calls = new ArrayList<Call>();
                            var seen = new TSet<Long>();
                            for (var entry : entries.optUnwrap()) {
                                if (entry.loc().source() != sourceId.value()
                                        || entry.loc().expr().optIsNone()) continue;
                                var expr = entry.loc().expr().optUnwrap();
                                switch (entry.variant()) {
                                    case TraceEntry.Variant.Call variant -> {
                                        if (!seen.add(expr)) continue;
                                        JsonValueObject callee;
                                        switch (metadataBody(variant.callee())) {
                                            case Result.Ok<JsonValueObject, String> result -> callee = result.value();
                                            case Result.Err<JsonValueObject, String> result -> {
                                                yield new ResponseFailed(new ResponseFailedData(result.error()));
                                            }
                                        }
                                        var ret = callee.get(TypeMetadata.KEY_RET);
                                        if (ret.optIsNone()) {
                                            calls.add(new Call(expr, Optional.empty(), Optional.empty()));
                                            continue;
                                        }
                                        var typed = ArtifactTypeMetadataTypedCodec.fromValue(ret.optUnwrap());
                                        Opt<String> name = Opt.none();
                                        if (typed.metadata().optIsSome()) {
                                            switch (metadataBody(
                                                    typed.metadata().optUnwrap())) {
                                                case Result.Ok<JsonValueObject, String> result -> {
                                                    var found = result.value().get(TypeMetadata.KEY_NAME);
                                                    if (found.optIsSome()) {
                                                        switch (found.optUnwrap()) {
                                                            case JsonValueString json -> name = Opt.some(json.value());
                                                            case JsonValueObject json -> {
                                                                yield new ResponseFailed(new ResponseFailedData(
                                                                        "a type's name must be a string"));
                                                            }
                                                            case JsonValueArray json -> {
                                                                yield new ResponseFailed(new ResponseFailedData(
                                                                        "a type's name must be a string"));
                                                            }
                                                            case JsonValueNumber json -> {
                                                                yield new ResponseFailed(new ResponseFailedData(
                                                                        "a type's name must be a string"));
                                                            }
                                                            case JsonValueBoolean json -> {
                                                                yield new ResponseFailed(new ResponseFailedData(
                                                                        "a type's name must be a string"));
                                                            }
                                                            case JsonValueNull json -> {
                                                                yield new ResponseFailed(new ResponseFailedData(
                                                                        "a type's name must be a string"));
                                                            }
                                                        }
                                                    }
                                                }
                                                case Result.Err<JsonValueObject, String> result -> {
                                                    yield new ResponseFailed(new ResponseFailedData(result.error()));
                                                }
                                            }
                                        }
                                        Opt<Source> typeSource = Opt.none();
                                        if (typed.identity().optIsSome()) {
                                            switch (typed.identity().optUnwrap()) {
                                                case Unique.Builtin unique -> {}
                                                case Unique.Source unique -> {
                                                    var typeSpec = cache.cacheViewSourceSpec(unique.creation()
                                                            .compileId()
                                                            .source());
                                                    if (typeSpec.optIsSome())
                                                        typeSource = Opt.some(source(typeSpec.optUnwrap()));
                                                }
                                            }
                                        }
                                        calls.add(new Call(
                                                expr,
                                                name.optIsSome() ? Optional.of(name.optUnwrap()) : Optional.empty(),
                                                typeSource.optIsSome()
                                                        ? Optional.of(typeSource.optUnwrap())
                                                        : Optional.empty()));
                                    }
                                    case TraceEntry.Variant.Bind variant -> {}
                                    case TraceEntry.Variant.ScopeUse variant -> {}
                                    case TraceEntry.Variant.Flow variant -> {}
                                    case TraceEntry.Variant.FieldDef variant -> {}
                                    case TraceEntry.Variant.FieldUse variant -> {}
                                }
                            }
                            yield new ResponseCalls(new ResponseCallsData(calls, stale(unit)));
                        }
                        case RequestTrace request -> {
                            var spec = spec(request.value().source());
                            var sourceId = cache.cacheViewSourceId(spec);
                            var unit = new CompileId(
                                    new CompileConfigId(request.value().importState()), sourceId);
                            var entries = cache.cacheViewTrace(unit);
                            if (entries.optIsNone()) {
                                yield new ResponseFailed(
                                        new ResponseFailedData("the source has no trace under that compile config"));
                            }
                            var stale = stale(unit);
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
                                    cache.cacheViewSourceId(spec(request.value().source())));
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
                                    switch (cache.cacheViewSourceText(spec)) {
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

    private boolean stale(CompileId unit) {
        if (cache.cacheViewCompile(unit).optIsNone()) return true;
        var seen = new TSet<CompileId>();
        var pending = new ArrayDeque<CompileId>();
        pending.add(unit);
        while (!pending.isEmpty()) {
            var at = pending.poll();
            if (!seen.add(at)) continue;
            var atSpec = cache.cacheViewSourceSpec(at.source());
            if (atSpec.optIsNone()) continue;
            switch (atSpec.optUnwrap()) {
                case SourceSpecAbsolute.Local sourceSpecAbsolute -> {
                    if (dirty.contains(Path.of(sourceSpecAbsolute.path()))) return true;
                }
                case SourceSpecAbsolute.Remote sourceSpecAbsolute -> {}
                case SourceSpecAbsolute.Virtual sourceSpecAbsolute -> {}
            }
            for (var dep : cache.cacheViewDependencies(at)) pending.add(dep);
        }
        return false;
    }

    private Result<JsonValueObject, String> metadataBody(Artifact artifact) {
        return switch (ArtifactResolve.artifactResolveBody(cache, artifact)) {
            case Result.Ok<ArtifactBody, String> result ->
                switch (result.value().data()) {
                    case JsonValueObject json -> Result.ok(json);
                    case JsonValueArray json -> Result.err("type metadata must be a JSON object");
                    case JsonValueString json -> Result.err("type metadata must be a JSON object");
                    case JsonValueNumber json -> Result.err("type metadata must be a JSON object");
                    case JsonValueBoolean json -> Result.err("type metadata must be a JSON object");
                    case JsonValueNull json -> Result.err("type metadata must be a JSON object");
                };
            case Result.Err<ArtifactBody, String> result -> Result.err(result.error());
        };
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
        var unit = new CompileId(new CompileConfigId(compileConfig), cache.cacheViewSourceId(spec));
        var stored = cache.cacheViewCompile(unit);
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
                case ServeWatcher.Change.Changed changeVariant -> {
                    var path = changeVariant.path();
                    if (rootIs(path) && roots.add(path)) markDirty(path);
                    invalidate(path, false);
                }
                case ServeWatcher.Change.Deleted changeVariant -> invalidate(changeVariant.path(), true);
                case ServeWatcher.Change.Overflow changeVariant -> {
                    rootsSet(rootsScan());
                    for (var root : roots) markDirty(root);
                }
            }
        }
    }

    private void announceProject() {
        var modules = new TreeSet<String>();
        var rootPaths = new ArrayList<String>();
        for (var root : roots) {
            rootPaths.add(root.toString());
            modules.add(root.toString());
            var known = rootModules.getOpt(root);
            if (known.optIsSome()) modules.addAll(known.optUnwrap());
        }
        var project = new Project(new ArrayList<>(modules), rootPaths);
        if (announced.optIsSome() && announced.optUnwrap().equals(project)) return;
        announced = Opt.some(project);
        protocol.protocolWrite(new ServerMessageEv(new ServerMessageEvData(new AnnounceProject(project))));
    }

    private boolean rootIs(Path path) {
        if (!path.startsWith(dir) || !CacheReal.isModulePath(path.toString())) return false;
        var relative = dir.relativize(path);
        for (int i = 0; i < relative.getNameCount() - 1; i++) {
            if (relative.getName(i).toString().startsWith(".")) return false;
        }
        var name = relative.getFileName().toString();
        var stem = name.substring(0, name.lastIndexOf('.'));
        return stem.equals("root") || stem.startsWith("root_");
    }

    private TreeSet<Path> rootsScan() {
        var out = new TreeSet<Path>();
        rootsScanDir(dir, out);
        return out;
    }

    private void rootsScanDir(Path at, TreeSet<Path> out) {
        try (var entries = Files.newDirectoryStream(at)) {
            for (var entry : entries) {
                if (Files.isDirectory(entry, LinkOption.NOFOLLOW_LINKS)) {
                    if (!entry.getFileName().toString().startsWith(".")) rootsScanDir(entry, out);
                } else if (Files.isRegularFile(entry) && rootIs(entry)) {
                    out.add(entry);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("serve: cannot scan " + at + " for roots", e);
        }
    }

    private void rootsSet(TreeSet<Path> next) {
        for (var root : roots) {
            if (next.contains(root)) continue;
            rootForget(root);
        }
        for (var root : next) {
            if (!roots.contains(root)) markDirty(root);
        }
        roots.clear();
        roots.addAll(next);
    }

    private void rootForget(Path root) {
        rootModules.remove(root);
        cache.cacheViewRootForget(root.toString());
        dirty.remove(root);
        queued.remove(root);
        protocol.protocolWrite(new ServerMessageEv(
                new ServerMessageEvData(new AnnounceRemoved(new AnnounceRemovedData(root.toString())))));
    }

    private void invalidate(Path path, boolean deleted) {
        var paths = new TreeSet<Path>();
        paths.add(path);
        for (var source : cache.cacheViewInvalidatePaths(TList.of(path.toString()))) {
            var spec = cache.cacheViewSourceSpec(source);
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
                rootForget(p);
                roots.remove(p);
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
        cache.cacheViewPrepare();
        var reported = new HashSet<CompileId>();
        var out = new ArrayList<Compiled>();
        for (int rootIndex = 0; rootIndex < wave.size(); rootIndex++) {
            var root = wave.get(rootIndex);
            if (!Files.isRegularFile(root)) continue;
            CompileId rootId;
            switch (cache.cacheViewCompileRoot(root.toString())) {
                case Result.Err<CompileId, String> result -> {
                    rootModules.remove(root);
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
                case Result.Ok<CompileId, String> result -> rootId = result.value();
            }
            var reached = new TreeSet<String>();
            var reachedSeen = new TSet<CompileId>();
            var reachedPending = new ArrayDeque<CompileId>();
            reachedPending.add(rootId);
            while (!reachedPending.isEmpty()) {
                var unit = reachedPending.poll();
                if (!reachedSeen.add(unit)) continue;
                var spec = cache.cacheViewSourceSpec(unit.source());
                if (spec.optIsSome()) {
                    switch (spec.optUnwrap()) {
                        case SourceSpecAbsolute.Local sourceSpecAbsolute -> reached.add(sourceSpecAbsolute.path());
                        case SourceSpecAbsolute.Remote sourceSpecAbsolute -> {}
                        case SourceSpecAbsolute.Virtual sourceSpecAbsolute -> {}
                    }
                }
                for (var dep : cache.cacheViewDependencies(unit)) reachedPending.add(dep);
            }
            rootModules.put(root, reached);
            var pending = new ArrayDeque<CompileId>();
            pending.add(rootId);
            while (!pending.isEmpty()) {
                var unit = pending.poll();
                if (!reported.add(unit)) continue;
                for (var dep : cache.cacheViewDependencies(unit)) pending.add(dep);
                var stored = cache.cacheViewCompile(unit);
                if (stored.optIsNone()) continue;
                var compiled = compiled(unit, stored.optUnwrap());
                protocol.protocolWrite(new ServerMessageEv(new ServerMessageEvData(new AnnounceCompiled(compiled))));
                out.add(compiled);
            }
        }
        announceProject();
        for (var p : dirty)
            protocol.protocolWrite(new ServerMessageEv(
                    new ServerMessageEvData(new AnnounceSettled(new AnnounceSettledData(p.toString())))));
        dirty.clear();
        return out;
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
        var spec = cache.cacheViewSourceSpec(id);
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
