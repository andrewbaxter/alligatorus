package compilerxyz.main.langhelp;

import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.IList;
import compilerxyz.prelude.util.IOrderedMap;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TOrderedMap;
import java.nio.file.Path;

public record ImportCredentials(IOrderedMap<String, String> values, Scope scope) {
    public sealed interface Scope {
        record AllLocal() implements Scope {}

        record Paths(IList<String> paths) implements Scope {}
    }

    public static ImportCredentials none() {
        return new ImportCredentials(IOrderedMap.from(new TOrderedMap<>()), new Scope.Paths(IList.of()));
    }

    public Opt<String> importCredentialsRefused(SourceSpecAbsolute module) {
        return switch (module) {
            case SourceSpecAbsolute.Local sourceSpecAbsolute ->
                switch (scope) {
                    case Scope.AllLocal scopeVariant -> Opt.none();
                    case Scope.Paths scopeVariant -> {
                        var path = Path.of(sourceSpecAbsolute.path()).normalize();
                        for (var allowed : scopeVariant.paths()) {
                            if (path.startsWith(Path.of(allowed).normalize())) yield Opt.none();
                        }
                        yield Opt.some("import credentials are not available to " + sourceSpecAbsolute.path()
                                + " (allowed paths: " + scopeVariant.paths() + ")");
                    }
                };
            case SourceSpecAbsolute.Remote sourceSpecAbsolute ->
                Opt.some("import credentials are only available to local modules, not "
                        + sourceSpecAbsolute.sourceSpecAbsoluteSpecKey());
            case SourceSpecAbsolute.Virtual sourceSpecAbsolute ->
                Opt.some("import credentials are only available to local modules, not "
                        + sourceSpecAbsolute.sourceSpecAbsoluteSpecKey());
        };
    }
}
