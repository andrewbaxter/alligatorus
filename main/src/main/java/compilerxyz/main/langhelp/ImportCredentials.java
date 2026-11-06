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
            case SourceSpecAbsolute.Local l ->
                switch (scope) {
                    case Scope.AllLocal a -> Opt.none();
                    case Scope.Paths p -> {
                        var path = Path.of(l.path()).normalize();
                        for (var allowed : p.paths()) {
                            if (path.startsWith(Path.of(allowed).normalize())) yield Opt.none();
                        }
                        yield Opt.some("import credentials are not available to " + l.path() + " (allowed paths: "
                                + p.paths() + ")");
                    }
                };
            case SourceSpecAbsolute.Remote r ->
                Opt.some(
                        "import credentials are only available to local modules, not " + r.sourceSpecAbsoluteSpecKey());
            case SourceSpecAbsolute.Virtual v ->
                Opt.some(
                        "import credentials are only available to local modules, not " + v.sourceSpecAbsoluteSpecKey());
        };
    }
}
