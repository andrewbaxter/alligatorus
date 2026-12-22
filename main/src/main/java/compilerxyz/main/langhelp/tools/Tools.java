package compilerxyz.main.langhelp.tools;

import compilerxyz.prelude.util.TList;

public final class Tools {
    private Tools() {}

    public static final TList<Tool> ALL = TList.of(
            new ToolRename(),
            new ToolUses(),
            new ToolDefinition(),
            new ToolComplete(),
            new ToolInlineVariable(),
            new ToolExtractVariable(),
            new ToolExtractFunction(),
            new ToolInlineFunction(),
            new ToolChangeSignature(),
            new ToolIntroduceInterface(),
            new ToolInlineInterface(),
            new ToolMove());
}
