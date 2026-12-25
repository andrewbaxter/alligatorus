package compilerxyz.main.langhelp;

import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;

public interface LocalFiles {
    Result<LocalFileStat, String> localFilesStat(String path);

    TList<Result<LocalFileStat, String>> localFilesStatAll(TList<String> paths);

    Result<LocalFileRead, String> localFilesRead(String path);

    sealed interface LocalFileStat {
        record Absent() implements LocalFileStat {}

        record Directory(long mtimeMs) implements LocalFileStat {}

        record File(long mtimeMs) implements LocalFileStat {}
    }

    record LocalFileRead(byte[] bytes, long mtimeMs) {}
}
