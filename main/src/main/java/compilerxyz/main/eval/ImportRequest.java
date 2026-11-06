package compilerxyz.main.eval;

import compilerxyz.main.syntax.RemoteOrigin;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.annotations.BuiltinPath;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TOrderedMap;

@BuiltinFull(uniqueId = 6560L)
@BuiltinPath("types.import_request")
public record ImportRequest(SourceSpecAbsolute spec, TOrderedMap<String, String> headers) {
    public static ImportRequest plain(SourceSpecAbsolute spec) {
        return new ImportRequest(spec, new TOrderedMap<>());
    }

    public static Opt<String> headersRejected(ImportRequest request) {
        if (request.headers().isEmpty()) return Opt.none();
        var http =
                switch (request.spec()) {
                    case SourceSpecAbsolute.Remote r ->
                        switch (r.origin()) {
                            case RemoteOrigin.Http h -> true;
                            case RemoteOrigin.Git g -> false;
                        };
                    case SourceSpecAbsolute.Local l -> false;
                    case SourceSpecAbsolute.Virtual v -> false;
                };
        if (http) return Opt.none();
        return Opt.some("import headers are only supported for http sources: "
                + request.spec().sourceSpecAbsoluteSpecKey());
    }
}
