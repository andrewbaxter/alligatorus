package compilerxyz.main.langhelp.tools;

import compilerxyz.main.langhelp.CacheView;
import compilerxyz.main.safejson.JsonValueObject;
import compilerxyz.prelude.util.Result;

public interface Tool {
    String toolName();

    String toolDescription();

    String toolArgsSchemaJson();

    Result<ToolResult, String> toolRun(CacheView cache, JsonValueObject args);
}
