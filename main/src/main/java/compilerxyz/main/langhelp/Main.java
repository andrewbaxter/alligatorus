package compilerxyz.main.langhelp;

import com.google.gson.stream.JsonWriter;
import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.ArtifactJson;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.SourceId;
import compilerxyz.main.eval.builtin.App;
import compilerxyz.main.eval.builtin.Dir;
import compilerxyz.main.langhelp.cache.CacheReal;
import compilerxyz.main.langhelp.cluster.ClusterCli;
import compilerxyz.main.langhelp.cluster.ClusterWorkerJob;
import compilerxyz.main.langhelp.serve.ServeCompiler;
import compilerxyz.main.langhelp.serve.ServeExport;
import compilerxyz.main.langhelp.serve.ServeProtocol;
import compilerxyz.main.langhelp.serve.ServeWatcher;
import compilerxyz.main.langhelp.tools.Tool;
import compilerxyz.main.langhelp.tools.ToolApply;
import compilerxyz.main.langhelp.tools.ToolArgs;
import compilerxyz.main.langhelp.tools.ToolModule;
import compilerxyz.main.langhelp.tools.ToolResult;
import compilerxyz.main.langhelp.tools.Tools;
import compilerxyz.main.safejson.Json;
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
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.IList;
import compilerxyz.prelude.util.IOrderedMap;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.ProcessSpawn;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import compilerxyz.prelude.util.TOrderedMap;
import java.io.IOException;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.TreeSet;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

public final class Main {
    private Main() {}

    private static final String USAGE = """
            usage: alligatorus [--import-credentials <file.json>] build <path.at> [--dir <out>] [--universe <name>]
                   alligatorus [--import-credentials <file.json>] run <path.at> [args...]
                   alligatorus [--import-credentials <file.json>] test [--jobs <n>] [--universe <name>]
                                   [<file.att or dir>...]
                   alligatorus clean --universe <name> <dir>...
                   alligatorus keygen <dir>
                   alligatorus control <config.json>
                   alligatorus worker <config.json>
                   alligatorus worker-diskkey <config.json> <out-file>
                   alligatorus flash <device> --image <image.raw> [--init --role worker|control [--name <name>]
                                   [--control <host:port> --control-key <fingerprint>]
                                   [--member <fingerprint>=<role>=<name>]... [--force]]
                   alligatorus meta-read <partition> <dir>
                   alligatorus [--import-credentials <file.json>] serve
                   alligatorus [--import-credentials <file.json>] tool <root.at> <name> <args-json>

            --universe <name> records the roots the run compiles as the newest generation of the universe <name>.
            clean reports, for the modules under <dir>..., the let bindings no evaluation of the universe reads
            (and whose type has no drop), the let bindings no evaluation reaches, and the modules no root of the
            universe reaches (exit 1 when it reports anything); then it deletes the cached compiles and fetched
            sources that no universe's newest generation and no running process uses.

            tool compiles <root.at>, runs the language server tool <name> with <args-json> (the server's tool
            arguments; source defaults to <root.at>, import_state to the module's one compiled import state), applies
            its edits to the module files, and prints {report, edited}.

            --import-credentials names a JSON object {scope: "local" | [paths...], values: {name: string...}};
            local modules inside the scope read the values as the record returned by import_credentials ().""";

    private static final long SUITE_TIMEOUT_DEFAULT_S = 300;
    private static final int SUITE_SHOWN_CHARS = 2000;
    private static final int SUITE_SLOWEST_SHOWN = 8;

    private record SuiteOutcome(String name, Opt<String> failure, long ms) {}

    private record SuiteProcessOut(int status, byte[] stdout, byte[] stderr) {}

    public static void main(String[] args) {
        var parsedCredentials = ImportCredentials.none();
        if (args.length >= 2 && args[0].equals("--import-credentials")) {
            var file = Path.of(args[1]);
            var values = new TOrderedMap<String, String>();
            Opt<ImportCredentials.Scope> scope = Opt.none();
            var problems = new TList<String>();
            var shape = "import credentials " + file
                    + " must be a JSON object {scope: \"local\" | [paths...], values: {name: string...}}";
            try {
                switch (JsonValues.parse(Files.readString(file))) {
                    case JsonValueObject json -> {
                        for (var key : json.keys()) {
                            var entry = json.get(key).optUnwrap();
                            switch (key) {
                                case "scope" -> {
                                    switch (entry) {
                                        case JsonValueString jsonVariant -> {
                                            if (jsonVariant.value().equals("local")) {
                                                scope = Opt.some(new ImportCredentials.Scope.AllLocal());
                                            } else {
                                                problems.add(shape);
                                            }
                                        }
                                        case JsonValueArray jsonVariant -> {
                                            var paths = new TList<String>();
                                            for (var element : jsonVariant.elements()) {
                                                switch (element) {
                                                    case JsonValueString elementVariant ->
                                                        paths.add(elementVariant.value());
                                                    case JsonValueObject elementVariant -> problems.add(shape);
                                                    case JsonValueArray elementVariant -> problems.add(shape);
                                                    case JsonValueNumber elementVariant -> problems.add(shape);
                                                    case JsonValueBoolean elementVariant -> problems.add(shape);
                                                    case JsonValueNull elementVariant -> problems.add(shape);
                                                }
                                            }
                                            scope = Opt.some(new ImportCredentials.Scope.Paths(IList.from(paths)));
                                        }
                                        case JsonValueObject jsonVariant -> problems.add(shape);
                                        case JsonValueNumber jsonVariant -> problems.add(shape);
                                        case JsonValueBoolean jsonVariant -> problems.add(shape);
                                        case JsonValueNull jsonVariant -> problems.add(shape);
                                    }
                                }
                                case "values" -> {
                                    switch (entry) {
                                        case JsonValueObject jsonVariant -> {
                                            for (var name : jsonVariant.keys()) {
                                                switch (jsonVariant.get(name).optUnwrap()) {
                                                    case JsonValueString valueJson ->
                                                        values.put(name, valueJson.value());
                                                    case JsonValueObject valueJson -> problems.add(shape);
                                                    case JsonValueArray valueJson -> problems.add(shape);
                                                    case JsonValueNumber valueJson -> problems.add(shape);
                                                    case JsonValueBoolean valueJson -> problems.add(shape);
                                                    case JsonValueNull valueJson -> problems.add(shape);
                                                }
                                            }
                                        }
                                        case JsonValueString jsonVariant -> problems.add(shape);
                                        case JsonValueArray jsonVariant -> problems.add(shape);
                                        case JsonValueNumber jsonVariant -> problems.add(shape);
                                        case JsonValueBoolean jsonVariant -> problems.add(shape);
                                        case JsonValueNull jsonVariant -> problems.add(shape);
                                    }
                                }
                                default -> problems.add(shape);
                            }
                        }
                    }
                    case JsonValueArray json -> problems.add(shape);
                    case JsonValueString json -> problems.add(shape);
                    case JsonValueNumber json -> problems.add(shape);
                    case JsonValueBoolean json -> problems.add(shape);
                    case JsonValueNull json -> problems.add(shape);
                }
            } catch (IOException e) {
                problems.add("cannot read import credentials " + file + ": " + e.getMessage());
            }
            if (scope.optIsNone()) problems.add(shape);
            if (!problems.isEmpty()) {
                System.err.println("error: " + problems.get(0));
                System.exit(2);
                return;
            }
            parsedCredentials = new ImportCredentials(IOrderedMap.from(values), scope.optUnwrap());
            args = Arrays.copyOfRange(args, 2, args.length);
        }
        var importCredentials = parsedCredentials;
        var clusterEnv = System.getenv("ALLIG_CLUSTER");
        Opt<Path> cluster = clusterEnv == null ? Opt.none() : Opt.some(Path.of(clusterEnv));
        if (args.length == 1 && args[0].equals("serve")) {
            var dir = Path.of("").toAbsolutePath().normalize();
            var protocol = new ServeProtocol(System.in, System.out);
            try (var compiler0 = ClusterCli.cliRootCompiler(cluster, importCredentials);
                    var watcher = new ServeWatcher(dir)) {
                var compiler = new ServeCompiler(dir, compiler0.rootCompilerView(), watcher, protocol);
                var pump = new Thread(
                        () -> {
                            while (true) {
                                var changes = watcher.watcherDrain();
                                if (changes.isEmpty()) return;
                                compiler.compilerPost(new ServeCompiler.Job.Changes(changes));
                            }
                        },
                        "serve-changes");
                pump.setDaemon(true);
                pump.start();
                var reader = new Thread(
                        () -> {
                            while (true) {
                                var message = protocol.protocolRead();
                                if (message.optIsNone()) {
                                    compiler.compilerPost(new ServeCompiler.Job.Stop());
                                    return;
                                }
                                compiler.compilerPost(new ServeCompiler.Job.Message(message.optUnwrap()));
                            }
                        },
                        "serve-stdin");
                reader.setDaemon(true);
                reader.start();
                compiler.compilerRun();
            }
            return;
        }
        if (args.length == 1 && args[0].equals("worker-job")) {
            new ClusterWorkerJob().workerJobMain();
            return;
        }
        if (args.length >= 1 && args[0].equals("test")) {
            var jobs = Runtime.getRuntime().availableProcessors();
            var roots = new TList<Path>();
            Opt<String> universe = Opt.none();
            for (int i = 1; i < args.length; i++) {
                if (args[i].equals("--universe") && i + 1 < args.length && CacheReal.universeNameValid(args[i + 1])) {
                    universe = Opt.some(args[i + 1]);
                    i++;
                } else if (args[i].equals("--jobs") && i + 1 < args.length) {
                    try {
                        jobs = Integer.parseInt(args[i + 1]);
                    } catch (NumberFormatException e) {
                        System.err.println(USAGE);
                        System.exit(2);
                    }
                    i++;
                } else {
                    roots.add(Path.of(args[i]));
                }
            }
            if (jobs < 1) {
                System.err.println(USAGE);
                System.exit(2);
            }
            if (roots.isEmpty()) roots.add(Path.of("."));
            int status;
            try (var compiler = ClusterCli.cliRootCompiler(cluster, importCredentials)) {
                suite:
                {
                    var cwd = Path.of("").toAbsolutePath().normalize();
                    var files = new TreeSet<Path>();
                    for (var root : roots) {
                        var abs = root.toAbsolutePath().normalize();
                        if (Files.isRegularFile(abs)) {
                            files.add(abs);
                            continue;
                        }
                        if (!Files.isDirectory(abs)) {
                            System.err.println("test: no such file or directory: " + root);
                            status = 2;
                            break suite;
                        }
                        try (var walk = Files.walk(abs)) {
                            walk.filter(p -> p.getFileName().toString().endsWith(".att") && Files.isRegularFile(p))
                                    .forEach(files::add);
                        } catch (IOException e) {
                            System.err.println("test: cannot list " + root + ": " + e.getMessage());
                            status = 2;
                            break suite;
                        }
                    }
                    if (files.isEmpty()) {
                        System.err.println("test: no .att files found");
                        status = 2;
                        break suite;
                    }
                    var outcomes = new TList<SuiteOutcome>();
                    var specs = new TList<SuiteSpec>();
                    for (var file : files) {
                        Result<SuiteSpec, String> parsedSpec;
                        parse:
                        {
                            JsonValue root;
                            try {
                                root = JsonValues.parse(Files.readString(file));
                            } catch (IOException e) {
                                parsedSpec = Result.err("cannot read: " + e.getMessage());
                                break parse;
                            }
                            try {
                                var path = Json.FieldPath.root();
                                Opt<String> module = Opt.none();
                                Opt<String> mode = Opt.none();
                                Opt<String> stdin = Opt.none();
                                Opt<String> stdout = Opt.none();
                                Opt<Long> runStatus = Opt.none();
                                Opt<IOrderedMap<String, TList<String>>> outFiles = Opt.none();
                                Opt<String> log = Opt.none();
                                Opt<IList<String>> check = Opt.none();
                                var exclusive = new TList<String>();
                                var timeoutS = SUITE_TIMEOUT_DEFAULT_S;
                                for (var entry : JsonValues.object(root, path).entrySet()) {
                                    var key = entry.getKey();
                                    var value = entry.getValue();
                                    var at = path.field(key);
                                    switch (key) {
                                        case "module" -> module = Opt.some(JsonValues.string(value, at));
                                        case "mode" -> mode = Opt.some(JsonValues.string(value, at));
                                        case "stdin" -> stdin = Opt.some(JsonValues.string(value, at));
                                        case "stdout" -> stdout = Opt.some(JsonValues.string(value, at));
                                        case "status" -> runStatus = Opt.some(JsonValues.numberInt(value, at));
                                        case "log" -> log = Opt.some(JsonValues.string(value, at));
                                        case "files" -> {
                                            var out = new TOrderedMap<String, TList<String>>();
                                            for (var fileEntry :
                                                    JsonValues.object(value, at).entrySet()) {
                                                var fileAt = at.field(fileEntry.getKey());
                                                var segments = new TList<String>();
                                                var elements = JsonValues.array(fileEntry.getValue(), fileAt);
                                                for (int i = 0; i < elements.size(); i++) {
                                                    segments.add(JsonValues.string(elements.get(i), fileAt.index(i)));
                                                }
                                                out.put(fileEntry.getKey(), segments);
                                            }
                                            outFiles = Opt.some(IOrderedMap.from(out));
                                        }
                                        case "check" -> {
                                            var out = new TList<String>();
                                            var elements = JsonValues.array(value, at);
                                            for (int i = 0; i < elements.size(); i++) {
                                                out.add(JsonValues.string(elements.get(i), at.index(i)));
                                            }
                                            if (out.isEmpty()) {
                                                parsedSpec = Result.err("check names no command");
                                                break parse;
                                            }
                                            check = Opt.some(IList.from(out));
                                        }
                                        case "exclusive" -> {
                                            var elements = JsonValues.array(value, at);
                                            for (int i = 0; i < elements.size(); i++) {
                                                exclusive.add(JsonValues.string(elements.get(i), at.index(i)));
                                            }
                                        }
                                        case "timeout" -> timeoutS = JsonValues.numberInt(value, at);
                                        default -> {
                                            parsedSpec = Result.err("unknown key " + key);
                                            break parse;
                                        }
                                    }
                                }
                                if (module.optIsNone()) {
                                    parsedSpec = Result.err("no module");
                                    break parse;
                                }
                                var outNames = new TList<String>();
                                if (outFiles.optIsSome())
                                    outNames.addAll(outFiles.optUnwrap().keys());
                                if (log.optIsSome()) outNames.add(log.optUnwrap());
                                for (var name : outNames) {
                                    var relative = Path.of(name).normalize();
                                    if (name.isEmpty() || relative.isAbsolute() || relative.startsWith("..")) {
                                        parsedSpec = Result.err("output file " + name + " is not a path inside OUT");
                                        break parse;
                                    }
                                }
                                if (mode.optIsNone()) {
                                    parsedSpec = Result.err("no mode");
                                    break parse;
                                }
                                var runKeys = stdin.optIsSome() || stdout.optIsSome() || runStatus.optIsSome();
                                var buildKeys = outFiles.optIsSome() || log.optIsSome() || check.optIsSome();
                                SuiteSpec.SuiteMode parsed;
                                switch (mode.optUnwrap()) {
                                    case "build" -> {
                                        if (runKeys) {
                                            parsedSpec = Result.err("build takes only files, log and check");
                                            break parse;
                                        }
                                        parsed = new SuiteSpec.SuiteMode.Build(
                                                outFiles.optUnwrapOr(IOrderedMap.ofEntries()),
                                                log,
                                                check.optUnwrapOr(IList.of()));
                                    }
                                    case "build_fail" -> {
                                        if (runKeys || buildKeys) {
                                            parsedSpec = Result.err("build_fail takes no other keys");
                                            break parse;
                                        }
                                        parsed = new SuiteSpec.SuiteMode.BuildFail();
                                    }
                                    case "run" -> {
                                        if (buildKeys) {
                                            parsedSpec = Result.err("run takes only stdin, stdout and status");
                                            break parse;
                                        }
                                        if (stdout.optIsNone()) {
                                            parsedSpec = Result.err("run needs stdout");
                                            break parse;
                                        }
                                        parsed = new SuiteSpec.SuiteMode.Run(
                                                stdin.optUnwrapOr(""), stdout.optUnwrap(), runStatus.optUnwrapOr(0L));
                                    }
                                    default -> {
                                        parsedSpec = Result.err(
                                                "unknown mode " + mode.optUnwrap() + " (build, build_fail or run)");
                                        break parse;
                                    }
                                }
                                parsedSpec = Result.ok(new SuiteSpec(
                                        file,
                                        file.toAbsolutePath()
                                                .resolveSibling(module.optUnwrap())
                                                .normalize(),
                                        parsed,
                                        IList.from(exclusive),
                                        timeoutS * 1000));
                            } catch (Json.DeserializationException e) {
                                parsedSpec = Result.err("malformed: " + e.getMessage());
                            }
                        }
                        switch (parsedSpec) {
                            case Result.Ok<SuiteSpec, String> result -> specs.add(result.value());
                            case Result.Err<SuiteSpec, String> result -> {
                                var outcome =
                                        new SuiteOutcome(cwd.relativize(file).toString(), Opt.some(result.error()), 0);
                                System.out.println("FAIL " + outcome.name() + ": " + result.error());
                                outcomes.add(outcome);
                            }
                        }
                    }
                    var locks = new TMap<String, Semaphore>();
                    for (var spec : specs) {
                        for (var name : spec.exclusive()) locks.computeIfAbsentT(name, k -> new Semaphore(1));
                    }
                    var started = System.nanoTime();
                    if (universe.optIsSome()) compiler.rootCompilerUniverseBegin(universe.optUnwrap());
                    var pool = Executors.newFixedThreadPool(jobs);
                    try {
                        var completion = new ExecutorCompletionService<SuiteOutcome>(pool);
                        for (var spec : specs) {
                            completion.submit(() -> {
                                var testStarted = System.nanoTime();
                                Path work;
                                try {
                                    work = Files.createTempDirectory("allig-test");
                                } catch (IOException e) {
                                    throw new RuntimeException("test: cannot create a work directory", e);
                                }
                                {
                                    var compiled = compiler.rootCompilerCompile(
                                            spec.module().toString());
                                    Opt<String> failure = switch (spec.mode()) {
                                        case SuiteSpec.SuiteMode.BuildFail suiteMode ->
                                            switch (compiled) {
                                                case Result.Ok<Compile.CompileResult, TList<MainError>> result ->
                                                    Opt.some("the build succeeded; it must fail");
                                                case Result.Err<Compile.CompileResult, TList<MainError>> result ->
                                                    Opt.none();
                                            };
                                        case SuiteSpec.SuiteMode.Build suiteMode ->
                                            switch (compiled) {
                                                case Result.Err<Compile.CompileResult, TList<MainError>> result ->
                                                    Opt.some("the build failed:\n"
                                                            + String.join(
                                                                    "\n", mainErrorLines(compiler, result.error())));
                                                case Result.Ok<Compile.CompileResult, TList<MainError>> result -> {
                                                    if (suiteMode.files().size() == 0
                                                            && suiteMode.log().optIsNone()
                                                            && suiteMode.check().isEmpty()) {
                                                        yield Opt.none();
                                                    }
                                                    if (suiteMode.files().size() > 0
                                                            && result.value()
                                                                    .artifact()
                                                                    .optIsNone()) {
                                                        yield Opt.some(
                                                                "the module exports nothing; files cannot be read");
                                                    }
                                                    var out = work.resolve("out");
                                                    Opt<String> filesFailure = Opt.none();
                                                    try {
                                                        Files.createDirectories(out);
                                                        if (suiteMode.log().optIsSome()) {
                                                            var log = new StringBuilder();
                                                            for (var entry : result.value()
                                                                    .logs()) {
                                                                log.append(entry.message())
                                                                        .append('\n');
                                                            }
                                                            var target = out.resolve(suiteMode
                                                                    .log()
                                                                    .optUnwrap());
                                                            Files.createDirectories(target.resolveSibling(""));
                                                            Files.writeString(target, log);
                                                        }
                                                        for (var entry : suiteMode
                                                                .files()
                                                                .entrySet()) {
                                                            switch (ServeExport.exportRead(
                                                                    compiler.rootCompilerArtifacts(),
                                                                    result.value()
                                                                            .artifact()
                                                                            .optUnwrap(),
                                                                    entry.getValue())) {
                                                                case Result.Ok<byte[], String> resultVariant -> {
                                                                    var target = out.resolve(entry.getKey());
                                                                    Files.createDirectories(target.resolveSibling(""));
                                                                    Files.write(target, resultVariant.value());
                                                                }
                                                                case Result.Err<byte[], String> resultVariant ->
                                                                    filesFailure = Opt.some(
                                                                            "cannot read export " + entry.getValue()
                                                                                    + ": " + resultVariant.error());
                                                            }
                                                            if (filesFailure.optIsSome()) break;
                                                        }
                                                    } catch (IOException e) {
                                                        throw new RuntimeException("test: cannot write " + out, e);
                                                    }
                                                    if (filesFailure.optIsSome()
                                                            || suiteMode.check().isEmpty()) {
                                                        yield filesFailure;
                                                    }
                                                    var argv = new ArrayList<String>();
                                                    for (var arg : suiteMode.check()) argv.add(arg);
                                                    yield switch (mainSuiteProcess(
                                                            spec,
                                                            locks,
                                                            argv,
                                                            spec.file()
                                                                    .toAbsolutePath()
                                                                    .resolveSibling(""),
                                                            Opt.some(out),
                                                            new byte[0],
                                                            work)) {
                                                        case Result.Err<SuiteProcessOut, String> resultVariant ->
                                                            Opt.some(resultVariant.error());
                                                        case Result.Ok<SuiteProcessOut, String> resultVariant ->
                                                            resultVariant
                                                                                    .value()
                                                                                    .status()
                                                                            == 0
                                                                    ? Opt.none()
                                                                    : Opt.some("check exited with "
                                                                            + resultVariant
                                                                                    .value()
                                                                                    .status()
                                                                            + "\n"
                                                                            + mainShown(resultVariant
                                                                                    .value()
                                                                                    .stdout())
                                                                            + mainShown(resultVariant
                                                                                    .value()
                                                                                    .stderr()));
                                                    };
                                                }
                                            };
                                        case SuiteSpec.SuiteMode.Run suiteMode ->
                                            switch (compiled) {
                                                case Result.Err<Compile.CompileResult, TList<MainError>> result ->
                                                    Opt.some("the build failed:\n"
                                                            + String.join(
                                                                    "\n", mainErrorLines(compiler, result.error())));
                                                case Result.Ok<Compile.CompileResult, TList<MainError>> result -> {
                                                    if (result.value()
                                                            .artifact()
                                                            .optIsNone()) {
                                                        yield Opt.some(
                                                                "the module exports nothing; run expects an app");
                                                    }
                                                    yield switch (ArtifactResolve.artifactResolveApp(
                                                            compiler.rootCompilerArtifacts(),
                                                            result.value()
                                                                    .artifact()
                                                                    .optUnwrap())) {
                                                        case Result.Err<App, String> resultVariant ->
                                                            Opt.some(resultVariant.error());
                                                        case Result.Ok<App, String> resultVariant -> {
                                                            var app = resultVariant.value();
                                                            List<String> argv;
                                                            try {
                                                                argv = appInstall(app, work.resolve("app"));
                                                            } catch (IOException e) {
                                                                throw new RuntimeException(
                                                                        "test: cannot write the app", e);
                                                            }
                                                            yield switch (mainSuiteProcess(
                                                                    spec,
                                                                    locks,
                                                                    argv,
                                                                    work,
                                                                    Opt.none(),
                                                                    suiteMode
                                                                            .stdin()
                                                                            .getBytes(StandardCharsets.UTF_8),
                                                                    work)) {
                                                                case Result.Err<SuiteProcessOut, String>
                                                                        processResult ->
                                                                    Opt.some(processResult.error());
                                                                case Result.Ok<SuiteProcessOut, String>
                                                                        processResult -> {
                                                                    var want = suiteMode
                                                                            .stdout()
                                                                            .getBytes(StandardCharsets.UTF_8);
                                                                    if (processResult
                                                                                            .value()
                                                                                            .status()
                                                                                    == suiteMode.status()
                                                                            && Arrays.equals(
                                                                                    processResult
                                                                                            .value()
                                                                                            .stdout(),
                                                                                    want)) {
                                                                        yield Opt.none();
                                                                    }
                                                                    yield Opt.some("status "
                                                                            + processResult
                                                                                    .value()
                                                                                    .status() + " (want "
                                                                            + suiteMode.status() + ")\nstdout:\n"
                                                                            + mainShown(processResult
                                                                                    .value()
                                                                                    .stdout())
                                                                            + "want:\n"
                                                                            + mainShown(want)
                                                                            + "stderr:\n"
                                                                            + mainShown(processResult
                                                                                    .value()
                                                                                    .stderr()));
                                                                }
                                                            };
                                                        }
                                                    };
                                                }
                                            };
                                    };
                                    if (failure.optIsSome()) {
                                        failure =
                                                Opt.some(failure.optUnwrap() + "\n(work directory kept: " + work + ")");
                                    } else {
                                        try (var walk = Files.walk(work)) {
                                            for (var p :
                                                    (Iterable<Path>) walk.sorted(Comparator.reverseOrder())::iterator) {
                                                Files.delete(p);
                                            }
                                        } catch (IOException e) {
                                            throw new RuntimeException("test: cannot delete " + work, e);
                                        }
                                    }
                                    return new SuiteOutcome(
                                            cwd.relativize(spec.file()
                                                            .toAbsolutePath()
                                                            .normalize())
                                                    .toString(),
                                            failure,
                                            (System.nanoTime() - testStarted) / 1_000_000);
                                }
                            });
                        }
                        for (int i = 0; i < specs.size(); i++) {
                            SuiteOutcome outcome;
                            try {
                                outcome = completion.take().get();
                            } catch (InterruptedException e) {
                                Thread.currentThread().interrupt();
                                throw new RuntimeException("test: interrupted", e);
                            } catch (ExecutionException e) {
                                throw new RuntimeException("test: runner failed", e.getCause());
                            }
                            var time = String.format("%.1fs", outcome.ms() / 1000.0);
                            if (outcome.failure().optIsSome()) {
                                System.out.println("FAIL " + outcome.name() + " (" + time + ")");
                                System.out.println("  "
                                        + outcome.failure().optUnwrap().strip().replace("\n", "\n  "));
                            } else {
                                System.out.println("ok   " + outcome.name() + " (" + time + ")");
                            }
                            System.out.flush();
                            outcomes.add(outcome);
                        }
                        compiler.rootCompilerUniverseComplete();
                    } finally {
                        pool.shutdown();
                    }
                    var wall = (System.nanoTime() - started) / 1_000_000;
                    var sorted = new ArrayList<SuiteOutcome>();
                    for (var outcome : outcomes) sorted.add(outcome);
                    sorted.sort(Comparator.comparingLong(SuiteOutcome::ms).reversed());
                    System.out.println("slowest:");
                    for (int i = 0; i < Math.min(SUITE_SLOWEST_SHOWN, sorted.size()); i++) {
                        System.out.printf(
                                "  %6.1fs  %s%n",
                                sorted.get(i).ms() / 1000.0, sorted.get(i).name());
                    }
                    var failed = new TList<String>();
                    for (var outcome : outcomes) {
                        if (outcome.failure().optIsSome()) failed.add(outcome.name());
                    }
                    System.out.printf(
                            "%d tests, %d failed, %.1fs with %d jobs%n",
                            outcomes.size(), failed.size(), wall / 1000.0, jobs);
                    for (var name : failed) System.out.println("  FAIL " + name);
                    status = failed.isEmpty() ? 0 : 1;
                }
            }
            System.exit(status);
        }
        if (args.length >= 1 && args[0].equals("clean")) {
            if (args.length < 4 || !args[1].equals("--universe") || !CacheReal.universeNameValid(args[2])) {
                System.err.println(USAGE);
                System.exit(2);
                return;
            }
            var dirs = new TList<Path>();
            for (int i = 3; i < args.length; i++) dirs.add(Path.of(args[i]));
            int status;
            try (var compiler = ClusterCli.cliRootCompiler(cluster, importCredentials)) {
                switch (UniverseClean.universeClean(compiler.rootCompilerView(), args[2], dirs)) {
                    case Result.Err<UniverseClean.Cleaned, String> result -> {
                        System.err.println("clean: " + result.error());
                        status = 2;
                    }
                    case Result.Ok<UniverseClean.Cleaned, String> result -> {
                        for (var finding : result.value().findings()) System.out.println(finding.findingLine());
                        System.err.println(
                                "clean: deleted " + result.value().collected().compiles() + " compiles and "
                                        + result.value().collected().fetches() + " fetched sources");
                        status = result.value().findings().isEmpty() ? 0 : 1;
                    }
                }
            }
            System.exit(status);
        }
        if (args.length < 2) {
            System.err.println(USAGE);
            System.exit(2);
        }
        var command = args[0];
        var path = Path.of(args[1]).toAbsolutePath().normalize().toString();
        var rest = Arrays.copyOfRange(args, 2, args.length);
        switch (command) {
            case "control", "worker", "worker-diskkey", "flash", "meta-read", "keygen" ->
                System.exit(new ClusterCli().cliRun(command, path, rest));
            case "build" -> {
                Opt<Path> dirOut = Opt.none();
                Opt<String> universe = Opt.none();
                for (int i = 0; i < rest.length; i += 2) {
                    if (i + 1 < rest.length && rest[i].equals("--dir") && dirOut.optIsNone()) {
                        dirOut = Opt.some(Path.of(rest[i + 1]));
                    } else if (i + 1 < rest.length
                            && rest[i].equals("--universe")
                            && universe.optIsNone()
                            && CacheReal.universeNameValid(rest[i + 1])) {
                        universe = Opt.some(rest[i + 1]);
                    } else {
                        System.err.println(USAGE);
                        System.exit(2);
                        return;
                    }
                }
                Result<Opt<Artifact>, TList<MainError>> built;
                var out = new StringWriter();
                try (var compiler = ClusterCli.cliRootCompiler(cluster, importCredentials)) {
                    if (universe.optIsSome()) compiler.rootCompilerUniverseBegin(universe.optUnwrap());
                    var compiled = compiler.rootCompilerCompile(path);
                    compiler.rootCompilerUniverseComplete();
                    built = switch (compiled) {
                        case Result.Err<Compile.CompileResult, TList<MainError>> result -> Result.err(result.error());
                        case Result.Ok<Compile.CompileResult, TList<MainError>> result -> {
                            var artifact = result.value().artifact();
                            if (dirOut.optIsNone()) yield Result.ok(artifact);
                            if (result.value().artifact().optIsNone()) {
                                yield mainError("root module exports nothing; --dir expects a dir");
                            }
                            yield switch (ArtifactResolve.artifactResolveDir(
                                    compiler.rootCompilerArtifacts(),
                                    result.value().artifact().optUnwrap())) {
                                case Result.Ok<Dir, String> resultVariant -> {
                                    try {
                                        writeDir(resultVariant.value(), dirOut.optUnwrap());
                                        yield Result.ok(artifact);
                                    } catch (IOException e) {
                                        yield mainError("cannot write " + dirOut.optUnwrap() + ": " + e.getMessage());
                                    }
                                }
                                case Result.Err<Dir, String> resultVariant -> mainError(resultVariant.error());
                            };
                        }
                    };
                    try (var w = new JsonWriter(out)) {
                        w.beginObject();
                        switch (built) {
                            case Result.Ok<Opt<Artifact>, TList<MainError>> result -> {
                                if (result.value().optIsSome()) {
                                    w.name("artifact");
                                    JsonValues.encode(
                                            w,
                                            ArtifactJson.encodeArtifact(
                                                    result.value().optUnwrap()));
                                }
                            }
                            case Result.Err<Opt<Artifact>, TList<MainError>> result -> {
                                w.name("errors").beginArray();
                                var roots = new TMap<SourceId, Result<TList<SourceExpr>, String>>();
                                for (var e : result.error()) {
                                    w.beginObject();
                                    if (e.loc().optIsSome())
                                        writeLoc(w, compiler, roots, e.loc().optUnwrap());
                                    w.name("messages").beginArray();
                                    for (var m : e.messages()) w.value(m);
                                    w.endArray();
                                    w.endObject();
                                }
                                w.endArray();
                            }
                        }
                        w.endObject();
                    } catch (IOException e) {
                        throw new AssertionError("In-memory IO failed", e);
                    }
                }
                System.out.println(out);
                switch (built) {
                    case Result.Ok<Opt<Artifact>, TList<MainError>> result -> {}
                    case Result.Err<Opt<Artifact>, TList<MainError>> result -> System.exit(1);
                }
            }
            case "tool" -> {
                if (rest.length != 2) {
                    System.err.println(USAGE);
                    System.exit(2);
                    return;
                }
                Opt<Tool> toolOpt = Opt.none();
                for (var candidate : Tools.ALL) {
                    if (candidate.toolName().equals(rest[0])) toolOpt = Opt.some(candidate);
                }
                if (toolOpt.optIsNone()) {
                    System.err.println("tool: no tool named " + rest[0]);
                    System.exit(1);
                    return;
                }
                JsonValueObject given;
                try {
                    switch (JsonValues.parse(rest[1])) {
                        case JsonValueObject json -> given = json;
                        case JsonValueArray json -> throw new IOException("the arguments are not a JSON object");
                        case JsonValueString json -> throw new IOException("the arguments are not a JSON object");
                        case JsonValueNumber json -> throw new IOException("the arguments are not a JSON object");
                        case JsonValueBoolean json -> throw new IOException("the arguments are not a JSON object");
                        case JsonValueNull json -> throw new IOException("the arguments are not a JSON object");
                    }
                } catch (IOException e) {
                    System.err.println("tool: " + e.getMessage());
                    System.exit(1);
                    return;
                }
                var status = 0;
                try (var compiler = ClusterCli.cliRootCompiler(cluster, importCredentials)) {
                    switch (compiler.rootCompilerCompile(path)) {
                        case Result.Err<Compile.CompileResult, TList<MainError>> result -> {
                            for (var line : mainErrorLines(compiler, result.error())) System.err.println(line);
                            status = 1;
                        }
                        case Result.Ok<Compile.CompileResult, TList<MainError>> result -> {
                            var cache = compiler.rootCompilerView();
                            var entries = new TOrderedMap<String, JsonValue>();
                            for (var key : given.keys())
                                entries.put(key, given.get(key).optUnwrap());
                            if (!entries.containsKey("source")) {
                                var local = new TOrderedMap<String, JsonValue>();
                                local.put("path", new JsonValueString(path));
                                var source = new TOrderedMap<String, JsonValue>();
                                source.put("local", new JsonValueObject(local));
                                entries.put("source", new JsonValueObject(source));
                            }
                            var resolved = Result.<JsonValueObject, String>ok(new JsonValueObject(entries));
                            if (!entries.containsKey("import_state")) {
                                switch (ToolArgs.location(cache, withImportState(entries, 0))) {
                                    case Result.Err<ToolArgs.Location, String> location ->
                                        resolved = Result.err(location.error());
                                    case Result.Ok<ToolArgs.Location, String> location -> {
                                        var units = cache.cacheViewUnitsOf(
                                                location.value().unit().source());
                                        if (units.size() == 1) {
                                            resolved = Result.ok(withImportState(
                                                    entries,
                                                    units.get(0).compileConfig().value()));
                                        } else {
                                            var configs = new TList<String>();
                                            for (var unit : units) {
                                                configs.add(Long.toString(
                                                        unit.compileConfig().value()));
                                            }
                                            resolved = Result.err("the module is compiled under " + units.size()
                                                    + " import states [" + String.join(", ", configs) + "]");
                                        }
                                    }
                                }
                            }
                            switch (resolved) {
                                case Result.Err<JsonValueObject, String> toolArgs -> {
                                    System.err.println("tool: " + toolArgs.error());
                                    status = 1;
                                }
                                case Result.Ok<JsonValueObject, String> toolArgs -> {
                                    switch (toolOpt.optUnwrap().toolRun(cache, toolArgs.value())) {
                                        case Result.Err<ToolResult, String> run -> {
                                            System.err.println("tool: " + run.error());
                                            status = 1;
                                        }
                                        case Result.Ok<ToolResult, String> run -> {
                                            switch (ToolApply.apply(run.value().edits())) {
                                                case Result.Err<TList<String>, String> applied -> {
                                                    System.err.println("tool: " + applied.error());
                                                    status = 1;
                                                }
                                                case Result.Ok<TList<String>, String> applied -> {
                                                    var edited = new TList<JsonValue>();
                                                    for (var file : applied.value()) {
                                                        edited.add(new JsonValueString(file));
                                                    }
                                                    var out = new TOrderedMap<String, JsonValue>();
                                                    out.put(
                                                            "report",
                                                            run.value().report());
                                                    out.put("edited", new JsonValueArray(edited));
                                                    System.out.println(JsonValues.serialize(new JsonValueObject(out)));
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                System.exit(status);
            }
            case "run" -> {
                Result<App, TList<String>> app;
                try (var compiler = ClusterCli.cliRootCompiler(cluster, importCredentials)) {
                    Result<App, TList<MainError>> built = switch (compiler.rootCompilerCompile(path)) {
                        case Result.Err<Compile.CompileResult, TList<MainError>> result -> Result.err(result.error());
                        case Result.Ok<Compile.CompileResult, TList<MainError>> result -> {
                            if (result.value().artifact().optIsNone()) {
                                yield mainError("root module exports nothing; run expects an app");
                            }
                            yield switch (ArtifactResolve.artifactResolveApp(
                                    compiler.rootCompilerArtifacts(),
                                    result.value().artifact().optUnwrap())) {
                                case Result.Ok<App, String> resultVariant -> Result.ok(resultVariant.value());
                                case Result.Err<App, String> resultVariant -> mainError(resultVariant.error());
                            };
                        }
                    };
                    app = switch (built) {
                        case Result.Ok<App, TList<MainError>> result -> Result.ok(result.value());
                        case Result.Err<App, TList<MainError>> result ->
                            Result.err(mainErrorLines(compiler, result.error()));
                    };
                }
                switch (app) {
                    case Result.Ok<App, TList<String>> result -> System.exit(runApp(result.value(), rest));
                    case Result.Err<App, TList<String>> result -> {
                        for (var line : result.error()) System.err.println(line);
                        System.exit(1);
                    }
                }
            }
            default -> {
                System.err.println(USAGE);
                System.exit(2);
            }
        }
    }

    private static void writeLoc(
            JsonWriter w, RootCompiler compiler, TMap<SourceId, Result<TList<SourceExpr>, String>> roots, QExprId loc)
            throws IOException {
        var spec = compiler.rootCompilerSourceName(loc.source());
        if (spec.optIsNone()) throw new IllegalStateException("error names an unknown source id: " + loc.source());
        w.name("source").value(sourceName(spec.optUnwrap()));
        if (loc.expr().optIsSome()) {
            var id = loc.expr().optUnwrap();
            w.name("expr").value(id);
            switch (roots.computeIfAbsentT(
                    loc.source(), source -> ToolModule.roots(compiler.rootCompilerView(), spec.optUnwrap()))) {
                case Result.Err<TList<SourceExpr>, String> result ->
                    w.name("context_error").value(result.error());
                case Result.Ok<TList<SourceExpr>, String> result -> {
                    switch (ToolModule.context(result.value(), id)) {
                        case Result.Err<TList<String>, String> context ->
                            w.name("context_error").value(context.error());
                        case Result.Ok<TList<String>, String> context -> {
                            w.name("context").beginArray();
                            for (var line : context.value()) w.value(line);
                            w.endArray();
                        }
                    }
                }
            }
        }
        if (loc.site().optIsSome()) {
            w.name("site").beginObject();
            writeLoc(w, compiler, roots, loc.site().optUnwrap());
            w.endObject();
        }
    }

    private static JsonValueObject withImportState(TOrderedMap<String, JsonValue> entries, long importState) {
        var out = new TOrderedMap<String, JsonValue>();
        out.putAll(entries);
        out.put("import_state", new JsonValueNumberInt(importState));
        return new JsonValueObject(out);
    }

    private static <T> Result<T, TList<MainError>> mainError(String message) {
        return Result.err(TList.of(new MainError(Opt.none(), TList.of(message))));
    }

    public static void writeDir(Dir dir, Path out) throws IOException {
        var base = out.toAbsolutePath().normalize();
        Files.createDirectories(base);
        for (var entry : dir.files().entrySet()) {
            var target = base.resolve(entry.getKey()).normalize();
            if (!target.startsWith(base)) {
                throw new IOException("dir entry escapes the output directory: " + entry.getKey());
            }
            var parent = target.getParent();
            if (parent != null) Files.createDirectories(parent);
            Files.write(target, entry.getValue());
        }
    }

    static TList<String> mainErrorLines(RootCompiler compiler, TList<MainError> errors) {
        var roots = new TMap<SourceId, Result<TList<SourceExpr>, String>>();
        var out = new TList<String>();
        for (var e : errors) {
            for (var m : e.messages()) {
                if (e.loc().optIsNone()) {
                    out.add("error: " + m);
                    continue;
                }
                var at = new TList<String>();
                Opt<QExprId> loc = e.loc();
                while (loc.optIsSome()) {
                    var here = loc.optUnwrap();
                    var spec = compiler.rootCompilerSourceName(here.source());
                    if (spec.optIsNone())
                        throw new IllegalStateException("error names an unknown source id: " + here.source());
                    var text = sourceName(spec.optUnwrap());
                    if (here.expr().optIsSome()) {
                        var id = here.expr().optUnwrap();
                        text += "#" + id + " ["
                                + switch (roots.computeIfAbsentT(
                                        here.source(),
                                        source -> ToolModule.roots(compiler.rootCompilerView(), spec.optUnwrap()))) {
                                    case Result.Err<TList<SourceExpr>, String> result -> result.error();
                                    case Result.Ok<TList<SourceExpr>, String> result ->
                                        switch (ToolModule.context(result.value(), id)) {
                                            case Result.Err<TList<String>, String> context -> context.error();
                                            case Result.Ok<TList<String>, String> context ->
                                                String.join(" > ", context.value());
                                        };
                                }
                                + "]";
                    }
                    at.add(text);
                    loc = here.site();
                }
                out.add("error at " + String.join(" via ", at) + ": " + m);
            }
        }
        return out;
    }

    private static String sourceName(SourceSpecAbsolute spec) {
        return switch (spec) {
            case SourceSpecAbsolute.Local sourceSpecAbsolute -> sourceSpecAbsolute.path();
            case SourceSpecAbsolute.Remote sourceSpecAbsolute -> sourceSpecAbsolute.sourceSpecAbsoluteSpecKey();
            case SourceSpecAbsolute.Virtual sourceSpecAbsolute -> sourceSpecAbsolute.sourceSpecAbsoluteSpecKey();
        };
    }

    static List<String> appInstall(App app, Path exe) throws IOException {
        synchronized (ProcessSpawn.LOCK) {
            Files.write(exe, app.bytes());
        }
        Files.setPosixFilePermissions(
                exe,
                EnumSet.of(
                        PosixFilePermission.OWNER_READ,
                        PosixFilePermission.OWNER_WRITE,
                        PosixFilePermission.OWNER_EXECUTE));
        var argv = new ArrayList<String>();
        if (app.executor().optIsSome()) argv.add(app.executor().optUnwrap());
        argv.add(exe.toString());
        return argv;
    }

    public static int runApp(App app, String[] args) {
        Path exe;
        List<String> argv;
        try {
            exe = Files.createTempFile("allig-app", "");
            argv = appInstall(app, exe);
        } catch (IOException e) {
            System.err.println("error: cannot write executable: " + e.getMessage());
            return 1;
        }
        try {
            argv.addAll(Arrays.asList(args));
            var process = ProcessSpawn.spawnStart(new ProcessBuilder(argv).inheritIO());
            return process.waitFor();
        } catch (IOException e) {
            System.err.println("error: cannot start app: " + e.getMessage());
            return 1;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return 1;
        } finally {
            try {
                Files.deleteIfExists(exe);
            } catch (IOException e) {
                System.err.println("warning: cannot delete " + exe + ": " + e.getMessage());
            }
        }
    }

    private static Result<SuiteProcessOut, String> mainSuiteProcess(
            SuiteSpec spec,
            TMap<String, Semaphore> locks,
            List<String> argv,
            Path dir,
            Opt<Path> out,
            byte[] stdin,
            Path work) {
        var stdinFile = work.resolve("stdin");
        var stdoutFile = work.resolve("stdout");
        var stderrFile = work.resolve("stderr");
        try {
            Files.write(stdinFile, stdin);
        } catch (IOException e) {
            throw new RuntimeException("test: cannot write " + stdinFile, e);
        }
        var builder = new ProcessBuilder(argv)
                .directory(dir.toFile())
                .redirectInput(stdinFile.toFile())
                .redirectOutput(stdoutFile.toFile())
                .redirectError(stderrFile.toFile());
        if (out.optIsSome()) builder.environment().put("OUT", out.optUnwrap().toString());
        var held = new TreeSet<String>();
        for (var name : spec.exclusive()) held.add(name);
        var acquired = new TList<Semaphore>();
        try {
            for (var name : held) {
                var lock = locks.getOpt(name).optUnwrap();
                lock.acquire();
                acquired.add(lock);
            }
            Process process;
            try {
                process = ProcessSpawn.spawnStart(builder);
            } catch (IOException e) {
                return Result.err("cannot start " + argv.get(0) + ": " + e.getMessage());
            }
            if (!process.waitFor(spec.timeoutMs(), TimeUnit.MILLISECONDS)) {
                process.destroyForcibly();
                process.waitFor();
                return Result.err("timed out after " + spec.timeoutMs() / 1000 + "s: " + String.join(" ", argv));
            }
            return Result.ok(new SuiteProcessOut(
                    process.exitValue(), Files.readAllBytes(stdoutFile), Files.readAllBytes(stderrFile)));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("test: interrupted", e);
        } catch (IOException e) {
            throw new RuntimeException("test: cannot read the output of " + argv.get(0), e);
        } finally {
            for (var lock : acquired) lock.release();
        }
    }

    private static String mainShown(byte[] bytes) {
        var text = new String(bytes, StandardCharsets.UTF_8);
        if (text.length() > SUITE_SHOWN_CHARS)
            text = text.substring(0, SUITE_SHOWN_CHARS) + "... (" + bytes.length + " bytes)";
        return text.isEmpty() || text.endsWith("\n") ? text : text + "\n";
    }
}
