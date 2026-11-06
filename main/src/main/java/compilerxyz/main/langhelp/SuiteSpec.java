package compilerxyz.main.langhelp;

import compilerxyz.prelude.util.IList;
import compilerxyz.prelude.util.IOrderedMap;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import java.nio.file.Path;

public record SuiteSpec(Path file, Path module, SuiteMode mode, IList<String> exclusive, long timeoutMs) {
    public sealed interface SuiteMode {
        record Build(IOrderedMap<String, TList<String>> files, Opt<String> log, IList<String> check)
                implements SuiteMode {}

        record BuildFail() implements SuiteMode {}

        record Run(String stdin, String stdout, long status) implements SuiteMode {}
    }
}
