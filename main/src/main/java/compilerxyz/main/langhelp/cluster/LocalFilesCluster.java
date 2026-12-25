package compilerxyz.main.langhelp.cluster;

import compilerxyz.main.cluster.FileReadFailed;
import compilerxyz.main.cluster.FileReadOk;
import compilerxyz.main.cluster.FileStatAbsent;
import compilerxyz.main.cluster.FileStatDirectory;
import compilerxyz.main.cluster.FileStatFailed;
import compilerxyz.main.cluster.FileStatFile;
import compilerxyz.main.cluster.RequestFileRead;
import compilerxyz.main.cluster.RequestFileReadData;
import compilerxyz.main.cluster.RequestFileStat;
import compilerxyz.main.cluster.RequestFileStatData;
import compilerxyz.main.cluster.ResponseFileRead;
import compilerxyz.main.cluster.ResponseFileStats;
import compilerxyz.main.langhelp.LocalFiles;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import java.util.ArrayList;
import java.util.Base64;

public final class LocalFilesCluster implements LocalFiles {
    private final ClusterConn client;

    public LocalFilesCluster(ClusterConn client) {
        this.client = client;
    }

    @Override
    public Result<LocalFileStat, String> localFilesStat(String path) {
        return localFilesStatAll(TList.of(path)).get(0);
    }

    @Override
    public TList<Result<LocalFileStat, String>> localFilesStatAll(TList<String> paths) {
        var list = new ArrayList<String>(paths.size());
        for (var path : paths) list.add(path);
        var out = new TList<Result<LocalFileStat, String>>(paths.size());
        try {
            var response = client.connRequest(new RequestFileStat(new RequestFileStatData(list)));
            switch (response) {
                case ResponseFileStats responseVariant -> {
                    var stats = responseVariant.value().stats();
                    if (stats.size() != paths.size()) {
                        return allFailed(
                                paths.size(),
                                "the client answered file_stat for " + stats.size() + " paths, not " + paths.size());
                    }
                    for (var stat : stats) {
                        out.add(
                                switch (stat) {
                                    case FileStatAbsent statVariant -> Result.ok(new LocalFileStat.Absent());
                                    case FileStatDirectory statVariant ->
                                        Result.ok(new LocalFileStat.Directory(
                                                statVariant.value().mtimeMs()));
                                    case FileStatFile statVariant ->
                                        Result.ok(new LocalFileStat.File(
                                                statVariant.value().mtimeMs()));
                                    case FileStatFailed statVariant ->
                                        Result.err(statVariant.value().message());
                                });
                    }
                }
                default -> {
                    return allFailed(paths.size(), "the client answered file_stat with " + response);
                }
            }
        } catch (ClusterDisconnected e) {
            return allFailed(paths.size(), "the client disconnected: " + e.getMessage());
        }
        return out;
    }

    private static TList<Result<LocalFileStat, String>> allFailed(int count, String message) {
        var out = new TList<Result<LocalFileStat, String>>(count);
        for (int i = 0; i < count; i++) out.add(Result.err(message));
        return out;
    }

    @Override
    public Result<LocalFileRead, String> localFilesRead(String path) {
        try {
            var response = client.connRequest(new RequestFileRead(new RequestFileReadData(path)));
            return switch (response) {
                case ResponseFileRead responseVariant ->
                    switch (responseVariant.value()) {
                        case FileReadOk read ->
                            Result.ok(new LocalFileRead(
                                    Base64.getDecoder().decode(read.value().bytes()),
                                    read.value().mtimeMs()));
                        case FileReadFailed read -> Result.err(read.value().message());
                    };
                default -> Result.err("the client answered file_read with " + response);
            };
        } catch (ClusterDisconnected e) {
            return Result.err("the client disconnected: " + e.getMessage());
        }
    }
}
