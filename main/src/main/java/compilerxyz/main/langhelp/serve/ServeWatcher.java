package compilerxyz.main.langhelp.serve;

import compilerxyz.main.langhelp.cache.CacheReal;
import compilerxyz.prelude.util.TList;
import java.io.IOException;
import java.nio.file.ClosedWatchServiceException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.util.LinkedHashMap;
import java.util.stream.Stream;

public final class ServeWatcher implements AutoCloseable {
    private static final long DEBOUNCE_MS = 100;

    public sealed interface Change {
        record Changed(Path path) implements Change {}

        record Deleted(Path path) implements Change {}

        record Overflow() implements Change {}
    }

    private final WatchService service;
    private final Object pendingLock = new Object();
    private final LinkedHashMap<Path, Long> pending = new LinkedHashMap<>();
    private boolean overflowed = false;

    private final Thread thread;

    public ServeWatcher(Path root) {
        try {
            service = root.getFileSystem().newWatchService();
            registerTree(root);
        } catch (IOException e) {
            throw new RuntimeException("ServeWatcher: cannot watch " + root, e);
        }
        thread = new Thread(
                () -> {
                    while (true) {
                        WatchKey key;
                        try {
                            key = service.take();
                        } catch (InterruptedException | ClosedWatchServiceException e) {
                            return;
                        }
                        var dir = (Path) key.watchable();
                        for (var event : key.pollEvents()) {
                            if (event.kind().name().equals(StandardWatchEventKinds.OVERFLOW.name())) {
                                synchronized (pendingLock) {
                                    overflowed = true;
                                    pendingLock.notifyAll();
                                }
                                continue;
                            }
                            var path = dir.resolve((Path) event.context());
                            if (event.kind().name().equals(StandardWatchEventKinds.ENTRY_CREATE.name())
                                    && Files.isDirectory(path)) {
                                try {
                                    registerTree(path);
                                } catch (IOException e) {
                                    throw new RuntimeException("ServeWatcher: cannot watch " + path, e);
                                }
                                try (Stream<Path> walk = Files.walk(path)) {
                                    for (var file : (Iterable<Path>) walk.filter(Files::isRegularFile)::iterator) {
                                        if (CacheReal.isModulePath(file.toString())) touch(file);
                                    }
                                } catch (IOException e) {
                                    throw new RuntimeException("ServeWatcher: cannot list " + path, e);
                                }
                                continue;
                            }
                            if (CacheReal.isModulePath(path.toString())) touch(path);
                        }
                        key.reset();
                    }
                },
                "serve-watcher");
        thread.setDaemon(true);
        thread.start();
    }

    private void registerTree(Path dir) throws IOException {
        try (Stream<Path> walk = Files.walk(dir)) {
            for (var d : (Iterable<Path>) walk.filter(Files::isDirectory)::iterator) {
                d.register(
                        service,
                        StandardWatchEventKinds.ENTRY_CREATE,
                        StandardWatchEventKinds.ENTRY_MODIFY,
                        StandardWatchEventKinds.ENTRY_DELETE);
            }
        }
    }

    private void touch(Path path) {
        synchronized (pendingLock) {
            pending.put(path, System.currentTimeMillis());
            pendingLock.notifyAll();
        }
    }

    private TList<Change> changesDue(long now, boolean all) {
        var out = new TList<Change>();
        if (overflowed) {
            overflowed = false;
            pending.clear();
            out.add(new Change.Overflow());
        }
        var it = pending.entrySet().iterator();
        while (it.hasNext()) {
            var e = it.next();
            if (!all && e.getValue() + DEBOUNCE_MS > now) continue;
            out.add(Files.isRegularFile(e.getKey()) ? new Change.Changed(e.getKey()) : new Change.Deleted(e.getKey()));
            it.remove();
        }
        return out;
    }

    public TList<Change> watcherDrain() {
        synchronized (pendingLock) {
            while (true) {
                var now = System.currentTimeMillis();
                var out = changesDue(now, false);
                if (!out.isEmpty()) return out;
                long soonest = Long.MAX_VALUE;
                for (var stamp : pending.values()) soonest = Math.min(soonest, stamp + DEBOUNCE_MS);
                try {
                    if (soonest == Long.MAX_VALUE) {
                        pendingLock.wait();
                    } else {
                        pendingLock.wait(Math.max(1, soonest - now));
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return out;
                }
            }
        }
    }

    public TList<Change> watcherFlush() {
        synchronized (pendingLock) {
            return changesDue(System.currentTimeMillis(), true);
        }
    }

    @Override
    public void close() {
        try {
            service.close();
        } catch (IOException e) {
            throw new RuntimeException("ServeWatcher.close", e);
        }
        thread.interrupt();
    }
}
