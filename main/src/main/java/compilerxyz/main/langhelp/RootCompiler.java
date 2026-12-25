package compilerxyz.main.langhelp;

import compilerxyz.main.artifact.Artifacts;
import compilerxyz.main.eval.SourceId;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;

public interface RootCompiler extends AutoCloseable {
    Result<Compile.CompileResult, TList<MainError>> rootCompilerCompile(String path);

    Artifacts rootCompilerArtifacts();

    Opt<SourceSpecAbsolute> rootCompilerSourceName(SourceId id);

    void rootCompilerUniverseBegin(String universe);

    void rootCompilerUniverseComplete();

    CacheView rootCompilerView();

    @Override
    void close();
}
