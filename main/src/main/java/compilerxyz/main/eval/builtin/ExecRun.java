package compilerxyz.main.eval.builtin;

import compilerxyz.main.eval.dynamic.DynPanic;
import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

@BuiltinFull(uniqueId = 6468L, lift = false)
public final class ExecRun {
    private final Path fs;
    private final Path stdoutFile;
    private final Path stderrFile;
    private final Process process;
    private final String command;
    private final int[] successCodes;

    ExecRun(Path fs, Path stdoutFile, Path stderrFile, Process process, String command, int[] successCodes) {
        this.fs = fs;
        this.stdoutFile = stdoutFile;
        this.stderrFile = stderrFile;
        this.process = process;
        this.command = command;
        this.successCodes = successCodes;
    }

    private int await() {
        int code;
        try {
            code = process.waitFor();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new DynPanic("exec: interrupted while waiting for process");
        }
        for (var ok : successCodes) {
            if (ok == code) return code;
        }
        throw new DynPanic("exec: " + command + " exited with code " + code + ":\n" + readUtf8(stderrFile));
    }

    private static String readUtf8(Path file) {
        try {
            return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new DynPanic("exec: cannot read process output: " + e.getMessage());
        }
    }

    public int exitCode() {
        return await();
    }

    public String stdout() {
        await();
        return readUtf8(stdoutFile);
    }

    public String stderr() {
        await();
        return readUtf8(stderrFile);
    }

    public DirHandle dir() {
        await();
        var files = new TOrderedMap<String, byte[]>();
        var directories = new TList<String>();
        try (var entries = Files.walk(fs)) {
            for (var entry : entries.sorted().toList()) {
                if (entry.equals(fs)) continue;
                var relative = fs.relativize(entry).toString();
                if (Files.isRegularFile(entry)) {
                    files.put(relative, Files.readAllBytes(entry));
                } else if (Files.isDirectory(entry)) {
                    directories.add(relative);
                }
            }
        } catch (IOException e) {
            throw new DynPanic("exec: cannot read the sandbox directory: " + e.getMessage());
        }
        return new DirHandle(files, directories);
    }
}
