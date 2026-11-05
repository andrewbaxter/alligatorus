package compilerxyz.main.eval.dynamic;

import compilerxyz.main.eval.DefinitionSetClassLoader;
import compilerxyz.main.langhelp.GlobalContext;
import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import java.util.HashMap;
import java.util.Map;

@BuiltinFull(uniqueId = 6535L, lift = false)
public final class CompileImportContextDynamic {
    private final GlobalContext gx;

    Opt<DefinitionSetClassLoader> classLoader = Opt.none();

    final Map<String, Class<?>> compositeCache = new HashMap<>();

    public CompileImportContextDynamic(GlobalContext gx) {
        this.gx = gx;
    }

    DefinitionSetClassLoader classLoaderOrCreate(TList<DefinitionSetClassLoader> dependencies) {
        if (classLoader.optIsNone()) {
            classLoader = Opt.some(
                    new DefinitionSetClassLoader(gx, DefinitionSetClassLoader.class.getClassLoader(), dependencies));
        }
        return classLoader.optUnwrap();
    }
}
