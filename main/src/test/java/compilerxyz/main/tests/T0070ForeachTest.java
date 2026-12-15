package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import compilerxyz.main.eval.ExprErr;
import compilerxyz.main.langhelp.Compile;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import org.junit.jupiter.api.Test;

public final class T0070ForeachTest {
    @Test
    public void test00000ForeachList() {
        var mb = new TestMb();
        var modules = new TMap<String, SourceModule>();
        modules.put(
                "main",
                new SourceModule.V1(TList.of(
                        mb.bind(
                                "my_list",
                                mb.call(
                                        mb.field(mb.call(mb.typesList(), mb.typesInt()), mb.str("new")),
                                        mb.tupleOf(mb.num(1.), mb.num(2.), mb.num(7.)))),
                        mb.foreach(
                                mb.scopeUse("my_list"),
                                mb.str("e"),
                                mb.seqOf(mb.call(
                                        mb.log(),
                                        mb.call(mb.field(mb.scopeUse("e"), mb.str("to_string")), mb.tupleOf())))))));
        var gx = Helpers.newGx(modules);
        var res = Helpers.compile(gx, new SourceSpecAbsolute.Virtual("main"));
        Result.Ok<Compile.CompileResult, TList<ExprErr>> resOk;
        switch (res) {
            case Result.Ok<Compile.CompileResult, TList<ExprErr>> result -> resOk = result;
            case Result.Err<Compile.CompileResult, TList<ExprErr>> result -> {
                assertTrue(false, () -> "compile failed: " + res);
                return;
            }
        }
        var ok = resOk.value();
        assertEquals(3, ok.logs().size());
        assertEquals("1", ok.logs().get(0).message());
        assertEquals("2", ok.logs().get(1).message());
        assertEquals("7", ok.logs().get(2).message());
    }

    @Test
    public void test00010ForeachBytecode() {
        var mb = new TestMb();
        var modules = new TMap<String, SourceModule>();
        modules.put(
                "main",
                new SourceModule.V1(TList.of(
                        mb.bind(
                                "my_list",
                                mb.call(
                                        mb.field(mb.call(mb.typesList(), mb.typesInt()), mb.str("new")),
                                        mb.tupleOf(mb.num(1.), mb.num(2.), mb.num(7.)))),
                        mb.foreach(
                                mb.scopeUse("my_list"),
                                mb.str("e"),
                                mb.seqOf(mb.seqOf(
                                        mb.call(
                                                mb.log(),
                                                mb.call(mb.field(mb.scopeUse("e"), mb.str("to_string")), mb.tupleOf())),
                                        mb.tupleOf()))))));
        var ok = Helpers.compileCaptured(modules);
        assertEquals(3, ok.logs().size());
        assertEquals("""
        // class version 55.0 (55)
        // access flags 0x31
        public final class compilerxyz/main/eval/gen/EvalRoot$0 {


          // access flags 0x9
          public static Lcompilerxyz/main/eval/ExprContext; __exprContext

          // access flags 0x9
          public static run()Ljava/lang/Object;
            LDC constArray : [I java/lang/invoke/ConstantBootstraps.invoke(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;Ljava/lang/Class;Ljava/lang/invoke/MethodHandle;[Ljava/lang/Object;)Ljava/lang/Object; (6) [compilerxyz/main/eval/dynamic/JavaConstArray.decode(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/Object; (6), I, AAAAAQAAAAIAAAAH]
            INVOKEVIRTUAL [I.clone ()Ljava/lang/Object;
            CHECKCAST [I
            INVOKESTATIC compilerxyz/main/gen/ListStoreInt.ofArray ([I)Lcompilerxyz/main/gen/ListStoreInt;
            ASTORE 0
            NEW compilerxyz/main/eval/dynamic/DynCursorIndexed
            DUP
            ALOAD 0
            INVOKESPECIAL compilerxyz/main/eval/dynamic/DynCursorIndexed.<init> (Ljava/lang/Object;)V
            ASTORE 1
           L0
            ALOAD 1
            ASTORE 2
            ALOAD 2
            ALOAD 2
            INVOKEVIRTUAL compilerxyz/main/eval/dynamic/DynCursorIndexed.source ()Ljava/lang/Object;
            CHECKCAST compilerxyz/main/gen/ListStoreInt
            INVOKEVIRTUAL compilerxyz/main/gen/ListStoreInt.size ()I
            INVOKEVIRTUAL compilerxyz/main/eval/dynamic/DynCursorIndexed.step (I)Z
            ICONST_1
            IXOR
            IFEQ L1
            GOTO L2
           L1
            ALOAD 1
            ASTORE 2
            ALOAD 2
            INVOKEVIRTUAL compilerxyz/main/eval/dynamic/DynCursorIndexed.source ()Ljava/lang/Object;
            CHECKCAST compilerxyz/main/gen/ListStoreInt
            ALOAD 2
            INVOKEVIRTUAL compilerxyz/main/eval/dynamic/DynCursorIndexed.position ()I
            INVOKEVIRTUAL compilerxyz/main/gen/ListStoreInt.get (I)I
            ISTORE 3
            ILOAD 3
            INVOKESTATIC compilerxyz/main/eval/value/numeric/NumericFormat.formatInt (I)Ljava/lang/String;
            ASTORE 2
            GETSTATIC compilerxyz/main/eval/gen/EvalRoot$0.__exprContext : Lcompilerxyz/main/eval/ExprContext;
            INVOKESTATIC compilerxyz/main/eval/EvalRunning.of (Lcompilerxyz/main/eval/ExprContext;)Lcompilerxyz/main/eval/EvalContext;
            ASTORE 4
            ALOAD 4
            ALOAD 2
            INVOKESTATIC compilerxyz/main/eval/builtin/BuiltinBodies.log (Lcompilerxyz/main/eval/EvalContext;Ljava/lang/String;)V
            GOTO L0
           L2
            ACONST_NULL
            ARETURN
            MAXSTACK = 3
            MAXLOCALS = 5
        }
        """, Helpers.disassembled(ok, "compilerxyz.main.eval.gen.EvalRoot$0"));
    }
}
