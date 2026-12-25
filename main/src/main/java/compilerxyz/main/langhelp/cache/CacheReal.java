package compilerxyz.main.langhelp.cache;

import com.github.luben.zstd.ZstdInputStream;
import compilerxyz.main.artifact.ArtifactBody;
import compilerxyz.main.artifact.ArtifactIdSource;
import compilerxyz.main.artifact.ArtifactJson;
import compilerxyz.main.artifact.Artifacts;
import compilerxyz.main.eval.BindSite;
import compilerxyz.main.eval.BindUse;
import compilerxyz.main.eval.CompileConfigId;
import compilerxyz.main.eval.CompileId;
import compilerxyz.main.eval.CompileRes;
import compilerxyz.main.eval.CompileResResult;
import compilerxyz.main.eval.CompileTraceCodec;
import compilerxyz.main.eval.ExprErr;
import compilerxyz.main.eval.ImportRequest;
import compilerxyz.main.eval.SourceId;
import compilerxyz.main.eval.StatementSite;
import compilerxyz.main.eval.TraceEntry;
import compilerxyz.main.gen.codec.SourceModuleCodec;
import compilerxyz.main.langhelp.CacheDamaged;
import compilerxyz.main.langhelp.CompileConfigs;
import compilerxyz.main.langhelp.Compiles;
import compilerxyz.main.langhelp.LocalFiles;
import compilerxyz.main.langhelp.Sources.SourceData;
import compilerxyz.main.langhelp.Sources.SourceResolved;
import compilerxyz.main.safejson.Json;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.main.safejson.JsonValues;
import compilerxyz.main.syntax.HashValue;
import compilerxyz.main.syntax.RemoteOrigin;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.IList;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.ProcessSpawn;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import compilerxyz.prelude.util.TOrderedMap;
import compilerxyz.prelude.util.TSet;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.sqlite.SQLiteConfig;

public final class CacheReal implements Artifacts, CompileConfigs, AutoCloseable {
    public static final int SCHEMA_VERSION = 162;
    private final CompileTraceCodec traceCodec = new CompileTraceCodec();
    private final CompileProductCodec productCodec = new CompileProductCodec();
    private static final int BUSY_TIMEOUT_MS = Integer.MAX_VALUE;

    private static final Pattern UNIVERSE_NAME = Pattern.compile("[A-Za-z0-9._-]+");
    private static final String LOCAL_KEY_PREFIX = "local:";

    private final Connection conn;
    private final Path remoteDir;
    private final Path partialDir;
    private final Path universesDir;
    private final Path runLockFile;
    private final FileChannel runLockChannel;
    private long runId;
    private TSet<CompileId> runCompilesNoted = new TSet<>();
    private TSet<String> runFetchesNoted = new TSet<>();
    private final TMap<String, FileChannel> universeLocks = new TMap<>();
    private final AtomicLong partialCounter = new AtomicLong();
    private final Object dbLock = new Object();
    private final HttpClient http =
            HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

    private final TMap<String, SourceSlot> sourceMem = new TMap<>();
    private final ReentrantLock sourceMapLock = new ReentrantLock();
    private final TMap<CompileId, TMap<ArtifactIdSource, String>> pendingArtifacts = new TMap<>();
    private final TMap<CompileId, CompileSlot> compileMem = new TMap<>();
    private final ReentrantLock compileMapLock = new ReentrantLock();
    private final ReentrantLock prepareLock = new ReentrantLock();

    private interface Transaction<T> {
        T transactionRun() throws SQLException, IOException;
    }

    static final class CompileSlot {
        final ReentrantLock lock = new ReentrantLock();
        Opt<CompileRes> value = Opt.none();
        TList<CompileId> deps = new TList<>();
        volatile Opt<Long> generation = Opt.none();
        int holders;
        boolean detached;
        final TMap<ArtifactIdSource, String> artifacts = new TMap<>();
    }

    private record StoredCompile(long generation, CompileRes res) {}

    public record UniverseRun(String universe, long generation) {}

    public record UniverseFacts(
            TSet<CompileId> compiles,
            TSet<SourceId> failed,
            TSet<BindSite> failedSites,
            TMap<BindSite, BindUse> binds,
            TSet<StatementSite> failedStatements,
            TSet<StatementSite> statements,
            TSet<StatementSite> functions,
            TSet<StatementSite> bodies,
            TSet<StatementSite> interfaceMethods,
            TSet<StatementSite> rootCalls,
            TMap<StatementSite, TSet<StatementSite>> calls,
            TSet<StatementSite> interrupted) {}

    public record CacheCollected(long compiles, long fetches) {}

    public record ResourceSample(long peakMb, long cpuMs, long wallMs, String outcome) {}

    private static final int RESOURCE_SAMPLES_KEPT = 32;

    private sealed interface StoreOutcome {
        record Meanwhile(StoredCompile stored) implements StoreOutcome {}

        record ViewStale(TList<String> changed) implements StoreOutcome {}

        record Written(Opt<Long> generation) implements StoreOutcome {}
    }

    private static final class Memo<V> {
        private final ReentrantLock lock = new ReentrantLock();
        private Opt<V> value = Opt.none();
        private long version;

        Result<V, String> memoGet(long currentVersion, Supplier<Result<V, String>> compute) {
            lock.lock();
            try {
                if (value.optIsSome() && version == currentVersion) return Result.ok(value.optUnwrap());
                var computed = compute.get();
                switch (computed) {
                    case Result.Ok<V, String> result -> {
                        value = Opt.some(result.value());
                        version = currentVersion;
                    }
                    case Result.Err<V, String> result -> {}
                }
                return computed;
            } finally {
                lock.unlock();
            }
        }

        Opt<V> memoPeek() {
            lock.lock();
            try {
                return value;
            } finally {
                lock.unlock();
            }
        }
    }

    static final class SourceSlot {
        final Memo<SourceResolved.Module> module = new Memo<>();
        final Memo<RemoteContent> remote = new Memo<>();
        int holders;
        boolean detached;
    }

    private sealed interface RemoteContent {
        record Blob(byte[] bytes) implements RemoteContent {}

        record Bundle(Path file, ZipFile zip, TSet<String> directories) implements RemoteContent {}
    }

    public static Path cacheDirDefault() {
        var env = System.getenv("ALLIG_CACHE_DIR");
        if (env != null && !env.isBlank()) return Path.of(env);
        var os = System.getProperty("os.name", "").toLowerCase();
        var home = System.getProperty("user.home");
        Path dir;
        if (os.contains("win")) {
            var local = System.getenv("LOCALAPPDATA");
            dir = local != null && !local.isBlank() ? Path.of(local) : Path.of(home, "AppData", "Local");
        } else if (os.contains("mac")) {
            dir = Path.of(home, "Library", "Caches");
        } else {
            var xdg = System.getenv("XDG_CACHE_HOME");
            dir = xdg != null && !xdg.isBlank() ? Path.of(xdg) : Path.of(home, ".cache");
        }
        return dir.resolve("allig");
    }

    public CacheReal(Path dir) {
        remoteDir = dir.resolve("remote");
        partialDir = dir.resolve("partial");
        universesDir = dir.resolve("universes");
        try {
            Files.createDirectories(dir);
            var runsDir = dir.resolve("runs");
            Files.createDirectories(runsDir);
            Files.createDirectories(universesDir);
            runLockFile = Files.createTempFile(runsDir, "run-", ".lock");
            runLockChannel = FileChannel.open(runLockFile, StandardOpenOption.WRITE);
            runLockChannel.lock();
            var config = new SQLiteConfig();
            config.setTransactionMode(SQLiteConfig.TransactionMode.IMMEDIATE);
            config.setBusyTimeout(BUSY_TIMEOUT_MS);
            var file = dir.resolve("cache.sqlite");
            if (!Files.exists(file)) {
                var fresh = Files.createTempFile(dir, "cache.sqlite-", ".new");
                try {
                    try (var created = new SQLiteConfig().createConnection("jdbc:sqlite:" + fresh);
                            var st = created.createStatement()) {
                        st.execute("PRAGMA journal_mode=WAL");
                    }
                    Files.createLink(file, fresh);
                } catch (FileAlreadyExistsException e) {
                    System.err.println("cache created by another process: " + e.getFile());
                } finally {
                    Files.delete(fresh);
                }
            }
            conn = config.createConnection("jdbc:sqlite:" + file);
            conn.setAutoCommit(true);
            try (var st = conn.createStatement()) {
                st.execute("PRAGMA journal_mode=WAL");
                st.execute("PRAGMA synchronous=NORMAL");
            }
            var cleared = transactionLocked(() -> {
                var existing = readSchemaVersion();
                var stale = existing.optIsSome() && existing.optUnwrap() != SCHEMA_VERSION;
                if (stale) {
                    System.err.println(
                            "cache cleared: schema version " + existing.optUnwrap() + " -> " + SCHEMA_VERSION);
                    dropTablesLocked();
                    deleteTree(remoteDir);
                }
                createTablesLocked();
                runRegisterLocked();
                return stale;
            });
            if (cleared) vacuumLocked();
            Files.createDirectories(remoteDir);
            Files.createDirectories(partialDir);
        } catch (SQLException | IOException e) {
            throw new RuntimeException("CacheReal: failed to open cache database", e);
        }
    }

    private void dropTablesLocked() throws SQLException {
        try (var st = conn.createStatement()) {
            st.executeUpdate("DROP TABLE IF EXISTS schema_version");
            st.executeUpdate("DROP TABLE IF EXISTS artifact_seq");
            st.executeUpdate("DROP TABLE IF EXISTS source_seq");
            st.executeUpdate("DROP TABLE IF EXISTS sources");
            st.executeUpdate("DROP TABLE IF EXISTS artifact_ids");
            st.executeUpdate("DROP TABLE IF EXISTS source_ids");
            st.executeUpdate("DROP TABLE IF EXISTS compile_configs");
            st.executeUpdate("DROP TABLE IF EXISTS remote_bytes");
            st.executeUpdate("DROP TABLE IF EXISTS artifacts");
            st.executeUpdate("DROP TABLE IF EXISTS compiles");
            st.executeUpdate("DROP TABLE IF EXISTS compile_deps");
            st.executeUpdate("DROP TABLE IF EXISTS compile_data");
            st.executeUpdate("DROP TABLE IF EXISTS local_sources");
            st.executeUpdate("DROP TABLE IF EXISTS compile_resources");
            st.executeUpdate("DROP TABLE IF EXISTS compile_config_sources");
            st.executeUpdate("DROP TABLE IF EXISTS compile_binds");
            st.executeUpdate("DROP TABLE IF EXISTS compile_traces");
            st.executeUpdate("DROP TABLE IF EXISTS compile_fetches");
            st.executeUpdate("DROP TABLE IF EXISTS runs");
            st.executeUpdate("DROP TABLE IF EXISTS run_compiles");
            st.executeUpdate("DROP TABLE IF EXISTS run_fetches");
            st.executeUpdate("DROP TABLE IF EXISTS universe_generations");
            st.executeUpdate("DROP TABLE IF EXISTS universe_roots");
        }
    }

    private void vacuumLocked() throws SQLException {
        try (var st = conn.createStatement()) {
            st.executeUpdate("VACUUM");
        }
    }

    private <T> T transactionLocked(Transaction<T> work) throws SQLException, IOException {
        conn.setAutoCommit(false);
        try {
            var out = work.transactionRun();
            conn.commit();
            return out;
        } catch (SQLException | IOException | RuntimeException e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(true);
        }
    }

    private void createTablesLocked() throws SQLException {
        {
            try (var st = conn.createStatement()) {
                st.executeUpdate("CREATE TABLE IF NOT EXISTS schema_version (version INTEGER NOT NULL)");
                st.executeUpdate("CREATE TABLE IF NOT EXISTS source_ids ("
                        + "id INTEGER PRIMARY KEY AUTOINCREMENT, spec_key TEXT NOT NULL UNIQUE)");
                st.executeUpdate("CREATE TABLE IF NOT EXISTS compile_configs ("
                        + "id INTEGER PRIMARY KEY AUTOINCREMENT, parent INTEGER NOT NULL, override_key TEXT NOT NULL,"
                        + " UNIQUE (parent, override_key))");
                st.executeUpdate("CREATE TABLE IF NOT EXISTS artifacts ("
                        + "compile_config INTEGER NOT NULL, source INTEGER NOT NULL, idx INTEGER NOT NULL,"
                        + " body TEXT NOT NULL, PRIMARY KEY (compile_config, source, idx))");
                st.executeUpdate("CREATE TABLE IF NOT EXISTS compiles ("
                        + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                        + " compile_config INTEGER NOT NULL, source INTEGER NOT NULL, result TEXT NOT NULL,"
                        + " UNIQUE (compile_config, source))");
                st.executeUpdate("CREATE TABLE IF NOT EXISTS compile_data ("
                        + "compile_config INTEGER NOT NULL, source INTEGER NOT NULL, key TEXT NOT NULL,"
                        + " PRIMARY KEY (compile_config, source, key))");
                st.executeUpdate(
                        "CREATE TABLE IF NOT EXISTS local_sources (key TEXT PRIMARY KEY, mtime INTEGER NOT NULL)");
                st.executeUpdate(
                        "CREATE TABLE IF NOT EXISTS compile_config_sources ("
                                + "source INTEGER NOT NULL, compile_config INTEGER NOT NULL, PRIMARY KEY (source, compile_config))");
                st.executeUpdate("CREATE INDEX IF NOT EXISTS compile_config_sources_by_config"
                        + " ON compile_config_sources (compile_config)");
                st.executeUpdate("CREATE INDEX IF NOT EXISTS compile_data_by_key ON compile_data (key)");
                st.executeUpdate("CREATE TABLE IF NOT EXISTS compile_traces ("
                        + "compile_config INTEGER NOT NULL, source INTEGER NOT NULL, body TEXT NOT NULL,"
                        + " PRIMARY KEY (compile_config, source))");
                st.executeUpdate("CREATE TABLE IF NOT EXISTS compile_deps ("
                        + "compile_config INTEGER NOT NULL, source INTEGER NOT NULL,"
                        + " dep_compile_config INTEGER NOT NULL, dep_source INTEGER NOT NULL,"
                        + " PRIMARY KEY (compile_config, source, dep_compile_config, dep_source))");
                st.executeUpdate(
                        "CREATE INDEX IF NOT EXISTS compile_deps_by_dep ON compile_deps (dep_source, dep_compile_config)");
                st.executeUpdate("CREATE TABLE IF NOT EXISTS compile_binds ("
                        + "compile_config INTEGER NOT NULL, source INTEGER NOT NULL, binds TEXT NOT NULL,"
                        + " statements TEXT NOT NULL, functions TEXT NOT NULL, bodies TEXT NOT NULL,"
                        + " interface_methods TEXT NOT NULL, root_calls TEXT NOT NULL, calls TEXT NOT NULL, interrupted TEXT NOT NULL,"
                        + " PRIMARY KEY (compile_config, source))");
                st.executeUpdate("CREATE TABLE IF NOT EXISTS compile_fetches ("
                        + "compile_config INTEGER NOT NULL, source INTEGER NOT NULL, origin_key TEXT NOT NULL,"
                        + " PRIMARY KEY (compile_config, source, origin_key))");
                st.executeUpdate("CREATE TABLE IF NOT EXISTS compile_resources ("
                        + "id INTEGER PRIMARY KEY AUTOINCREMENT, spec_key TEXT NOT NULL, peak_mb INTEGER NOT NULL,"
                        + " cpu_ms INTEGER NOT NULL, wall_ms INTEGER NOT NULL, outcome TEXT NOT NULL)");
                st.executeUpdate(
                        "CREATE INDEX IF NOT EXISTS compile_resources_by_key ON compile_resources (spec_key, id)");
                st.executeUpdate("CREATE TABLE IF NOT EXISTS runs ("
                        + "id INTEGER PRIMARY KEY AUTOINCREMENT, pid INTEGER NOT NULL, lock TEXT NOT NULL)");
                st.executeUpdate("CREATE TABLE IF NOT EXISTS run_compiles ("
                        + "run INTEGER NOT NULL, compile_config INTEGER NOT NULL, source INTEGER NOT NULL,"
                        + " PRIMARY KEY (run, compile_config, source))");
                st.executeUpdate("CREATE TABLE IF NOT EXISTS run_fetches ("
                        + "run INTEGER NOT NULL, origin_key TEXT NOT NULL, PRIMARY KEY (run, origin_key))");
                st.executeUpdate("CREATE TABLE IF NOT EXISTS universe_generations ("
                        + "universe TEXT NOT NULL, generation INTEGER NOT NULL, run INTEGER NOT NULL,"
                        + " complete INTEGER NOT NULL, PRIMARY KEY (universe, generation))");
                st.executeUpdate("CREATE TABLE IF NOT EXISTS universe_roots ("
                        + "universe TEXT NOT NULL, generation INTEGER NOT NULL,"
                        + " compile_config INTEGER NOT NULL, source INTEGER NOT NULL,"
                        + " PRIMARY KEY (universe, generation, compile_config, source))");
                for (var table : COMPILE_KEYED_TABLES) {
                    st.executeUpdate("CREATE INDEX IF NOT EXISTS " + table + "_by_source ON " + table + " (source)");
                }
            }
            if (readSchemaVersion().optIsNone()) {
                try (var ins = conn.prepareStatement("INSERT INTO schema_version (version) VALUES (?)")) {
                    ins.setInt(1, SCHEMA_VERSION);
                    ins.executeUpdate();
                }
            }
        }
    }

    public void cacheClear() {
        synchronized (this) {
            sourceMapLock.lock();
            try {
                remoteBundlesClose();
                for (var entry : sourceMem.entrySet()) entry.getValue().detached = true;
                sourceMem.clear();
            } finally {
                sourceMapLock.unlock();
            }
            compileMapLock.lock();
            try {
                for (var entry : compileMem.entrySet()) entry.getValue().detached = true;
                compileMem.clear();
            } finally {
                compileMapLock.unlock();
            }
            pendingArtifacts.clear();
            synchronized (dbLock) {
                try {
                    transactionLocked(() -> {
                        dropTablesLocked();
                        createTablesLocked();
                        runRegisterLocked();
                        deleteTree(remoteDir);
                        return Files.createDirectories(remoteDir);
                    });
                    vacuumLocked();
                } catch (SQLException | IOException e) {
                    throw new RuntimeException("CacheReal.cacheClear", e);
                }
            }
        }
    }

    private void runRegisterLocked() throws SQLException {
        try (var ps =
                conn.prepareStatement("INSERT INTO runs (pid, lock) VALUES (?, ?)", Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, ProcessHandle.current().pid());
            ps.setString(2, runLockFile.toString());
            ps.executeUpdate();
            try (var rs = ps.getGeneratedKeys()) {
                if (!rs.next()) throw new IllegalStateException("run registration returned no key");
                runId = rs.getLong(1);
            }
        }
        runCompilesNoted = new TSet<>();
        runFetchesNoted = new TSet<>();
    }

    private static String remoteFileName(String originKey) {
        return HexFormat.of().formatHex(sha256(originKey.getBytes(StandardCharsets.UTF_8)));
    }

    public static boolean universeNameValid(String universe) {
        return UNIVERSE_NAME.matcher(universe).matches();
    }

    private FileChannel universeLockAcquire(String universe) {
        if (!universeNameValid(universe)) throw new IllegalArgumentException("invalid universe name: " + universe);
        try {
            var channel = FileChannel.open(
                    universesDir.resolve(universe + ".lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
            channel.lock();
            return channel;
        } catch (IOException e) {
            throw new RuntimeException("CacheReal.universeLockAcquire " + universe, e);
        }
    }

    public void resourcesRecord(String specKey, ResourceSample sample) {
        synchronized (dbLock) {
            try {
                transactionLocked(() -> {
                    try (var ps = conn.prepareStatement("INSERT INTO compile_resources"
                            + " (spec_key, peak_mb, cpu_ms, wall_ms, outcome) VALUES (?, ?, ?, ?, ?)")) {
                        ps.setString(1, specKey);
                        ps.setLong(2, sample.peakMb());
                        ps.setLong(3, sample.cpuMs());
                        ps.setLong(4, sample.wallMs());
                        ps.setString(5, sample.outcome());
                        ps.executeUpdate();
                    }
                    try (var ps = conn.prepareStatement("DELETE FROM compile_resources WHERE spec_key = ? AND id NOT IN"
                            + " (SELECT id FROM compile_resources WHERE spec_key = ? ORDER BY id DESC LIMIT ?)")) {
                        ps.setString(1, specKey);
                        ps.setString(2, specKey);
                        ps.setInt(3, RESOURCE_SAMPLES_KEPT);
                        ps.executeUpdate();
                    }
                    return 0;
                });
            } catch (SQLException | IOException e) {
                throw new RuntimeException("CacheReal.resourcesRecord", e);
            }
        }
    }

    public TList<ResourceSample> resourcesSamples(String specKey) {
        synchronized (dbLock) {
            try (var ps = conn.prepareStatement("SELECT peak_mb, cpu_ms, wall_ms, outcome"
                    + " FROM compile_resources WHERE spec_key = ? ORDER BY id")) {
                ps.setString(1, specKey);
                try (var rs = ps.executeQuery()) {
                    return resourceRows(rs);
                }
            } catch (SQLException e) {
                throw new RuntimeException("CacheReal.resourcesSamples", e);
            }
        }
    }

    private static TList<ResourceSample> resourceRows(ResultSet rs) throws SQLException {
        var out = new TList<ResourceSample>();
        while (rs.next()) {
            out.add(new ResourceSample(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getString(4)));
        }
        return out;
    }

    public TList<ResourceSample> resourcesFleet(int limit) {
        synchronized (dbLock) {
            try (var ps = conn.prepareStatement("SELECT peak_mb, cpu_ms, wall_ms, outcome FROM"
                    + " (SELECT * FROM compile_resources WHERE outcome = 'ok' ORDER BY id DESC LIMIT ?) ORDER BY id")) {
                ps.setInt(1, limit);
                try (var rs = ps.executeQuery()) {
                    return resourceRows(rs);
                }
            } catch (SQLException e) {
                throw new RuntimeException("CacheReal.resourcesFleet", e);
            }
        }
    }

    public UniverseRun universeBegin(String universe) {
        var channel = universeLockAcquire(universe);
        synchronized (dbLock) {
            universeLocks.put(universe, channel);
            try {
                return transactionLocked(() -> {
                    long generation;
                    try (var ps = conn.prepareStatement(
                            "SELECT COALESCE(MAX(generation), 0) + 1 FROM universe_generations WHERE universe = ?")) {
                        ps.setString(1, universe);
                        try (var rs = ps.executeQuery()) {
                            if (!rs.next()) throw new IllegalStateException("generation query returned no row");
                            generation = rs.getLong(1);
                        }
                    }
                    try (var ps = conn.prepareStatement("INSERT INTO universe_generations"
                            + " (universe, generation, run, complete) VALUES (?, ?, ?, 0)")) {
                        ps.setString(1, universe);
                        ps.setLong(2, generation);
                        ps.setLong(3, runId);
                        ps.executeUpdate();
                    }
                    return new UniverseRun(universe, generation);
                });
            } catch (SQLException | IOException e) {
                throw new RuntimeException("CacheReal.universeBegin", e);
            }
        }
    }

    public void universeRoot(UniverseRun run, CompileId root) {
        synchronized (dbLock) {
            try (var ps = conn.prepareStatement("INSERT OR IGNORE INTO universe_roots"
                    + " (universe, generation, compile_config, source) SELECT ?, ?, ?, ?"
                    + " WHERE EXISTS (SELECT 1 FROM universe_generations WHERE universe = ? AND generation = ?)")) {
                ps.setString(1, run.universe());
                ps.setLong(2, run.generation());
                ps.setLong(3, root.compileConfig().value());
                ps.setLong(4, root.source().value());
                ps.setString(5, run.universe());
                ps.setLong(6, run.generation());
                ps.executeUpdate();
            } catch (SQLException e) {
                throw new RuntimeException("CacheReal.universeRoot", e);
            }
        }
    }

    public void universeComplete(UniverseRun run) {
        synchronized (dbLock) {
            try (var ps = conn.prepareStatement(
                    "UPDATE universe_generations SET complete = 1 WHERE universe = ? AND generation = ?")) {
                ps.setString(1, run.universe());
                ps.setLong(2, run.generation());
                ps.executeUpdate();
            } catch (SQLException e) {
                throw new RuntimeException("CacheReal.universeComplete", e);
            }
            universeLockRelease(run.universe());
        }
    }

    public void universeAbandon(UniverseRun run) {
        synchronized (dbLock) {
            universeLockRelease(run.universe());
        }
    }

    private void universeLockRelease(String universe) {
        try {
            universeLocks.getOpt(universe).optUnwrap().close();
        } catch (IOException e) {
            throw new RuntimeException("CacheReal.universeLockRelease " + universe, e);
        }
        universeLocks.remove(universe);
    }

    public <T> T universeLocked(String universe, Supplier<T> work) {
        var channel = universeLockAcquire(universe);
        synchronized (dbLock) {
            universeLocks.put(universe, channel);
        }
        try {
            return work.get();
        } finally {
            synchronized (dbLock) {
                universeLockRelease(universe);
            }
        }
    }

    public Result<UniverseFacts, String> universeFacts(String universe) {
        synchronized (dbLock) {
            try {
                long generation;
                try (var ps = conn.prepareStatement("SELECT generation, complete FROM universe_generations"
                        + " WHERE universe = ? ORDER BY generation DESC LIMIT 1")) {
                    ps.setString(1, universe);
                    try (var rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            return Result.err("universe " + universe + " has no generation; run at build or at test"
                                    + " with --universe " + universe);
                        }
                        generation = rs.getLong(1);
                        if (rs.getLong(2) == 0) {
                            return Result.err("generation " + generation + " of universe " + universe
                                    + " is incomplete (its run did not finish); rerun the universe");
                        }
                    }
                }
                TList<CompileId> roots;
                try (var ps = conn.prepareStatement(
                        "SELECT compile_config, source FROM universe_roots WHERE universe = ? AND generation = ?")) {
                    ps.setString(1, universe);
                    ps.setLong(2, generation);
                    roots = compileIdRows(ps);
                }
                var compiles = closureLocked(roots);
                var failedCompiles = new TSet<CompileId>();
                var failed = new TSet<SourceId>();
                try (var ps = conn.prepareStatement("SELECT 1 FROM compiles WHERE compile_config = ? AND source = ?")) {
                    for (var id : compiles) {
                        ps.setLong(1, id.compileConfig().value());
                        ps.setLong(2, id.source().value());
                        try (var rs = ps.executeQuery()) {
                            if (!rs.next()) {
                                failedCompiles.add(id);
                                failed.add(id.source());
                            }
                        }
                    }
                }
                var failedSites = new TSet<BindSite>();
                var binds = new TMap<BindSite, BindUse>();
                var failedStatements = new TSet<StatementSite>();
                var statements = new TSet<StatementSite>();
                var functions = new TSet<StatementSite>();
                var bodies = new TSet<StatementSite>();
                var interfaceMethods = new TSet<StatementSite>();
                var rootCalls = new TSet<StatementSite>();
                var calls = new TMap<StatementSite, TSet<StatementSite>>();
                var interrupted = new TSet<StatementSite>();
                try (var ps = conn.prepareStatement(
                        "SELECT binds, statements, functions, bodies, interface_methods,"
                                + " root_calls, calls, interrupted FROM compile_binds WHERE compile_config = ? AND source = ?")) {
                    for (var id : compiles) {
                        ps.setLong(1, id.compileConfig().value());
                        ps.setLong(2, id.source().value());
                        try (var rs = ps.executeQuery()) {
                            if (!rs.next()) {
                                return Result.err("universe " + universe + " is stale: "
                                        + sourcesSpecOf(id.source()).optUnwrap().sourceSpecAbsoluteSpecKey()
                                        + " (compile config "
                                        + id.compileConfig().value()
                                        + ") has no stored compile since its sources changed; rerun the universe");
                            }
                            var compileFailed = failedCompiles.contains(id);
                            for (var bind : productCodec
                                    .compileProductCodecBindsFromValue(parseJson(rs.getString(1)))
                                    .entrySet()) {
                                if (compileFailed) {
                                    if (bind.getValue().evaluated()) failedSites.add(bind.getKey());
                                    continue;
                                }
                                binds.put(
                                        bind.getKey(),
                                        binds.getOpt(bind.getKey())
                                                .optUnwrapOr(BindUse.NONE)
                                                .bindUseMerge(bind.getValue()));
                            }
                            (compileFailed ? failedStatements : statements)
                                    .addAll(productCodec.compileProductCodecSitesFromValue(parseJson(rs.getString(2))));
                            functions.addAll(
                                    productCodec.compileProductCodecSitesFromValue(parseJson(rs.getString(3))));
                            bodies.addAll(productCodec.compileProductCodecSitesFromValue(parseJson(rs.getString(4))));
                            interfaceMethods.addAll(
                                    productCodec.compileProductCodecSitesFromValue(parseJson(rs.getString(5))));
                            rootCalls.addAll(
                                    productCodec.compileProductCodecSitesFromValue(parseJson(rs.getString(6))));
                            interrupted.addAll(
                                    productCodec.compileProductCodecSitesFromValue(parseJson(rs.getString(8))));
                            for (var call :
                                    productCodec.compileProductCodecCallsFromValue(parseJson(rs.getString(7)))) {
                                calls.computeIfAbsentT(call.from(), k -> new TSet<>())
                                        .add(call.to());
                            }
                        }
                    }
                }
                return Result.ok(new UniverseFacts(
                        compiles,
                        failed,
                        failedSites,
                        binds,
                        failedStatements,
                        statements,
                        functions,
                        bodies,
                        interfaceMethods,
                        rootCalls,
                        calls,
                        interrupted));
            } catch (SQLException e) {
                throw new RuntimeException("CacheReal.universeFacts", e);
            }
        }
    }

    private TSet<CompileId> closureLocked(TList<CompileId> starts) throws SQLException {
        var out = new TSet<CompileId>();
        var pending = new ArrayDeque<CompileId>();
        for (var start : starts) pending.add(start);
        try (var ps = conn.prepareStatement(
                "SELECT dep_compile_config, dep_source FROM compile_deps WHERE compile_config = ? AND source = ?")) {
            while (!pending.isEmpty()) {
                var id = pending.poll();
                if (!out.add(id)) continue;
                ps.setLong(1, id.compileConfig().value());
                ps.setLong(2, id.source().value());
                for (var dep : compileIdRows(ps)) pending.add(dep);
            }
        }
        return out;
    }

    public CacheCollected cacheCollect() {
        synchronized (dbLock) {
            try {
                return transactionLocked(() -> {
                    var pid = ProcessHandle.current().pid();
                    var dead = new TList<Long>();
                    var deadLocks = new TList<Path>();
                    try (var ps = conn.prepareStatement("SELECT id, pid, lock FROM runs");
                            var rs = ps.executeQuery()) {
                        while (rs.next()) {
                            if (rs.getLong(1) == runId || rs.getLong(2) == pid) continue;
                            var lock = Path.of(rs.getString(3));
                            boolean held;
                            if (!Files.exists(lock)) {
                                held = false;
                            } else {
                                try (var channel = FileChannel.open(lock, StandardOpenOption.WRITE)) {
                                    var acquired = channel.tryLock();
                                    held = acquired == null;
                                    if (acquired != null) acquired.release();
                                }
                            }
                            if (held) continue;
                            dead.add(rs.getLong(1));
                            deadLocks.add(lock);
                        }
                    }
                    for (var run : dead) {
                        deleteWhere("runs", "id", run);
                        deleteWhere("run_compiles", "run", run);
                        deleteWhere("run_fetches", "run", run);
                    }
                    for (var lock : deadLocks) Files.deleteIfExists(lock);
                    try (var st = conn.createStatement()) {
                        for (var table : IList.of("universe_roots", "universe_generations")) {
                            st.executeUpdate(
                                    "DELETE FROM " + table + " WHERE generation < (SELECT MAX(latest.generation)"
                                            + " FROM universe_generations latest WHERE latest.universe = " + table
                                            + ".universe AND latest.complete = 1)");
                        }
                    }
                    var starts = new TList<CompileId>();
                    try (var ps = conn.prepareStatement(
                            "SELECT roots.compile_config, roots.source FROM universe_roots roots"
                                    + " JOIN universe_generations generations ON generations.universe = roots.universe"
                                    + " AND generations.generation = roots.generation WHERE generations.complete = 1")) {
                        starts.addAll(compileIdRows(ps));
                    }
                    try (var ps = conn.prepareStatement("SELECT compile_config, source FROM run_compiles")) {
                        starts.addAll(compileIdRows(ps));
                    }
                    var keep = closureLocked(starts);
                    var stored = new TSet<CompileId>();
                    long compiles = 0;
                    for (var table : COMPILE_KEYED_TABLES) {
                        try (var ps = conn.prepareStatement("SELECT DISTINCT compile_config, source FROM " + table)) {
                            for (var id : compileIdRows(ps)) {
                                if (!keep.contains(id) && stored.add(id)) compiles++;
                            }
                        }
                    }
                    for (var table : COMPILE_KEYED_TABLES) {
                        try (var ps = conn.prepareStatement(
                                "DELETE FROM " + table + " WHERE compile_config = ? AND source = ?")) {
                            for (var id : stored) {
                                ps.setLong(1, id.compileConfig().value());
                                ps.setLong(2, id.source().value());
                                ps.addBatch();
                            }
                            ps.executeBatch();
                        }
                    }
                    var fetched = new TSet<String>();
                    try (var ps = conn.prepareStatement(
                                    "SELECT origin_key FROM compile_fetches UNION SELECT origin_key FROM run_fetches");
                            var rs = ps.executeQuery()) {
                        while (rs.next()) fetched.add(remoteFileName(rs.getString(1)));
                    }
                    long fetches = 0;
                    try (var listing = Files.list(remoteDir)) {
                        for (var file : listing.toList()) {
                            if (fetched.contains(file.getFileName().toString())) continue;
                            Files.delete(file);
                            fetches++;
                        }
                    }
                    return new CacheCollected(compiles, fetches);
                });
            } catch (SQLException | IOException e) {
                throw new RuntimeException("CacheReal.cacheCollect", e);
            }
        }
    }

    private Opt<Integer> readSchemaVersion() throws SQLException {
        try (var st = conn.createStatement()) {
            st.executeUpdate("CREATE TABLE IF NOT EXISTS schema_version (version INTEGER NOT NULL)");
        }
        try (var rs = conn.createStatement().executeQuery("SELECT version FROM schema_version")) {
            return rs.next() ? Opt.some(rs.getInt(1)) : Opt.none();
        }
    }

    public static String sourceKeyLocal(String client, String path) {
        return LOCAL_KEY_PREFIX + client + ":" + path;
    }

    public static String sourceKey(String client, SourceSpecAbsolute spec) {
        return switch (spec) {
            case SourceSpecAbsolute.Local sourceSpecAbsolute -> sourceKeyLocal(client, sourceSpecAbsolute.path());
            case SourceSpecAbsolute.Remote sourceSpecAbsolute -> sourceSpecAbsolute.sourceSpecAbsoluteSpecKey();
            case SourceSpecAbsolute.Virtual sourceSpecAbsolute -> sourceSpecAbsolute.sourceSpecAbsoluteSpecKey();
        };
    }

    private SourceId sourceIdFor(String specKey) {
        synchronized (dbLock) {
            try {
                try (var ps = conn.prepareStatement("INSERT OR IGNORE INTO source_ids (spec_key) VALUES (?)")) {
                    ps.setString(1, specKey);
                    ps.executeUpdate();
                }
                try (var ps = conn.prepareStatement("SELECT id FROM source_ids WHERE spec_key = ?")) {
                    ps.setString(1, specKey);
                    try (var rs = ps.executeQuery()) {
                        if (!rs.next()) throw new IllegalStateException("source id missing after insert: " + specKey);
                        return new SourceId(rs.getLong(1));
                    }
                }
            } catch (SQLException e) {
                throw new RuntimeException("CacheReal.sourceIdFor", e);
            }
        }
    }

    @Override
    public CompileConfigId compileConfigsIntern(CompileConfigId parent, String key, SourceId minting) {
        synchronized (dbLock) {
            try {
                try (var ps = conn.prepareStatement(
                        "INSERT OR IGNORE INTO compile_configs (parent, override_key) VALUES (?, ?)")) {
                    ps.setLong(1, parent.value());
                    ps.setString(2, key);
                    ps.executeUpdate();
                }
                long id;
                try (var ps =
                        conn.prepareStatement("SELECT id FROM compile_configs WHERE parent = ? AND override_key = ?")) {
                    ps.setLong(1, parent.value());
                    ps.setString(2, key);
                    try (var rs = ps.executeQuery()) {
                        if (!rs.next()) throw new IllegalStateException("compile config missing after insert: " + key);
                        id = rs.getLong(1);
                    }
                }
                try (var ps = conn.prepareStatement(
                        "INSERT OR IGNORE INTO compile_config_sources (source, compile_config) VALUES (?, ?)")) {
                    ps.setLong(1, minting.value());
                    ps.setLong(2, id);
                    ps.executeUpdate();
                }
                return new CompileConfigId(id);
            } catch (SQLException e) {
                throw new RuntimeException("CacheReal.compileConfigsIntern", e);
            }
        }
    }

    public TList<CompileId> compilesTraceUnits() {
        synchronized (dbLock) {
            try (var ps = conn.prepareStatement("SELECT compile_config, source FROM compile_traces")) {
                return compileIdRows(ps);
            } catch (SQLException e) {
                throw new RuntimeException("CacheReal.compilesTraceUnits", e);
            }
        }
    }

    public Opt<TList<TraceEntry>> compilesTraceGet(CompileId id) {
        synchronized (dbLock) {
            try (var ps =
                    conn.prepareStatement("SELECT body FROM compile_traces WHERE compile_config = ? AND source = ?")) {
                ps.setLong(1, id.compileConfig().value());
                ps.setLong(2, id.source().value());
                try (var rs = ps.executeQuery()) {
                    if (!rs.next()) return Opt.none();
                    return Opt.some(traceCodec.compileTraceCodecFromValue(parseJson(rs.getString(1))));
                }
            } catch (SQLException e) {
                throw new RuntimeException("CacheReal.compilesTraceGet", e);
            } catch (Json.DeserializationException e) {
                throw new CacheDamaged("compile trace: " + e.getMessage());
            }
        }
    }

    public CacheSession cacheSession(CacheClient client) {
        return new CacheSession(this, client);
    }

    void cacheSessionClose(CacheSession session) {
        compileMapLock.lock();
        try {
            for (var entry : session.compiles.entrySet()) compileSlotRelease(entry.getKey(), entry.getValue());
            session.compiles.clear();
        } finally {
            compileMapLock.unlock();
        }
        sourceMapLock.lock();
        try {
            for (var entry : session.sources.entrySet()) sourceSlotRelease(entry.getKey(), entry.getValue());
            session.sources.clear();
        } finally {
            sourceMapLock.unlock();
        }
    }

    private void compileSlotRelease(CompileId id, CompileSlot slot) {
        slot.holders--;
        if (slot.holders > 0 || slot.detached) return;
        compileMem.remove(id);
        slot.detached = true;
    }

    private void sourceSlotRelease(String specKey, SourceSlot slot) {
        slot.holders--;
        if (slot.holders > 0 || slot.detached) return;
        sourceMem.remove(specKey);
        slot.detached = true;
        remoteBundleClose(slot);
    }

    private SourceSlot sourceSlot(CacheSession session, String specKey) {
        sourceMapLock.lock();
        try {
            var held = session.sources.getOpt(specKey);
            if (held.optIsSome() && !held.optUnwrap().detached) return held.optUnwrap();
            var slot = sourceMem.computeIfAbsentT(specKey, k -> new SourceSlot());
            slot.holders++;
            session.sources.put(specKey, slot);
            if (held.optIsSome()) sourceSlotRelease(specKey, held.optUnwrap());
            return slot;
        } finally {
            sourceMapLock.unlock();
        }
    }

    private Result<SourceResolved.Module, String> sourceShared(
            CacheSession session, String specKey, long version, Supplier<Result<SourceResolved.Module, String>> parse) {
        return sourceSlot(session, specKey).module.memoGet(version, parse);
    }

    private void remoteBundlesClose() {
        for (var entry : sourceMem.entrySet()) remoteBundleClose(entry.getValue());
    }

    private static void remoteBundleClose(SourceSlot slot) {
        var content = slot.remote.memoPeek();
        if (content.optIsNone()) return;
        switch (content.optUnwrap()) {
            case RemoteContent.Blob remoteContent -> {}
            case RemoteContent.Bundle remoteContent -> {
                try {
                    remoteContent.zip().close();
                } catch (IOException e) {
                    throw new RuntimeException("CacheReal.remoteBundleClose " + remoteContent.file(), e);
                }
            }
        }
    }

    private static void deleteTree(Path dir) throws IOException {
        if (!Files.exists(dir)) return;
        try (var walk = Files.walk(dir)) {
            for (var p : walk.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
        }
    }

    private static Result<SourceResolved, String> widen(Result<SourceResolved.Module, String> res) {
        return switch (res) {
            case Result.Ok<SourceResolved.Module, String> result -> Result.ok(result.value());
            case Result.Err<SourceResolved.Module, String> result -> Result.err(result.error());
        };
    }

    Result<SourceResolved, String> sourcesGet(CacheSession session, ImportRequest request) {
        var rejected = ImportRequest.headersRejected(request);
        if (rejected.optIsSome()) return Result.err(rejected.optUnwrap());
        var spec = request.spec();
        switch (spec) {
            case SourceSpecAbsolute.Virtual sourceSpecAbsolute -> {
                return Result.err("virtual sources are not supported by the real cache: " + sourceSpecAbsolute.name());
            }
            case SourceSpecAbsolute.Local sourceSpecAbsolute -> {
                var path = sourceSpecAbsolute.path();
                LocalFiles.LocalFileStat stat;
                switch (session.client.files().localFilesStat(path)) {
                    case Result.Ok<LocalFiles.LocalFileStat, String> result -> stat = result.value();
                    case Result.Err<LocalFiles.LocalFileStat, String> result -> {
                        return Result.err("failed to read local source " + path + ": " + result.error());
                    }
                }
                long mtime;
                switch (stat) {
                    case LocalFiles.LocalFileStat.Directory localFileStat -> {
                        return Result.ok(new SourceResolved.Bundle(sourceSpecAbsolute));
                    }
                    case LocalFiles.LocalFileStat.Absent localFileStat -> {
                        return Result.err("local source not found: " + path);
                    }
                    case LocalFiles.LocalFileStat.File localFileStat -> mtime = localFileStat.mtimeMs();
                }
                if (!isModulePath(path)) {
                    return Result.err(neitherModuleNorBundle(path));
                }
                var specKey = sourceKeyLocal(session.client.id(), path);
                var version = mtime;
                return widen(sourceShared(session, specKey, version, () -> {
                    byte[] raw;
                    switch (session.client.files().localFilesRead(path)) {
                        case Result.Ok<LocalFiles.LocalFileRead, String> result ->
                            raw = result.value().bytes();
                        case Result.Err<LocalFiles.LocalFileRead, String> result -> {
                            return Result.err("failed to read local source " + path + ": " + result.error());
                        }
                    }
                    SourceModule module;
                    try {
                        module = SourceModuleCodec.deserialize(moduleText(raw));
                    } catch (IOException | RuntimeException e) {
                        return Result.err("failed to parse local source " + path + ": " + e.getMessage());
                    }
                    var id = sourceIdFor(specKey);
                    return Result.ok(
                            new SourceResolved.Module(id, module, Opt.some(new Compiles.LocalMeta(path, version))));
                }));
            }
            case SourceSpecAbsolute.Remote sourceSpecAbsolute -> {
                RemoteContent content;
                switch (remoteContent(session, sourceSpecAbsolute.origin(), request.headers())) {
                    case Result.Ok<RemoteContent, String> result -> content = result.value();
                    case Result.Err<RemoteContent, String> result -> {
                        return Result.err(result.error());
                    }
                }
                if (sourceSpecAbsolute.subpath().isEmpty()) {
                    switch (content) {
                        case RemoteContent.Bundle remoteContent -> {
                            return Result.ok(new SourceResolved.Bundle(sourceSpecAbsolute));
                        }
                        case RemoteContent.Blob remoteContent -> {
                            if (!isModulePath(sourceSpecAbsolute.origin().remoteOriginDesc())) {
                                return Result.err(neitherModuleNorBundle(
                                        sourceSpecAbsolute.origin().remoteOriginDesc()));
                            }
                            var specKey = sourceSpecAbsolute.sourceSpecAbsoluteSpecKey();
                            return widen(sourceShared(session, specKey, 0L, () -> {
                                SourceModule module;
                                try {
                                    module = SourceModuleCodec.deserialize(moduleText(remoteContent.bytes()));
                                } catch (IOException | RuntimeException e) {
                                    return Result.err("failed to parse remote source "
                                            + sourceSpecAbsolute.origin().remoteOriginDesc() + ": " + e.getMessage());
                                }
                                return Result.ok(new SourceResolved.Module(sourceIdFor(specKey), module, Opt.none()));
                            }));
                        }
                    }
                }
                RemoteContent.Bundle bundle;
                switch (content) {
                    case RemoteContent.Bundle remoteContent -> bundle = remoteContent;
                    case RemoteContent.Blob remoteContent -> {
                        return Result.err("remote source is not a bundle but a subpath was requested: "
                                + sourceSpecAbsolute.subpath());
                    }
                }
                var subpath = sourceSpecAbsolute.subpath();
                ZipEntry entry;
                switch (bundleEntry(bundle, subpath)) {
                    case Result.Ok<ZipEntry, String> result -> entry = result.value();
                    case Result.Err<ZipEntry, String> result -> {
                        if (bundle.directories().contains(subpath.endsWith("/") ? subpath : subpath + "/")) {
                            return Result.ok(new SourceResolved.Bundle(sourceSpecAbsolute));
                        }
                        return Result.err(result.error());
                    }
                }
                if (!isModulePath(sourceSpecAbsolute.subpath())) {
                    return Result.err(neitherModuleNorBundle(
                            sourceSpecAbsolute.origin().remoteOriginDesc() + " " + sourceSpecAbsolute.subpath()));
                }
                var entryKey = sourceSpecAbsolute.sourceSpecAbsoluteSpecKey();
                return widen(sourceShared(session, entryKey, 0L, () -> {
                    byte[] entryBytes;
                    switch (bundleEntryBytes(bundle, entry)) {
                        case Result.Ok<byte[], String> result -> entryBytes = result.value();
                        case Result.Err<byte[], String> result -> {
                            return Result.err(result.error());
                        }
                    }
                    SourceModule module;
                    try {
                        module = SourceModuleCodec.deserialize(moduleText(entryBytes));
                    } catch (IOException | RuntimeException e) {
                        return Result.err("failed to parse remote source "
                                + sourceSpecAbsolute.origin().remoteOriginDesc() + ": " + e.getMessage());
                    }
                    return Result.ok(new SourceResolved.Module(sourceIdFor(entryKey), module, Opt.none()));
                }));
            }
        }
    }

    public static boolean isModulePath(String path) {
        return path.endsWith(".at") || path.endsWith(".atz");
    }

    private static String neitherModuleNorBundle(String desc) {
        return desc + " is neither a module nor a bundle; use open for file bytes";
    }

    private Result<RemoteContent, String> remoteContent(
            CacheSession session, RemoteOrigin origin, TOrderedMap<String, String> headers) {
        synchronized (dbLock) {
            if (runFetchesNoted.add(origin.remoteOriginKey())) {
                try (var ps =
                        conn.prepareStatement("INSERT OR IGNORE INTO run_fetches (run, origin_key) VALUES (?, ?)")) {
                    ps.setLong(1, runId);
                    ps.setString(2, origin.remoteOriginKey());
                    ps.executeUpdate();
                } catch (SQLException e) {
                    throw new RuntimeException("CacheReal.remoteContent run fetch", e);
                }
            }
        }
        return sourceSlot(session, new SourceSpecAbsolute.Remote(origin, "").sourceSpecAbsoluteSpecKey())
                .remote
                .memoGet(0L, () -> {
                    var file = remoteDir.resolve(remoteFileName(origin.remoteOriginKey()));
                    Result<byte[], String> loaded;
                    if (Files.isRegularFile(file)) {
                        var cached = remoteFileBytes(file);
                        loaded = switch (origin) {
                            case RemoteOrigin.Http remoteOrigin ->
                                verifyHash(remoteOrigin.url(), cached, remoteOrigin.hash());
                            case RemoteOrigin.Git remoteOrigin -> Result.ok(cached);
                        };
                    } else {
                        System.err.println("pull start " + origin.remoteOriginDesc());
                        var pullStartMs = System.currentTimeMillis();
                        Result<byte[], String> fetched = switch (origin) {
                            case RemoteOrigin.Http remoteOrigin -> {
                                var url = remoteOrigin.url();
                                try {
                                    var builder = HttpRequest.newBuilder(URI.create(url))
                                            .GET();
                                    for (var header : headers.entrySet()) {
                                        builder = builder.header(header.getKey(), header.getValue());
                                    }
                                    var response = http.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray());
                                    if (response.statusCode() != 200) {
                                        yield Result.err("remote fetch failed (" + response.statusCode() + "): " + url);
                                    }
                                    yield verifyHash(url, response.body(), remoteOrigin.hash());
                                } catch (IOException e) {
                                    yield Result.err("remote fetch failed: " + url + ": " + e.getMessage());
                                } catch (InterruptedException e) {
                                    Thread.currentThread().interrupt();
                                    yield Result.err("remote fetch interrupted: " + url);
                                }
                            }
                            case RemoteOrigin.Git remoteOrigin -> {
                                Path dir;
                                try {
                                    dir = Files.createTempDirectory("allig-git");
                                } catch (IOException e) {
                                    yield Result.err("git fetch: cannot create a work directory: " + e.getMessage());
                                }
                                try {
                                    for (var argv : new String[][] {
                                        {"git", "init", "-q", "."},
                                        {"git", "fetch", "-q", "--depth", "1", remoteOrigin.url(), remoteOrigin.commit()
                                        },
                                    }) {
                                        Result<byte[], String> gitRes = gitOutput(dir, argv);
                                        switch (gitRes) {
                                            case Result.Ok<byte[], String> result -> {}
                                            case Result.Err<byte[], String> result -> {
                                                yield Result.err(result.error());
                                            }
                                        }
                                    }
                                    var head = gitOutput(dir, "git", "rev-parse", "FETCH_HEAD");
                                    switch (head) {
                                        case Result.Ok<byte[], String> result -> {
                                            var got = new String(result.value(), StandardCharsets.UTF_8).trim();
                                            if (!got.equals(remoteOrigin.commit())) {
                                                yield Result.err("git fetch of " + remoteOrigin.remoteOriginDesc()
                                                        + " yielded commit " + got);
                                            }
                                        }
                                        case Result.Err<byte[], String> result -> {
                                            yield Result.err(result.error());
                                        }
                                    }
                                    yield gitOutput(dir, "git", "archive", "--format=zip", "FETCH_HEAD");
                                } finally {
                                    try {
                                        deleteTree(dir);
                                    } catch (IOException e) {
                                        throw new RuntimeException("CacheReal.gitArchive cleanup " + dir, e);
                                    }
                                }
                            }
                        };
                        var pullEndMs = System.currentTimeMillis();
                        System.err.println("pull end " + origin.remoteOriginDesc() + " " + logTime(pullStartMs) + " -> "
                                + logTime(pullEndMs) + " (" + (pullEndMs - pullStartMs) + " ms)"
                                + switch (fetched) {
                                    case Result.Ok<byte[], String> result -> "";
                                    case Result.Err<byte[], String> result -> " failed";
                                });
                        switch (fetched) {
                            case Result.Ok<byte[], String> result -> {
                                var partial = partialDir.resolve(ProcessHandle.current()
                                                .pid() + "-" + partialCounter.getAndIncrement() + ".partial");
                                try {
                                    Files.write(partial, result.value());
                                    Files.move(
                                            partial,
                                            file,
                                            StandardCopyOption.ATOMIC_MOVE,
                                            StandardCopyOption.REPLACE_EXISTING);
                                } catch (IOException e) {
                                    try {
                                        Files.deleteIfExists(partial);
                                    } catch (IOException discard) {
                                        e.addSuppressed(discard);
                                    }
                                    throw new RuntimeException("CacheReal.storeRemote " + file, e);
                                }
                            }
                            case Result.Err<byte[], String> result -> {}
                        }
                        loaded = fetched;
                    }
                    byte[] bytes;
                    switch (loaded) {
                        case Result.Ok<byte[], String> result -> bytes = result.value();
                        case Result.Err<byte[], String> result -> {
                            return Result.err(result.error());
                        }
                    }
                    if (!(bytes.length >= 4 && bytes[0] == 'P' && bytes[1] == 'K' && bytes[2] == 3 && bytes[3] == 4)) {
                        return Result.ok(new RemoteContent.Blob(bytes));
                    }
                    ZipFile zip;
                    try {
                        zip = new ZipFile(file.toFile());
                    } catch (IOException e) {
                        return Result.err("failed to open bundle " + file + ": " + e.getMessage());
                    }
                    var directories = new TSet<String>();
                    var entries = zip.entries();
                    while (entries.hasMoreElements()) {
                        var name = entries.nextElement().getName();
                        for (var slash = name.indexOf('/'); slash >= 0; slash = name.indexOf('/', slash + 1)) {
                            directories.add(name.substring(0, slash + 1));
                        }
                    }
                    return Result.ok(new RemoteContent.Bundle(file, zip, directories));
                });
    }

    private static Result<ZipEntry, String> bundleEntry(RemoteContent.Bundle bundle, String name) {
        if (name.endsWith("/")) return Result.err("bundle entry is a directory: " + name);
        var entry = bundle.zip().getEntry(name);
        if (entry == null || !entry.getName().equals(name)) return Result.err("bundle entry not found: " + name);
        return Result.ok(entry);
    }

    private static Result<byte[], String> bundleEntryBytes(RemoteContent.Bundle bundle, ZipEntry entry) {
        try (var in = bundle.zip().getInputStream(entry)) {
            return Result.ok(in.readAllBytes());
        } catch (IOException e) {
            return Result.err(
                    "failed to read bundle entry " + entry.getName() + " of " + bundle.file() + ": " + e.getMessage());
        }
    }

    private static byte[] remoteFileBytes(Path file) {
        try {
            return Files.readAllBytes(file);
        } catch (IOException e) {
            throw new RuntimeException("CacheReal.remoteFileBytes " + file, e);
        }
    }

    private static Result<byte[], String> gitOutput(Path dir, String... argv) {
        try {
            var proc = ProcessSpawn.spawnStart(
                    new ProcessBuilder(argv).directory(dir.toFile()).redirectError(ProcessBuilder.Redirect.PIPE));
            var out = proc.getInputStream().readAllBytes();
            var err = new String(proc.getErrorStream().readAllBytes(), StandardCharsets.UTF_8);
            var code = proc.waitFor();
            if (code != 0) return Result.err(String.join(" ", argv) + " failed (" + code + "): " + err.trim());
            return Result.ok(out);
        } catch (IOException e) {
            return Result.err(String.join(" ", argv) + " failed: " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Result.err(String.join(" ", argv) + " interrupted");
        }
    }

    private static String moduleText(byte[] bytes) throws IOException {
        var zstd = bytes.length >= 4
                && bytes[0] == (byte) 0x28
                && bytes[1] == (byte) 0xB5
                && bytes[2] == (byte) 0x2F
                && bytes[3] == (byte) 0xFD;
        if (!zstd) return new String(bytes, StandardCharsets.UTF_8);
        try (var in = new ZstdInputStream(new ByteArrayInputStream(bytes))) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    Result<SourceData, String> sourcesGetData(CacheSession session, ImportRequest request) {
        var rejected = ImportRequest.headersRejected(request);
        if (rejected.optIsSome()) return Result.err(rejected.optUnwrap());
        var spec = request.spec();
        switch (spec) {
            case SourceSpecAbsolute.Virtual sourceSpecAbsolute -> {
                return Result.err("virtual sources are not supported by the real cache: " + sourceSpecAbsolute.name());
            }
            case SourceSpecAbsolute.Local sourceSpecAbsolute -> {
                var path = sourceSpecAbsolute.path();
                LocalFiles.LocalFileStat stat;
                switch (session.client.files().localFilesStat(path)) {
                    case Result.Ok<LocalFiles.LocalFileStat, String> result -> stat = result.value();
                    case Result.Err<LocalFiles.LocalFileStat, String> result -> {
                        return Result.err("failed to read local file " + path + ": " + result.error());
                    }
                }
                switch (stat) {
                    case LocalFiles.LocalFileStat.Directory localFileStat -> {
                        return Result.err("local file is a directory: " + path);
                    }
                    case LocalFiles.LocalFileStat.Absent localFileStat -> {
                        return Result.err("local file not found: " + path);
                    }
                    case LocalFiles.LocalFileStat.File localFileStat -> {}
                }
                return switch (session.client.files().localFilesRead(path)) {
                    case Result.Ok<LocalFiles.LocalFileRead, String> result ->
                        Result.ok(new SourceData(
                                result.value().bytes(),
                                Opt.some(new Compiles.LocalMeta(
                                        path, result.value().mtimeMs()))));
                    case Result.Err<LocalFiles.LocalFileRead, String> result ->
                        Result.err("failed to read local file " + path + ": " + result.error());
                };
            }
            case SourceSpecAbsolute.Remote sourceSpecAbsolute -> {
                RemoteContent content;
                switch (remoteContent(session, sourceSpecAbsolute.origin(), request.headers())) {
                    case Result.Ok<RemoteContent, String> result -> content = result.value();
                    case Result.Err<RemoteContent, String> result -> {
                        return Result.err(result.error());
                    }
                }
                Result<byte[], String> bytes = switch (content) {
                    case RemoteContent.Blob remoteContent ->
                        sourceSpecAbsolute.subpath().isEmpty()
                                ? Result.ok(remoteContent.bytes())
                                : Result.err("remote source is not a bundle but a subpath was requested: "
                                        + sourceSpecAbsolute.subpath());
                    case RemoteContent.Bundle remoteContent ->
                        sourceSpecAbsolute.subpath().isEmpty()
                                ? Result.ok(remoteFileBytes(remoteContent.file()))
                                : switch (bundleEntry(remoteContent, sourceSpecAbsolute.subpath())) {
                                    case Result.Ok<ZipEntry, String> result ->
                                        bundleEntryBytes(remoteContent, result.value());
                                    case Result.Err<ZipEntry, String> result -> Result.err(result.error());
                                };
                };
                return switch (bytes) {
                    case Result.Ok<byte[], String> result -> Result.ok(new SourceData(result.value(), Opt.none()));
                    case Result.Err<byte[], String> result -> Result.err(result.error());
                };
            }
        }
    }

    Compiles.LocalMeta sourcesLocalMeta(CacheSession session, String path) {
        return switch (session.client.files().localFilesStat(path)) {
            case Result.Err<LocalFiles.LocalFileStat, String> result ->
                new Compiles.LocalMeta(path, Compiles.LocalMeta.ABSENT);
            case Result.Ok<LocalFiles.LocalFileStat, String> result ->
                switch (result.value()) {
                    case LocalFiles.LocalFileStat.Absent localFileStat ->
                        new Compiles.LocalMeta(path, Compiles.LocalMeta.ABSENT);
                    case LocalFiles.LocalFileStat.Directory localFileStat ->
                        new Compiles.LocalMeta(path, localFileStat.mtimeMs());
                    case LocalFiles.LocalFileStat.File localFileStat ->
                        new Compiles.LocalMeta(path, localFileStat.mtimeMs());
                };
        };
    }

    private static byte[] sha256(byte[] bytes) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(bytes);
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("SHA-256 unavailable", e);
        }
    }

    private static Result<byte[], String> verifyHash(String url, byte[] bytes, HashValue hash) {
        var actual = sha256(bytes);
        switch (hash) {
            case HashValue.Sha256 expected -> {
                if (!Arrays.equals(actual, expected.digest())) {
                    return Result.err("remote hash mismatch for " + url + ": expected " + hash.hashValueHashKey()
                            + ", got sha256:" + HexFormat.of().formatHex(actual));
                }
            }
        }
        return Result.ok(bytes);
    }

    @Override
    public synchronized Opt<ArtifactBody> artifactsGet(ArtifactIdSource id) {
        var pendingCompile = pendingArtifacts.getOpt(id.compileId());
        if (pendingCompile.optIsSome()) {
            var pending = pendingCompile.optUnwrap().getOpt(id);
            if (pending.optIsSome()) {
                return Opt.some(decodeBody(pending.optUnwrap()));
            }
        }
        Opt<CompileSlot> slot;
        compileMapLock.lock();
        try {
            slot = compileMem.getOpt(id.compileId());
        } finally {
            compileMapLock.unlock();
        }
        if (slot.optIsSome()) {
            var held = slot.optUnwrap().artifacts.getOpt(id);
            if (held.optIsSome()) return Opt.some(decodeBody(held.optUnwrap()));
        }
        synchronized (dbLock) {
            try (var ps = conn.prepareStatement(
                    "SELECT body FROM artifacts WHERE compile_config = ? AND source = ? AND idx = ?")) {
                ps.setLong(1, id.compileId().compileConfig().value());
                ps.setLong(2, id.compileId().source().value());
                ps.setLong(3, id.index());
                try (var rs = ps.executeQuery()) {
                    if (!rs.next()) return Opt.none();
                    var text = rs.getString(1);
                    if (slot.optIsSome()) slot.optUnwrap().artifacts.put(id, text);
                    return Opt.some(decodeBody(text));
                }
            } catch (SQLException e) {
                throw new RuntimeException("CacheReal.artifactsGet", e);
            }
        }
    }

    @Override
    public synchronized void artifactsSet(ArtifactIdSource id, ArtifactBody body) {
        pendingArtifacts
                .computeIfAbsentT(id.compileId(), k -> new TMap<>())
                .put(id, JsonValues.serialize(ArtifactJson.encodeArtifactBody(body)));
    }

    private static ArtifactBody decodeBody(String text) {
        return ArtifactJson.decodeArtifactBody(parseJson(text));
    }

    public void compilesPrepare(CacheClient client) {
        prepareLock.lock();
        try {
            synchronized (dbLock) {
                try {
                    transactionLocked(() -> {
                        var dirty = new TList<String>();
                        var prefix = sourceKeyLocal(client.id(), "");
                        var paths = new TList<String>();
                        var recorded = new TList<Long>();
                        try (var ps = conn.prepareStatement(
                                "SELECT key, mtime FROM local_sources WHERE substr(key, 1, ?) = ?")) {
                            ps.setInt(1, prefix.length());
                            ps.setString(2, prefix);
                            try (var rs = ps.executeQuery()) {
                                while (rs.next()) {
                                    paths.add(rs.getString(1).substring(prefix.length()));
                                    recorded.add(rs.getLong(2));
                                }
                            }
                        }
                        var stats = client.files().localFilesStatAll(paths);
                        for (int i = 0; i < paths.size(); i++) {
                            var was = recorded.get(i);
                            boolean changed = switch (stats.get(i)) {
                                case Result.Err<LocalFiles.LocalFileStat, String> result -> true;
                                case Result.Ok<LocalFiles.LocalFileStat, String> result ->
                                    switch (result.value()) {
                                        case LocalFiles.LocalFileStat.Absent localFileStat ->
                                            was != Compiles.LocalMeta.ABSENT;
                                        case LocalFiles.LocalFileStat.Directory localFileStat -> true;
                                        case LocalFiles.LocalFileStat.File localFileStat ->
                                            localFileStat.mtimeMs() != was;
                                    };
                            };
                            if (changed) dirty.add(paths.get(i));
                        }
                        return invalidateLocked(client.id(), dirty);
                    });
                } catch (SQLException | IOException e) {
                    throw new RuntimeException("CacheReal.compilesPrepare", e);
                }
            }
        } finally {
            prepareLock.unlock();
        }
    }

    private static final IList<String> COMPILE_KEYED_TABLES = IList.of(
            "compiles",
            "artifacts",
            "compile_deps",
            "compile_data",
            "compile_binds",
            "compile_fetches",
            "compile_traces");

    private static final IList<String> COMPILE_TABLES = IList.of(
            "compiles",
            "artifacts",
            "compile_deps",
            "compile_data",
            "compile_binds",
            "compile_fetches",
            "compile_config_sources");

    private TList<Long> longColumn(String sql, long arg) throws SQLException {
        var out = new TList<Long>();
        try (var ps = conn.prepareStatement(sql)) {
            ps.setLong(1, arg);
            try (var rs = ps.executeQuery()) {
                while (rs.next()) out.add(rs.getLong(1));
            }
        }
        return out;
    }

    private void deleteWhere(String table, String column, long value) throws SQLException {
        try (var ps = conn.prepareStatement("DELETE FROM " + table + " WHERE " + column + " = ?")) {
            ps.setLong(1, value);
            ps.executeUpdate();
        }
    }

    public TList<SourceId> compilesInvalidatePaths(CacheClient client, TList<String> paths) {
        synchronized (dbLock) {
            try {
                return transactionLocked(() -> invalidateLocked(client.id(), paths));
            } catch (SQLException | IOException e) {
                throw new RuntimeException("CacheReal.compilesInvalidatePaths", e);
            }
        }
    }

    private TList<SourceId> invalidateLocked(String client, TList<String> paths) throws SQLException {
        var affected = new TSet<Long>();
        var affectedOrder = new TList<Long>();
        var pending = new ArrayDeque<Long>();
        for (var path : paths) {
            System.err.println("dirty: " + path);
            var key = sourceKeyLocal(client, path);
            try (var ps = conn.prepareStatement("SELECT id FROM source_ids WHERE spec_key = ?")) {
                ps.setString(1, key);
                try (var rs = ps.executeQuery()) {
                    while (rs.next()) pending.add(rs.getLong(1));
                }
            }
            try (var ps = conn.prepareStatement("SELECT source FROM compile_data WHERE key = ?")) {
                ps.setString(1, key);
                try (var rs = ps.executeQuery()) {
                    while (rs.next()) pending.add(rs.getLong(1));
                }
            }
        }
        while (!pending.isEmpty()) {
            var source = pending.poll();
            if (!affected.add(source)) continue;
            affectedOrder.add(source);
            for (var dependent : longColumn("SELECT source FROM compile_deps WHERE dep_source = ?", source)) {
                pending.add(dependent);
            }
        }
        var states = new TSet<Long>();
        var statesOrder = new TList<Long>();
        var pendingStates = new ArrayDeque<Long>();
        for (var source : affectedOrder) {
            for (var state : longColumn("SELECT compile_config FROM compile_config_sources WHERE source = ?", source)) {
                pendingStates.add(state);
            }
        }
        while (!pendingStates.isEmpty()) {
            var state = pendingStates.poll();
            if (!states.add(state)) continue;
            statesOrder.add(state);
            for (var child : longColumn("SELECT id FROM compile_configs WHERE parent = ?", state)) {
                pendingStates.add(child);
            }
        }
        for (var path : paths) {
            try (var ps = conn.prepareStatement("DELETE FROM local_sources WHERE key = ?")) {
                ps.setString(1, sourceKeyLocal(client, path));
                ps.executeUpdate();
            }
        }
        for (var source : affectedOrder) {
            for (var table : COMPILE_TABLES) deleteWhere(table, "source", source);
        }
        for (var state : statesOrder) {
            for (var table : COMPILE_TABLES) deleteWhere(table, "compile_config", state);
            deleteWhere("compile_configs", "id", state);
        }
        compileMapLock.lock();
        try {
            var dropped = new TList<CompileId>();
            for (var id : compileMem.keySet()) {
                if (affected.contains(id.source().value())
                        || states.contains(id.compileConfig().value())) dropped.add(id);
            }
            for (var id : dropped) {
                compileMem.getOpt(id).optUnwrap().detached = true;
                compileMem.remove(id);
            }
        } finally {
            compileMapLock.unlock();
        }
        var out = new TList<SourceId>();
        for (var source : affectedOrder) out.add(new SourceId(source));
        return out;
    }

    public TList<CompileId> compilesDependencies(CompileId id) {
        synchronized (dbLock) {
            try (var ps = conn.prepareStatement(
                    "SELECT dep_compile_config, dep_source FROM compile_deps WHERE compile_config = ? AND source = ?")) {
                ps.setLong(1, id.compileConfig().value());
                ps.setLong(2, id.source().value());
                return compileIdRows(ps);
            } catch (SQLException e) {
                throw new RuntimeException("CacheReal.compilesDependencies", e);
            }
        }
    }

    public TList<CompileId> compilesUnitsOf(SourceId source) {
        synchronized (dbLock) {
            try (var ps = conn.prepareStatement("SELECT compile_config, source FROM compiles WHERE source = ?")) {
                ps.setLong(1, source.value());
                return compileIdRows(ps);
            } catch (SQLException e) {
                throw new RuntimeException("CacheReal.compilesUnitsOf", e);
            }
        }
    }

    private static TList<CompileId> compileIdRows(PreparedStatement ps) throws SQLException {
        var out = new TList<CompileId>();
        try (var rs = ps.executeQuery()) {
            while (rs.next()) {
                out.add(new CompileId(new CompileConfigId(rs.getLong(1)), new SourceId(rs.getLong(2))));
            }
        }
        return out;
    }

    public Opt<CompileRes> compilesGet(CompileId id) {
        compileMapLock.lock();
        try {
            var slot = compileMem.getOpt(id);
            if (slot.optIsSome() && slot.optUnwrap().value.optIsSome()) return slot.optUnwrap().value;
        } finally {
            compileMapLock.unlock();
        }
        return compilesGetStored(id);
    }

    public Opt<CompileRes> compilesGetStored(CompileId id) {
        synchronized (dbLock) {
            return storedRowLocked(id).optMap(StoredCompile::res);
        }
    }

    private Opt<StoredCompile> storedRowLocked(CompileId id) {
        try (var ps =
                conn.prepareStatement("SELECT result, id FROM compiles WHERE compile_config = ? AND source = ?")) {
            ps.setLong(1, id.compileConfig().value());
            ps.setLong(2, id.source().value());
            try (var rs = ps.executeQuery()) {
                if (!rs.next()) return Opt.none();
                return Opt.some(new StoredCompile(
                        rs.getLong(2), productCodec.compileProductCodecResFromValue(parseJson(rs.getString(1)))));
            }
        } catch (SQLException e) {
            throw new RuntimeException("CacheReal.storedRowLocked", e);
        }
    }

    public SourceId sourcesIdFor(CacheClient client, SourceSpecAbsolute spec) {
        return sourceIdFor(sourceKey(client.id(), spec));
    }

    public Opt<SourceSpecAbsolute> sourcesSpecOf(SourceId id) {
        synchronized (dbLock) {
            try (var ps = conn.prepareStatement("SELECT spec_key FROM source_ids WHERE id = ?")) {
                ps.setLong(1, id.value());
                try (var rs = ps.executeQuery()) {
                    if (!rs.next()) return Opt.none();
                    var key = rs.getString(1);
                    if (!key.startsWith(LOCAL_KEY_PREFIX)) {
                        return Opt.some(SourceSpecAbsolute.sourceSpecAbsoluteParseKey(key));
                    }
                    var colon = key.indexOf(':', LOCAL_KEY_PREFIX.length());
                    if (colon < 0) throw new IllegalArgumentException("local source key without a client: " + key);
                    return Opt.some(new SourceSpecAbsolute.Local(key.substring(colon + 1)));
                }
            } catch (SQLException e) {
                throw new RuntimeException("CacheReal.sourcesSpecOf", e);
            }
        }
    }

    public Result<String, String> sourcesGetText(CacheClient client, SourceSpecAbsolute spec) {
        try (var session = cacheSession(client)) {
            return switch (sourcesGetData(session, ImportRequest.plain(spec))) {
                case Result.Err<SourceData, String> result -> Result.err(result.error());
                case Result.Ok<SourceData, String> result -> {
                    try {
                        yield Result.ok(moduleText(result.value().bytes()));
                    } catch (IOException e) {
                        yield Result.err(
                                "failed to decompress " + spec.sourceSpecAbsoluteSpecKey() + ": " + e.getMessage());
                    }
                }
            };
        }
    }

    private static String logTime(long ms) {
        return DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSXXX")
                .withZone(ZoneId.systemDefault())
                .format(Instant.ofEpochMilli(ms));
    }

    private CompileSlot compileSlot(CacheSession session, CompileId id) {
        compileMapLock.lock();
        try {
            var held = session.compiles.getOpt(id);
            if (held.optIsSome() && !held.optUnwrap().detached) return held.optUnwrap();
            var slot = compileMem.computeIfAbsentT(id, k -> new CompileSlot());
            slot.holders++;
            session.compiles.put(id, slot);
            if (held.optIsSome()) compileSlotRelease(id, held.optUnwrap());
            return slot;
        } finally {
            compileMapLock.unlock();
        }
    }

    private Opt<CompileRes> slotValueLocked(CompileSlot slot, CompileId id) {
        if (slot.value.optIsSome()) return slot.value;
        Opt<StoredCompile> fromDb;
        synchronized (dbLock) {
            fromDb = storedRowLocked(id);
        }
        if (fromDb.optIsSome()) {
            slot.value = Opt.some(fromDb.optUnwrap().res());
            slot.generation = Opt.some(fromDb.optUnwrap().generation());
        }
        return slot.value;
    }

    public Opt<CompileRes> compilesLookup(CacheSession session, CompileId id) {
        var slot = compileSlot(session, id);
        slot.lock.lock();
        try {
            return slotValueLocked(slot, id);
        } finally {
            slot.lock.unlock();
        }
    }

    CompileRes compilesGetOrCompute(
            CacheSession session, CompileId id, SourceSpecAbsolute spec, Supplier<Compiles.CompileProduct> compute) {
        synchronized (dbLock) {
            if (runCompilesNoted.add(id)) {
                try (var ps = conn.prepareStatement(
                        "INSERT OR IGNORE INTO run_compiles (run, compile_config, source) VALUES (?, ?, ?)")) {
                    ps.setLong(1, runId);
                    ps.setLong(2, id.compileConfig().value());
                    ps.setLong(3, id.source().value());
                    ps.executeUpdate();
                } catch (SQLException e) {
                    throw new RuntimeException("CacheReal.compilesGetOrCompute run compile", e);
                }
            }
        }
        var slot = compileSlot(session, id);
        slot.lock.lock();
        try {
            var present = slotValueLocked(slot, id);
            if (present.optIsSome()) return present.optUnwrap();
            var module = spec.sourceSpecAbsoluteSpecKey() + " (compile config "
                    + id.compileConfig().value() + ")";
            System.err.println("compile start " + module);
            var product = compute.get();
            for (var log : product.res().logs()) {
                System.err.println("log " + module + ": " + log.message());
            }
            System.err.println("compile end " + module + " "
                    + logTime(product.res().startMs())
                    + " -> "
                    + logTime(product.res().endMs())
                    + " (" + (product.res().endMs() - product.res().startMs()) + " ms)");
            TMap<ArtifactIdSource, String> artifacts;
            synchronized (this) {
                artifacts = pendingArtifacts.getOpt(id).optUnwrapOr(new TMap<>());
                pendingArtifacts.remove(id);
            }
            StoreOutcome outcome;
            synchronized (dbLock) {
                try {
                    outcome = transactionLocked(() -> {
                        var stored = storedRowLocked(id);
                        if (stored.optIsSome()) return new StoreOutcome.Meanwhile(stored.optUnwrap());
                        var changed = new TList<String>();
                        try (var ps = conn.prepareStatement(
                                "SELECT id FROM compiles WHERE compile_config = ? AND source = ?")) {
                            for (var depId : product.deps()) {
                                Opt<Long> held;
                                compileMapLock.lock();
                                try {
                                    var depSlot = session.compiles.getOpt(depId);
                                    held = depSlot.optIsSome() ? depSlot.optUnwrap().generation : Opt.none();
                                } finally {
                                    compileMapLock.unlock();
                                }
                                ps.setLong(1, depId.compileConfig().value());
                                ps.setLong(2, depId.source().value());
                                Opt<Long> current;
                                try (var rs = ps.executeQuery()) {
                                    current = rs.next() ? Opt.some(rs.getLong(1)) : Opt.none();
                                }
                                if (!held.equals(current)) {
                                    changed.add(sourcesSpecOf(depId.source())
                                                    .optUnwrap()
                                                    .sourceSpecAbsoluteSpecKey() + " (compile config "
                                            + depId.compileConfig().value() + ")");
                                }
                            }
                        }
                        if (!changed.isEmpty()) return new StoreOutcome.ViewStale(changed);
                        Opt<Long> generation = Opt.none();
                        try (var ps = conn.prepareStatement(
                                "INSERT OR REPLACE INTO artifacts (compile_config, source, idx, body) VALUES (?, ?, ?, ?)")) {
                            for (var e : artifacts.entrySet()) {
                                var aid = e.getKey();
                                ps.setLong(1, aid.compileId().compileConfig().value());
                                ps.setLong(2, aid.compileId().source().value());
                                ps.setLong(3, aid.index());
                                ps.setString(4, e.getValue());
                                ps.addBatch();
                            }
                            ps.executeBatch();
                        }
                        switch (product.res().result()) {
                            case CompileResResult.Err compileResResult -> {}
                            case CompileResResult.Ok compileResResult -> {
                                try (var ps = conn.prepareStatement(
                                        "INSERT OR REPLACE INTO compiles"
                                                + " (compile_config, source, result) VALUES (?, ?, ?)",
                                        Statement.RETURN_GENERATED_KEYS)) {
                                    ps.setLong(1, id.compileConfig().value());
                                    ps.setLong(2, id.source().value());
                                    ps.setString(
                                            3,
                                            JsonValues.serialize(
                                                    productCodec.compileProductCodecResToValue(product.res())));
                                    ps.executeUpdate();
                                    try (var rs = ps.getGeneratedKeys()) {
                                        if (!rs.next())
                                            throw new IllegalStateException("compile row insert returned no key");
                                        generation = Opt.some(rs.getLong(1));
                                    }
                                }
                            }
                        }
                        for (var table : new String[] {
                            "compile_deps", "compile_data", "compile_binds", "compile_traces", "compile_fetches"
                        }) {
                            try (var ps = conn.prepareStatement(
                                    "DELETE FROM " + table + " WHERE compile_config = ? AND source = ?")) {
                                ps.setLong(1, id.compileConfig().value());
                                ps.setLong(2, id.source().value());
                                ps.executeUpdate();
                            }
                        }
                        try (var ps = conn.prepareStatement("INSERT OR REPLACE INTO compile_data"
                                + " (compile_config, source, key) VALUES (?, ?, ?)")) {
                            for (var data : product.localData()) {
                                ps.setLong(1, id.compileConfig().value());
                                ps.setLong(2, id.source().value());
                                ps.setString(3, sourceKeyLocal(session.client.id(), data.path()));
                                ps.addBatch();
                            }
                            ps.executeBatch();
                        }
                        try (var ps = conn.prepareStatement(
                                "INSERT OR REPLACE INTO local_sources (key, mtime) VALUES (?, ?)")) {
                            var locals = new TList<Compiles.LocalMeta>();
                            if (product.local().optIsSome())
                                locals.add(product.local().optUnwrap());
                            locals.addAll(product.localData());
                            for (var local : locals) {
                                ps.setString(1, sourceKeyLocal(session.client.id(), local.path()));
                                ps.setLong(2, local.timestampMs());
                                ps.addBatch();
                            }
                            ps.executeBatch();
                        }
                        try (var ps = conn.prepareStatement("INSERT OR IGNORE INTO compile_deps"
                                + " (compile_config, source, dep_compile_config, dep_source) VALUES (?, ?, ?, ?)")) {
                            for (var depId : product.deps()) {
                                ps.setLong(1, id.compileConfig().value());
                                ps.setLong(2, id.source().value());
                                ps.setLong(3, depId.compileConfig().value());
                                ps.setLong(4, depId.source().value());
                                ps.addBatch();
                            }
                            ps.executeBatch();
                        }
                        try (var ps = conn.prepareStatement("INSERT OR IGNORE INTO compile_fetches"
                                + " (compile_config, source, origin_key) VALUES (?, ?, ?)")) {
                            for (var origin : product.fetches()) {
                                ps.setLong(1, id.compileConfig().value());
                                ps.setLong(2, id.source().value());
                                ps.setString(3, origin.remoteOriginKey());
                                ps.addBatch();
                            }
                            ps.executeBatch();
                        }
                        try (var ps = conn.prepareStatement(
                                "INSERT INTO compile_traces (compile_config, source, body) VALUES (?, ?, ?)")) {
                            ps.setLong(1, id.compileConfig().value());
                            ps.setLong(2, id.source().value());
                            ps.setString(3, JsonValues.serialize(traceCodec.compileTraceCodecToValue(product.trace())));
                            ps.executeUpdate();
                        }
                        try (var ps = conn.prepareStatement(
                                "INSERT INTO compile_binds (compile_config, source, binds, statements, functions, bodies,"
                                        + " interface_methods, root_calls, calls, interrupted)"
                                        + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
                            var sites = product.sites();
                            ps.setLong(1, id.compileConfig().value());
                            ps.setLong(2, id.source().value());
                            ps.setString(
                                    3,
                                    JsonValues.serialize(
                                            productCodec.compileProductCodecBindsToValue(product.binds())));
                            ps.setString(
                                    4,
                                    JsonValues.serialize(
                                            productCodec.compileProductCodecSitesToValue(sites.statements())));
                            ps.setString(
                                    5,
                                    JsonValues.serialize(
                                            productCodec.compileProductCodecSitesToValue(sites.functions())));
                            ps.setString(
                                    6,
                                    JsonValues.serialize(productCodec.compileProductCodecSitesToValue(sites.bodies())));
                            ps.setString(
                                    7,
                                    JsonValues.serialize(
                                            productCodec.compileProductCodecSitesToValue(sites.interfaceMethods())));
                            ps.setString(
                                    8,
                                    JsonValues.serialize(
                                            productCodec.compileProductCodecSitesToValue(sites.rootCalls())));
                            ps.setString(
                                    9,
                                    JsonValues.serialize(productCodec.compileProductCodecCallsToValue(sites.calls())));
                            ps.setString(
                                    10,
                                    JsonValues.serialize(
                                            productCodec.compileProductCodecSitesToValue(sites.interrupted())));
                            ps.executeUpdate();
                        }
                        return new StoreOutcome.Written(generation);
                    });
                } catch (SQLException | IOException e) {
                    throw new RuntimeException("CacheReal.flush", e);
                }
            }
            switch (outcome) {
                case StoreOutcome.Meanwhile storeOutcome -> {
                    slot.value = Opt.some(storeOutcome.stored().res());
                    slot.generation = Opt.some(storeOutcome.stored().generation());
                    return storeOutcome.stored().res();
                }
                case StoreOutcome.ViewStale storeOutcome -> {
                    System.err.println("compile not stored " + module + ": imports re-recorded by another process: "
                            + String.join(", ", storeOutcome.changed()));
                    synchronized (this) {
                        slot.artifacts.putAll(artifacts);
                    }
                    slot.value = Opt.some(product.res());
                    slot.deps = product.deps();
                    return slot.value.optUnwrap();
                }
                case StoreOutcome.Written storeOutcome -> {
                    synchronized (this) {
                        slot.artifacts.putAll(artifacts);
                    }
                    slot.value = Opt.some(product.res());
                    slot.deps = product.deps();
                    slot.generation = storeOutcome.generation();
                    return slot.value.optUnwrap();
                }
            }
        } finally {
            slot.lock.unlock();
        }
    }

    TList<ExprErr> compilesErrors(CacheSession session, CompileId root) {
        var out = new TList<ExprErr>();
        var visited = new HashSet<CompileId>();
        var pending = new ArrayDeque<CompileId>();
        pending.add(root);
        while (!pending.isEmpty()) {
            var id = pending.poll();
            if (!visited.add(id)) continue;
            CompileSlot slot;
            compileMapLock.lock();
            try {
                var found = session.compiles.getOpt(id);
                if (found.optIsNone()) continue;
                slot = found.optUnwrap();
            } finally {
                compileMapLock.unlock();
            }
            slot.lock.lock();
            try {
                if (slot.value.optIsNone()) continue;
                switch (slot.value.optUnwrap().result()) {
                    case CompileResResult.Err compileResResult -> {
                        out.addAll(compileResResult.errors());
                        for (var dep : slot.deps) pending.add(dep);
                    }
                    case CompileResResult.Ok compileResResult -> {}
                }
            } finally {
                slot.lock.unlock();
            }
        }
        return out;
    }

    @Override
    public void close() {
        sourceMapLock.lock();
        try {
            remoteBundlesClose();
        } finally {
            sourceMapLock.unlock();
        }
        synchronized (dbLock) {
            try {
                for (var table : IList.of("run_compiles", "run_fetches")) deleteWhere(table, "run", runId);
                deleteWhere("runs", "id", runId);
                conn.close();
                var held = new TList<String>();
                held.addAll(universeLocks.keySet());
                for (var universe : held) universeLockRelease(universe);
                runLockChannel.close();
                Files.delete(runLockFile);
            } catch (SQLException | IOException e) {
                throw new RuntimeException("CacheReal.close", e);
            }
        }
    }

    private static JsonValue parseJson(String s) {
        try {
            return JsonValues.parse(s);
        } catch (IOException e) {
            throw new RuntimeException("CacheReal.parseJson", e);
        }
    }
}
