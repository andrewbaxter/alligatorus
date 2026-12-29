package compilerxyz.main.tests;

import com.google.gson.stream.JsonWriter;
import compilerxyz.main.artifact.ArtifactBody;
import compilerxyz.main.artifact.ArtifactBodyExporter;
import compilerxyz.main.artifact.ArtifactIdSource;
import compilerxyz.main.artifact.Artifacts;
import compilerxyz.main.eval.BindSite;
import compilerxyz.main.eval.BindUse;
import compilerxyz.main.eval.CompileConfigId;
import compilerxyz.main.eval.CompileId;
import compilerxyz.main.eval.CompileRes;
import compilerxyz.main.eval.CompileResResult;
import compilerxyz.main.eval.ExprErr;
import compilerxyz.main.eval.ImportRequest;
import compilerxyz.main.eval.SourceId;
import compilerxyz.main.eval.TraceEntry;
import compilerxyz.main.gen.codec.SourceModuleCodec;
import compilerxyz.main.langhelp.Compile;
import compilerxyz.main.langhelp.Compile.CompileResult;
import compilerxyz.main.langhelp.CompileConfigs;
import compilerxyz.main.langhelp.Compiles;
import compilerxyz.main.langhelp.GlobalContext;
import compilerxyz.main.langhelp.ImportCredentials;
import compilerxyz.main.langhelp.Sources;
import compilerxyz.main.langhelp.cache.CacheClient;
import compilerxyz.main.langhelp.cache.CacheReal;
import compilerxyz.main.langhelp.tools.ToolEdit;
import compilerxyz.main.langhelp.tools.ToolModule;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.main.safejson.JsonValueArray;
import compilerxyz.main.safejson.JsonValueBoolean;
import compilerxyz.main.safejson.JsonValueNull;
import compilerxyz.main.safejson.JsonValueNumber;
import compilerxyz.main.safejson.JsonValueNumberInt;
import compilerxyz.main.safejson.JsonValueObject;
import compilerxyz.main.safejson.JsonValueString;
import compilerxyz.main.safejson.JsonValues;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.main.syntax.SourceSpecAbsolute.Virtual;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Pair;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import compilerxyz.prelude.util.TOrderedMap;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.util.Textifier;
import org.objectweb.asm.util.TraceClassVisitor;

public final class Helpers {
    private Helpers() {}

    public static ArtifactBody artifactByTag(TestArtifacts artifacts, String tag) {
        var found = artifactsByTag(artifacts, tag);
        if (found.size() > 1) {
            throw new AssertionError("multiple artifacts with exporter tag " + tag);
        }
        if (found.isEmpty()) {
            throw new AssertionError("no artifact with exporter tag " + tag);
        }
        return found.get(0);
    }

    public static TList<ArtifactBody> artifactsByTag(TestArtifacts artifacts, String tag) {
        var found = new TList<ArtifactBody>();
        for (var entry : artifacts.data.entrySet()) {
            var body = entry.getValue();
            var matches = switch (body.exporter()) {
                case ArtifactBodyExporter.Body artifactBodyExporter ->
                    switch (artifactBodyExporter.inner().data()) {
                        case JsonValueString json -> json.value().equals(tag);
                        case JsonValueNull json -> false;
                        case JsonValueBoolean json -> false;
                        case JsonValueNumber json -> false;
                        case JsonValueArray json -> false;
                        case JsonValueObject json -> false;
                    };
                case ArtifactBodyExporter.Root artifactBodyExporter -> false;
                case ArtifactBodyExporter.SourceRef artifactBodyExporter -> false;
            };
            if (matches) found.add(body);
        }
        return found;
    }

    public static JsonValue jsonRedacted(JsonValue value) {
        return switch (value) {
            case JsonValueObject json -> {
                var out = new TOrderedMap<String, JsonValue>();
                for (var k : json.keys()) {
                    var v = json.get(k).optUnwrap();
                    var redacted = switch (v) {
                        case JsonValueString jsonVariant ->
                            k.equals("compiled_bytecode") || k.equals("bytecode") ? jsonStr("BYTECODE") : v;
                        case JsonValueNumber jsonVariant -> v;
                        case JsonValueNull jsonVariant -> v;
                        case JsonValueBoolean jsonVariant -> v;
                        case JsonValueArray jsonVariant -> k.equals("locs") ? jsonStr("LOCS") : jsonRedacted(v);
                        case JsonValueObject jsonVariant -> {
                            var someOpt = jsonVariant.get("some");
                            boolean someIsString = someOpt.optIsSome()
                                    && switch (someOpt.optUnwrap()) {
                                        case JsonValueString ignored2 -> true;
                                        case JsonValueNumber ignored2 -> false;
                                        case JsonValueNull ignored2 -> false;
                                        case JsonValueBoolean ignored2 -> false;
                                        case JsonValueArray ignored2 -> false;
                                        case JsonValueObject ignored2 -> false;
                                    };
                            if (k.equals("compiled_bytecode") && someIsString) {
                                yield jsonObj(jsonField("some", jsonStr("BYTECODE")));
                            }
                            yield jsonRedacted(v);
                        }
                    };
                    out.put(k, redacted);
                }
                yield new JsonValueObject(out);
            }
            case JsonValueArray json -> {
                var out = new TList<JsonValue>(json.len());
                for (var e : json.elements()) out.add(Helpers.jsonRedacted(e));
                yield new JsonValueArray(out);
            }
            case JsonValueNull json -> json;
            case JsonValueBoolean json -> json;
            case JsonValueNumber json -> json;
            case JsonValueString json -> json;
        };
    }

    @SafeVarargs
    public static JsonValueObject jsonObj(Pair<String, JsonValue>... entries) {
        var m = new TOrderedMap<String, JsonValue>(entries.length);
        for (var e : entries) m.put(e.first(), e.second());
        return new JsonValueObject(m);
    }

    public static JsonValueArray jsonArr(JsonValue... elements) {
        return new JsonValueArray(TList.of(elements));
    }

    public static Pair<String, JsonValue> jsonField(String key, JsonValue value) {
        return new Pair<>(key, value);
    }

    public static JsonValueString jsonStr(String value) {
        return new JsonValueString(value);
    }

    public static JsonValueNumberInt jsonNum(long value) {
        return new JsonValueNumberInt(value);
    }

    public static Result<CompileResult, TList<ExprErr>> compile(GlobalContext gx, SourceSpecAbsolute entry) {
        var resolved = switch (gx.sources.sourcesGet(ImportRequest.plain(entry))) {
            case Result.Err<Sources.SourceResolved, String> result ->
                throw new AssertionError("test entry does not resolve: " + result.error());
            case Result.Ok<Sources.SourceResolved, String> result -> result.value();
        };
        return switch (resolved) {
            case Sources.SourceResolved.Module sourceResolved -> Compile.compile(gx, entry, sourceResolved);
            case Sources.SourceResolved.Bundle sourceResolved ->
                throw new AssertionError("test entry is a bundle: " + entry);
        };
    }

    public static CompileResult compileCaptured(TMap<String, SourceModule> modules) {
        var gx = newGx(modules);
        gx.captureBytecode = true;
        var res = compile(gx, new Virtual("main"));
        Result.Ok<CompileResult, TList<ExprErr>> ok;
        switch (res) {
            case Result.Ok<CompileResult, TList<ExprErr>> result -> ok = result;
            case Result.Err<CompileResult, TList<ExprErr>> result -> throw new AssertionError("compile failed: " + res);
        }
        return ok.value();
    }

    public static String disassembled(CompileResult result, String binaryName) {
        var bytesOpt = result.bytecode().getOpt(binaryName);
        if (bytesOpt.optIsNone()) {
            throw new AssertionError("no captured bytecode for " + binaryName + "; captured: "
                    + result.bytecode().keySet());
        }
        return disassembledBytes(bytesOpt.optUnwrap());
    }

    public static String disassembledBytes(byte[] bytes) {
        var reader = new ClassReader(bytes);
        var writer = new StringWriter();
        reader.accept(
                new TraceClassVisitor(null, new Textifier(), new PrintWriter(writer)),
                ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        return writer.toString();
    }

    public enum ModulePrepare {
        PLAIN,
        ANNOTATED;

        public TList<SourceExpr> modulePrepare(TestMb mb, TList<SourceExpr> exprs) {
            return switch (this) {
                case PLAIN -> exprs;
                case ANNOTATED -> {
                    var out = new TList<SourceExpr>(exprs.size());
                    for (var expr : exprs) out.add(mb.annotatedAll(expr));
                    yield out;
                }
            };
        }
    }

    public static void writeModulePrepared(ModulePrepare prepare, TestMb mb, Path file, TList<SourceExpr> exprs)
            throws IOException {
        writeModule(file, prepare.modulePrepare(mb, exprs));
    }

    public static void writeModule(Path file, TList<SourceExpr> exprs) throws IOException {
        var sw = new StringWriter();
        var writer = new JsonWriter(sw);
        writer.setSerializeNulls(true);
        writer.setIndent("  ");
        SourceModuleCodec.encode(writer, new SourceModule.V1(exprs));
        writer.close();
        Files.writeString(file, sw.toString());
    }

    public static void applyToolEdits(Iterable<ToolEdit> edits) throws IOException {
        for (var edit : edits) {
            var file = Path.of(((SourceSpecAbsolute.Local) edit.source()).path());
            var module = JsonValues.parse(Files.readString(file));
            var path = new TList<String>();
            for (var segment : edit.path().split("\\.")) {
                if (!segment.isEmpty()) path.add(segment);
            }
            var edited = switch (edit.expr()) {
                case Opt.None<Long> expr -> setToolPath(module, path, 0, edit.value());
                case Opt.Some<Long> expr -> setToolPathAt(module, expr.value(), path, edit.value());
            };
            var max = new long[] {-1};
            toolIdsMax(edited, max);
            Files.writeString(file, JsonValues.serialize(toolIdsFresh(edited, max)));
        }
    }

    private static JsonValue setToolPathAt(JsonValue value, long id, TList<String> path, JsonValue replacement) {
        return switch (value) {
            case JsonValueObject json -> {
                var idOpt = json.get("id");
                var matches = idOpt.optIsSome()
                        && switch (idOpt.optUnwrap()) {
                            case JsonValueNumberInt jsonValue -> jsonValue.value() == id;
                            default -> false;
                        };
                if (matches) yield setToolPath(json, path, 0, replacement);
                var out = new TOrderedMap<String, JsonValue>();
                for (var key : json.keys()) {
                    out.put(
                            key,
                            ToolModule.jsonExprField(
                                    key,
                                    json.get(key).optUnwrap(),
                                    inner -> setToolPathAt(inner, id, path, replacement)));
                }
                yield new JsonValueObject(out);
            }
            case JsonValueArray json -> {
                var out = new TList<JsonValue>(json.len());
                for (var element : json.elements()) out.add(setToolPathAt(element, id, path, replacement));
                yield new JsonValueArray(out);
            }
            default -> value;
        };
    }

    private static JsonValue setToolPath(JsonValue at, TList<String> path, int index, JsonValue value) {
        if (index == path.size()) return value;
        var segment = path.get(index);
        var slice = segment.indexOf('[');
        if (slice >= 0 && index == path.size() - 1) {
            var bounds = segment.substring(slice + 1, segment.length() - 1).split(":");
            var begin = Integer.parseInt(bounds[0]);
            var end = Integer.parseInt(bounds[1]);
            var list = (JsonValueArray)
                    ((JsonValueObject) at).get(segment.substring(0, slice)).optUnwrap();
            var out = new TList<JsonValue>();
            for (int i = 0; i < begin; i++) out.add(list.elements().get(i));
            out.addAll(((JsonValueArray) value).elements());
            for (int i = end; i < list.len(); i++) out.add(list.elements().get(i));
            return setToolPath(at, TList.from(List.of(segment.substring(0, slice))), 0, new JsonValueArray(out));
        }
        var object = (JsonValueObject) at;
        var out = new TOrderedMap<String, JsonValue>();
        for (var key : object.keys()) {
            var inner = object.get(key).optUnwrap();
            out.put(key, key.equals(segment) ? setToolPath(inner, path, index + 1, value) : inner);
        }
        return new JsonValueObject(out);
    }

    private static void toolIdsMax(JsonValue value, long[] max) {
        switch (value) {
            case JsonValueObject json -> {
                for (var key : json.keys()) {
                    var inner = json.get(key).optUnwrap();
                    switch (inner) {
                        case JsonValueNumberInt number
                        when key.equals("id") -> max[0] = Math.max(max[0], number.value());
                        default -> {
                            for (var expr : ToolModule.jsonExprFieldExprs(key, inner)) toolIdsMax(expr, max);
                        }
                    }
                }
            }
            case JsonValueArray json -> {
                for (var element : json.elements()) toolIdsMax(element, max);
            }
            default -> {}
        }
    }

    private static JsonValue toolIdsFresh(JsonValue value, long[] max) {
        return switch (value) {
            case JsonValueObject json -> {
                var out = new TOrderedMap<String, JsonValue>();
                for (var key : json.keys()) {
                    var inner = json.get(key).optUnwrap();
                    switch (inner) {
                        case JsonValueNumberInt number
                        when key.equals("id") && number.value() < 0 -> {
                            max[0]++;
                            out.put(key, new JsonValueNumberInt(max[0]));
                        }
                        default -> out.put(key, ToolModule.jsonExprField(key, inner, expr -> toolIdsFresh(expr, max)));
                    }
                }
                yield new JsonValueObject(out);
            }
            case JsonValueArray json -> {
                var out = new TList<JsonValue>(json.len());
                for (var element : json.elements()) out.add(toolIdsFresh(element, max));
                yield new JsonValueArray(out);
            }
            default -> value;
        };
    }

    public static TList<SourceExpr> readModule(Path file) throws IOException {
        return switch (SourceModuleCodec.deserialize(Files.readString(file))) {
            case SourceModule.V1 module -> module.exprs();
        };
    }

    public static Compile.CompileResult compileOk(Path entry, Path cacheDir) {
        try (var cache = new CacheReal(cacheDir)) {
            var res = compile(newGxReal(cache), new SourceSpecAbsolute.Local(entry.toString()));
            Result.Ok<Compile.CompileResult, ?> ok;
            switch (res) {
                case Result.Ok<Compile.CompileResult, ?> result -> ok = result;
                case Result.Err<Compile.CompileResult, ?> result -> throw new AssertionError("compile failed: " + res);
            }
            return ok.value();
        }
    }

    public static GlobalContext newGx(TMap<String, SourceModule> modules) {
        return newGxWithArtifacts(modules).gx();
    }

    public static ImportCredentials emptyImportCredentials() {
        return ImportCredentials.none();
    }

    public static GlobalContext newGxReal(CacheReal cache) {
        var session = cache.cacheSession(CacheClient.local());
        return GlobalContext.newContext(session, cache, session, cache, emptyImportCredentials());
    }

    public static GxAndArtifacts newGxWithArtifacts(TMap<String, SourceModule> modules) {
        return newGxWithArtifacts(modules, emptyImportCredentials());
    }

    public static GxAndArtifacts newGxWithArtifacts(
            TMap<String, SourceModule> modules, ImportCredentials importCredentials) {
        var sources = new TMap<String, Sources.SourceResolved.Module>();
        long i = 0;
        for (var entry : modules.entrySet()) {
            sources.put(
                    entry.getKey(), new Sources.SourceResolved.Module(new SourceId(i), entry.getValue(), Opt.none()));
            i++;
        }
        var artifacts = new TestArtifacts();
        var testSources = new TestSources(sources);
        var gx = GlobalContext.newContext(
                testSources, artifacts, new TestCompiles(), new TestCompileConfigs(), importCredentials);

        return new GxAndArtifacts(gx, artifacts, testSources);
    }

    public record GxAndArtifacts(GlobalContext gx, TestArtifacts artifacts, TestSources sources) {}

    public static final class TestCompileConfigs implements CompileConfigs {
        private final TMap<String, CompileConfigId> ids = new TMap<>();
        private long next = 1;

        @Override
        public synchronized CompileConfigId compileConfigsIntern(CompileConfigId parent, String key, SourceId minting) {
            var mapKey = parent.value() + ":" + key;
            var found = ids.getOpt(mapKey);
            if (found.optIsSome()) return found.optUnwrap();
            var id = new CompileConfigId(next);
            next++;
            ids.put(mapKey, id);
            return id;
        }
    }

    public static final class TestArtifacts implements Artifacts {
        public final TMap<ArtifactIdSource, ArtifactBody> data = new TMap<>();

        @Override
        public synchronized Opt<ArtifactBody> artifactsGet(ArtifactIdSource id) {
            return data.getOpt(id);
        }

        @Override
        public synchronized void artifactsSet(ArtifactIdSource id, ArtifactBody body) {
            data.put(id, body);
        }
    }

    public static final class TestCompiles implements Compiles {
        private final TMap<CompileId, Entry> entries = new TMap<>();
        private final ReentrantLock mapLock = new ReentrantLock();

        private static final class Entry {
            final ReentrantLock lock = new ReentrantLock();
            Opt<CompileRes> value = Opt.none();
            TList<CompileId> deps = new TList<>();
            TMap<BindSite, BindUse> binds = new TMap<>();
            TList<TraceEntry> trace = new TList<>();
        }

        @Override
        public void compilesPrepare() {}

        @Override
        public CompileRes compilesGetOrCompute(
                CompileId id, SourceSpecAbsolute spec, Supplier<Compiles.CompileProduct> compute) {
            Entry e;
            mapLock.lock();
            try {
                e = entries.computeIfAbsentT(id, k -> new Entry());
            } finally {
                mapLock.unlock();
            }
            e.lock.lock();
            try {
                if (e.value.optIsSome()) return e.value.optUnwrap();
                var product = compute.get();
                e.value = Opt.some(product.res());
                e.deps = product.deps();
                e.binds = product.binds();
                e.trace = product.trace();
                return product.res();
            } finally {
                e.lock.unlock();
            }
        }

        public TList<String> compilesLogMessagesMerged() {
            var out = new TList<String>();
            mapLock.lock();
            try {
                for (var e : entries.entrySet()) {
                    var value = e.getValue().value;
                    if (value.optIsNone()) continue;
                    for (var log : value.optUnwrap().logs()) out.add(log.message());
                }
            } finally {
                mapLock.unlock();
            }
            return out;
        }

        public TList<TraceEntry> compilesTracesMerged() {
            var out = new TList<TraceEntry>();
            mapLock.lock();
            try {
                for (var e : entries.entrySet()) out.addAll(e.getValue().trace);
            } finally {
                mapLock.unlock();
            }
            return out;
        }

        public TMap<BindSite, BindUse> compilesBindsMerged() {
            var out = new TMap<BindSite, BindUse>();
            mapLock.lock();
            try {
                for (var e : entries.entrySet()) {
                    for (var bind : e.getValue().binds.entrySet()) {
                        out.put(
                                bind.getKey(),
                                out.getOpt(bind.getKey())
                                        .optUnwrapOr(BindUse.NONE)
                                        .bindUseMerge(bind.getValue()));
                    }
                }
            } finally {
                mapLock.unlock();
            }
            return out;
        }

        @Override
        public TList<ExprErr> compilesErrors(CompileId root) {
            var out = new TList<ExprErr>();
            var visited = new HashSet<CompileId>();
            var pending = new ArrayDeque<CompileId>();
            pending.add(root);
            while (!pending.isEmpty()) {
                var id = pending.poll();
                if (!visited.add(id)) continue;
                Entry e;
                mapLock.lock();
                try {
                    var found = entries.getOpt(id);
                    if (found.optIsNone()) continue;
                    e = found.optUnwrap();
                } finally {
                    mapLock.unlock();
                }
                e.lock.lock();
                try {
                    if (e.value.optIsNone()) continue;
                    switch (e.value.optUnwrap().result()) {
                        case CompileResResult.Err compileResResult -> {
                            out.addAll(compileResResult.errors());
                            for (var dep : e.deps) pending.add(dep);
                        }
                        case CompileResResult.Ok compileResResult -> {}
                    }
                } finally {
                    e.lock.unlock();
                }
            }
            return out;
        }
    }

    public static final class TestSources implements Sources {
        private final TMap<String, SourceResolved.Module> modules;
        public final TList<ImportRequest> requests = new TList<>();

        public TestSources(TMap<String, SourceResolved.Module> modules) {
            this.modules = modules;
        }

        @Override
        public Result<SourceResolved, String> sourcesGet(ImportRequest request) {
            synchronized (requests) {
                requests.add(request);
            }
            var rejected = ImportRequest.headersRejected(request);
            if (rejected.optIsSome()) return Result.err(rejected.optUnwrap());
            return switch (request.spec()) {
                case SourceSpecAbsolute.Virtual sourceSpecAbsolute -> {
                    var foundOpt = modules.getOpt(sourceSpecAbsolute.name());
                    if (foundOpt.optIsNone()) yield Result.err("Module not found: " + sourceSpecAbsolute.name());
                    var found = foundOpt.optUnwrap();
                    yield Result.ok(found);
                }
                case SourceSpecAbsolute.Local sourceSpecAbsolute -> {
                    var foundOpt = modules.getOpt(sourceSpecAbsolute.path());
                    if (foundOpt.optIsNone()) yield Result.err("Module not found: " + sourceSpecAbsolute.path());
                    yield Result.ok(foundOpt.optUnwrap());
                }
                case SourceSpecAbsolute.Remote sourceSpecAbsolute ->
                    Result.err("test sources do not support remote imports: "
                            + sourceSpecAbsolute.origin().remoteOriginDesc());
            };
        }

        @Override
        public Compiles.LocalMeta sourcesLocalMeta(String path) {
            return new Compiles.LocalMeta(path, Compiles.LocalMeta.ABSENT);
        }

        @Override
        public Result<SourceData, String> sourcesGetData(ImportRequest request) {
            return Result.err("test sources do not support data files: " + request.spec());
        }
    }
}
