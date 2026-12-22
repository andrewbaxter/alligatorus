package compilerxyz.main.langhelp.tools;

import compilerxyz.main.safejson.JsonValue;
import compilerxyz.prelude.util.TList;

public record ToolResult(TList<ToolEdit> edits, JsonValue report) {}
