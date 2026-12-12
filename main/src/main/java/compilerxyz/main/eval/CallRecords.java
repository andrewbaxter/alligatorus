package compilerxyz.main.eval;

import compilerxyz.main.eval.dynamic.CodeDynamic;
import compilerxyz.main.eval.dynamic.CodeLoc;
import compilerxyz.main.eval.dynamic.EvalRootEmitter;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JvmConstants;
import compilerxyz.main.eval.dynamic.TargetDynamic;
import compilerxyz.main.gen.GenCodegenDescriptors;
import compilerxyz.prelude.annotations.CodegenDescriptor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.FieldInsnNode;

public final class CallRecords {
    private CallRecords() {}

    public static final String CALLED_FIELD_SUFFIX = "called";

    @CodegenDescriptor
    public static Object running(ExprContext xx) {
        return xx.vx.ix.gx.compiles.compilesRunning();
    }

    @CodegenDescriptor
    public static Object called(ExprContext xx, long source, long expr) {
        var running = xx.vx.ix.gx.compiles.compilesRunning();
        if (running.optIsSome()) running.optUnwrap().callNote(new StatementSite(new SourceId(source), expr));
        return running;
    }

    public static CodeDynamic callRecorded(ExprContext bodyXx, String jvmMethodName, Expr body, CodeDynamic bodyCode) {
        bodyXx.vx.ix.bodyNote(body);
        var owner = TargetDynamic.evalRootOf(bodyXx);
        var field = jvmMethodName + "_" + CALLED_FIELD_SUFFIX;
        var b = new JavaBytecodeBuilder(CodeLoc.Infallible.INSTANCE);
        var seen = b.getStatic(owner, field, JvmConstants.DESC_OBJECT);
        var context = b.getStatic(owner, EvalRootEmitter.EXPR_CONTEXT_FIELD, EvalRootEmitter.DESC_EXPR_CONTEXT);
        var running = b.invokeStatic(GenCodegenDescriptors.CALL_RECORDS_RUNNING, context);
        var recorded = new JumpKey();
        b.branch(Opcodes.IF_ACMPEQ, recorded, seen, running);
        var now = b.invokeStatic(
                GenCodegenDescriptors.CALL_RECORDS_CALLED,
                context,
                b.constLong(body.loc().source().value()),
                b.constLong(body.loc().expr().optUnwrap()));
        b.nodeVoid(new FieldInsnNode(Opcodes.PUTSTATIC, owner.value(), field, JvmConstants.DESC_OBJECT.value()), now);
        b.land(recorded);
        b.add(bodyCode);
        return b.code();
    }
}
