package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;

import compilerxyz.main.langhelp.tools.ToolApply;
import compilerxyz.main.langhelp.tools.ToolEdit;
import compilerxyz.main.safejson.JsonValues;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public final class T0310ToolApplyTest {

    private static String str(long id, String value) {
        return "{\"id\":" + id + ",\"variant\":{\"literal\":{\"str\":\"" + value + "\"}}}";
    }

    @Test
    public void test00000SetsSplicesAndAssignsIds(@TempDir Path tmp) throws IOException {
        var module = tmp.resolve("m.at");
        Files.writeString(module, "{\"v1\":[" + str(1, "a") + "," + str(2, "b") + "]}");
        var source = new SourceSpecAbsolute.Local(module.toString());
        var edits = TList.of(
                new ToolEdit(source, Opt.some(2L), ".variant.literal.str", JsonValues.parse("\"c\"")),
                new ToolEdit(
                        source, Opt.none(), ".v1[1:1]", JsonValues.parse("[" + str(-1, "x") + "," + str(1, "y") + "]")),
                new ToolEdit(source, Opt.some(1L), "", JsonValues.parse(str(1, "z"))));
        var applied = ToolApply.apply(edits);
        assertEquals(
                TList.of(module.toString()).toString(),
                switch (applied) {
                    case Result.Ok<TList<String>, String> result ->
                        result.value().toString();
                    case Result.Err<TList<String>, String> result -> result.error();
                });
        assertEquals(
                "{\"v1\":[" + str(1, "z") + "," + str(3, "x") + "," + str(4, "y") + "," + str(2, "c") + "]}",
                Files.readString(module));
    }

    @Test
    public void test00001MissingIdFails(@TempDir Path tmp) throws IOException {
        var module = tmp.resolve("m.at");
        Files.writeString(module, "{\"v1\":[" + str(1, "a") + "]}");
        var applied = ToolApply.apply(TList.of(new ToolEdit(
                new SourceSpecAbsolute.Local(module.toString()), Opt.some(9L), "", JsonValues.parse(str(9, "b")))));
        assertEquals(
                module + " has no expression with id 9",
                switch (applied) {
                    case Result.Ok<TList<String>, String> result -> "edited " + result.value();
                    case Result.Err<TList<String>, String> result -> result.error();
                });
        assertEquals("{\"v1\":[" + str(1, "a") + "]}", Files.readString(module));
    }
}
