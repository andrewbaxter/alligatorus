package compilerxyz.main.eval;

import compilerxyz.main.eval.dynamic.CodeDynamic;
import compilerxyz.main.eval.dynamic.CodeLoc;
import compilerxyz.main.eval.dynamic.EvalRootEmitter;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.TargetDynamic;
import compilerxyz.main.gen.GenCodegenDescriptors;
import compilerxyz.prelude.annotations.CodegenDescriptor;
import compilerxyz.prelude.util.TList;
import org.objectweb.asm.Opcodes;

public final class CallRecords {
    private CallRecords() {}

    @CodegenDescriptor
    public static void called(ExprContext xx, long source, long expr) {
        EvalRunning.of(xx).ix.callNote(new StatementSite(new SourceId(source), expr));
    }

    public static CodeDynamic callRecorded(ExprContext bodyXx, Expr body, CodeDynamic bodyCode) {
        bodyXx.vx.ix.bodyNote(body);
        var b = new JavaBytecodeBuilder(CodeLoc.Infallible.INSTANCE);
        var context = b.getStatic(
                TargetDynamic.evalRootOf(bodyXx),
                EvalRootEmitter.EXPR_CONTEXT_FIELD,
                EvalRootEmitter.DESC_EXPR_CONTEXT);
        var called = GenCodegenDescriptors.CALL_RECORDS_CALLED;
        b.invoke(
                Opcodes.INVOKESTATIC,
                called.owner,
                called.name,
                called.descriptor,
                called.ownerIsInterface,
                TList.of(
                        context,
                        b.constLong(body.loc().source().value()),
                        b.constLong(body.loc().expr().optUnwrap())));
        b.add(bodyCode);
        return b.code();
    }
}
