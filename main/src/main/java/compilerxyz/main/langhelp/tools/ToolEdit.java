package compilerxyz.main.langhelp.tools;

import compilerxyz.main.safejson.JsonValue;
import compilerxyz.main.syntax.SourceSpecAbsolute;

public record ToolEdit(SourceSpecAbsolute source, long expr, String path, JsonValue value) {}
