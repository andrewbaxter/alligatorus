package compilerxyz.main.langhelp.cache;

import compilerxyz.main.langhelp.LocalFiles;
import compilerxyz.main.langhelp.LocalFilesDisk;

public record CacheClient(String id, LocalFiles files) {
    public static final String ID_LOCAL = "local";

    public static CacheClient local() {
        return new CacheClient(ID_LOCAL, LocalFilesDisk.INSTANCE);
    }
}
