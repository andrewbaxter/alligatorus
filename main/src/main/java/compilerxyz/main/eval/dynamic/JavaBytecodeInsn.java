package compilerxyz.main.eval.dynamic;

import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;

public final class JavaBytecodeInsn implements JavaBytecode {
    public final TList<JavaBytecodeReg> args;
    public final Opt<JavaBytecodeReg> out;
    public final JavaBytecodeInsnBody body;

    public JavaBytecodeInsn(TList<JavaBytecodeReg> args, Opt<JavaBytecodeReg> out, JavaBytecodeInsnBody body) {
        switch (body) {
            case JavaBytecodeInsnBody.New javaBytecodeInsnBody -> {
                if (out.optIsNone()) throw new IllegalArgumentException("New instruction must define a register");
            }
            case JavaBytecodeInsnBody.ArrayNew javaBytecodeInsnBody -> {
                if (out.optIsNone()) throw new IllegalArgumentException("ArrayNew instruction must define a register");
            }
            case JavaBytecodeInsnBody.ArrayAlloc javaBytecodeInsnBody -> {
                if (out.optIsNone() || args.size() != 1) {
                    throw new IllegalArgumentException(
                            "ArrayAlloc instruction takes the length and defines a register");
                }
            }
            case JavaBytecodeInsnBody.Var javaBytecodeInsnBody -> {
                if (JavaBytecodeUtils.isLoadOpcode(javaBytecodeInsnBody.opcode())
                        ? (!args.isEmpty() || out.optIsNone())
                        : (args.size() != 1 || out.optIsSome())) {
                    throw new IllegalArgumentException("Var instruction shape mismatch");
                }
            }
            case JavaBytecodeInsnBody.VarIndexed javaBytecodeInsnBody -> {
                if (JavaBytecodeUtils.isLoadOpcode(javaBytecodeInsnBody.opcode())
                        ? (!args.isEmpty() || out.optIsNone())
                        : (args.size() != 1 || out.optIsSome())) {
                    throw new IllegalArgumentException("VarIndexed instruction shape mismatch");
                }
            }
            case JavaBytecodeInsnBody.External javaBytecodeInsnBody -> {
                if (!args.isEmpty() || out.optIsNone()) {
                    throw new IllegalArgumentException("External instruction takes no operands and defines a register");
                }
            }
            case JavaBytecodeInsnBody.Op javaBytecodeInsnBody -> {}
            case JavaBytecodeInsnBody.Node javaBytecodeInsnBody -> {}
        }
        this.args = args;
        this.out = out;
        this.body = body;
    }
}
