package compilerxyz.main.langhelp.cluster;

import compilerxyz.main.cluster.CompileIdData;
import compilerxyz.main.cluster.CredentialsData;
import compilerxyz.main.cluster.CredentialsScope;
import compilerxyz.main.cluster.CredentialsScopeLocal;
import compilerxyz.main.cluster.CredentialsScopePaths;
import compilerxyz.main.cluster.CredentialsScopePathsData;
import compilerxyz.main.cluster.LocalMetaData;
import compilerxyz.main.eval.CompileConfigId;
import compilerxyz.main.eval.CompileId;
import compilerxyz.main.eval.SourceId;
import compilerxyz.main.langhelp.Compiles;
import compilerxyz.main.langhelp.ImportCredentials;
import compilerxyz.prelude.util.IList;
import compilerxyz.prelude.util.IOrderedMap;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

public final class ClusterCodec {
    private ClusterCodec() {}

    public static CompileIdData compileIdOut(CompileId id) {
        return new CompileIdData(id.compileConfig().value(), id.source().value());
    }

    public static CompileId compileIdIn(CompileIdData data) {
        return new CompileId(new CompileConfigId(data.compileConfig()), new SourceId(data.source()));
    }

    public static LocalMetaData localMetaOut(Compiles.LocalMeta meta) {
        return new LocalMetaData(meta.path(), meta.timestampMs());
    }

    public static Compiles.LocalMeta localMetaIn(LocalMetaData data) {
        return new Compiles.LocalMeta(data.path(), data.timestampMs());
    }

    public static Map<String, String> headersOut(TOrderedMap<String, String> headers) {
        var out = new LinkedHashMap<String, String>();
        for (var entry : headers.entrySet()) out.put(entry.getKey(), entry.getValue());
        return out;
    }

    public static TOrderedMap<String, String> headersIn(Map<String, String> headers) {
        var out = new TOrderedMap<String, String>();
        for (var entry : headers.entrySet()) out.put(entry.getKey(), entry.getValue());
        return out;
    }

    public static CredentialsData credentialsOut(ImportCredentials credentials) {
        CredentialsScope scope = switch (credentials.scope()) {
            case ImportCredentials.Scope.AllLocal scopeVariant -> new CredentialsScopeLocal();
            case ImportCredentials.Scope.Paths scopeVariant -> {
                var paths = new ArrayList<String>();
                for (var path : scopeVariant.paths()) paths.add(path);
                yield new CredentialsScopePaths(new CredentialsScopePathsData(paths));
            }
        };
        var values = new LinkedHashMap<String, String>();
        for (var entry : credentials.values().entrySet()) values.put(entry.getKey(), entry.getValue());
        return new CredentialsData(scope, values);
    }

    public static ImportCredentials credentialsIn(CredentialsData data) {
        ImportCredentials.Scope scope = switch (data.scope()) {
            case CredentialsScopeLocal scopeVariant -> new ImportCredentials.Scope.AllLocal();
            case CredentialsScopePaths scopeVariant -> {
                var paths = new TList<String>();
                for (var path : scopeVariant.value().paths()) paths.add(path);
                yield new ImportCredentials.Scope.Paths(IList.from(paths));
            }
        };
        var values = new TOrderedMap<String, String>();
        for (var entry : data.values().entrySet()) values.put(entry.getKey(), entry.getValue());
        return new ImportCredentials(IOrderedMap.from(values), scope);
    }
}
