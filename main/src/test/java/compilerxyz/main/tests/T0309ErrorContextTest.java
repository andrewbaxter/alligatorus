package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;

import compilerxyz.main.langhelp.tools.ToolModule;
import compilerxyz.main.syntax.ExprId;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceLiteral;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import org.junit.jupiter.api.Test;

public final class T0309ErrorContextTest {

    private static SourceExpr expr(long id, SourceExpr.Variant variant) {
        return new SourceExpr(new ExprId(id), variant);
    }

    private static String text(Result<TList<String>, String> context) {
        return switch (context) {
            case Result.Ok<TList<String>, String> result -> String.join("\n", result.value());
            case Result.Err<TList<String>, String> result -> "error: " + result.error();
        };
    }

    private static SourceExpr str(long id, String value) {
        return expr(id, new SourceExpr.Literal(new SourceLiteral.Str(value)));
    }

    @Test
    public void test00000NamesBindingsFieldsAndEntries() {
        var func = expr(7, new SourceExpr.Field(expr(8, new SourceExpr.ScopeUse(str(9, "java"))), str(10, "cast")));
        var labeled = expr(13, new SourceExpr.Labeled("out", str(14, "y")));
        var arg = expr(11, new SourceExpr.Record(TList.of(new SourceExpr.RecordEntry(str(12, "value"), labeled))));
        var call = expr(6, new SourceExpr.Call(func, arg));
        var roots = TList.of(
                expr(1, new SourceExpr.Bind(str(2, "first"), str(3, "x"))),
                expr(4, new SourceExpr.Bind(str(5, "f"), call)));
        assertEquals(
                String.join(
                        "\n",
                        "#4 bind \"f\"",
                        "#6 call",
                        "#11 record \"value\"",
                        "#13 labeled out",
                        "#14 literal \"y\""),
                text(ToolModule.context(roots, 14)));
        assertEquals(
                String.join("\n", "#4 bind \"f\"", "#6 call", "#7 field \"cast\"", "#8 scope_use \"java\""),
                text(ToolModule.context(roots, 8)));
        assertEquals("error: the module has no expression with id 99", text(ToolModule.context(roots, 99)));
    }
}
