package compilerxyz.main.langhelp;

import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class LocalFilesDisk implements LocalFiles {
    public static final LocalFilesDisk INSTANCE = new LocalFilesDisk();

    private LocalFilesDisk() {}

    @Override
    public Result<LocalFileStat, String> localFilesStat(String path) {
        var file = Path.of(path);
        if (!Files.exists(file)) return Result.ok(new LocalFileStat.Absent());
        long mtime;
        try {
            mtime = Files.getLastModifiedTime(file).toMillis();
        } catch (IOException e) {
            return Result.err("failed to stat " + path + ": " + e.getMessage());
        }
        if (Files.isDirectory(file)) return Result.ok(new LocalFileStat.Directory(mtime));
        if (!Files.isRegularFile(file)) return Result.err("not a regular file: " + path);
        return Result.ok(new LocalFileStat.File(mtime));
    }

    @Override
    public TList<Result<LocalFileStat, String>> localFilesStatAll(TList<String> paths) {
        var out = new TList<Result<LocalFileStat, String>>(paths.size());
        for (var path : paths) out.add(localFilesStat(path));
        return out;
    }

    @Override
    public Result<LocalFileRead, String> localFilesRead(String path) {
        var file = Path.of(path);
        try {
            var bytes = Files.readAllBytes(file);
            var mtime = Files.getLastModifiedTime(file).toMillis();
            return Result.ok(new LocalFileRead(bytes, mtime));
        } catch (IOException e) {
            return Result.err("failed to read " + path + ": " + e.getMessage());
        }
    }
}
