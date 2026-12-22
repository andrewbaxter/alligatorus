package compilerxyz.main.langhelp.tools;

import compilerxyz.main.safejson.JsonValue;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Opt;

public record ToolEdit(SourceSpecAbsolute source, Opt<Long> expr, String path, JsonValue value) {
    public record Container(Opt<Long> expr, String path, int index) {
        public ToolEdit splice(SourceSpecAbsolute source, int remove, JsonValue elements) {
            return new ToolEdit(source, expr, path + "[" + index + ":" + (index + remove) + "]", elements);
        }
    }
}
