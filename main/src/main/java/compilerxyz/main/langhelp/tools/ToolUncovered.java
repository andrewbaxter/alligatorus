package compilerxyz.main.langhelp.tools;

import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Opt;

public record ToolUncovered(SourceSpecAbsolute source, Opt<Long> expr, String reason) {}
