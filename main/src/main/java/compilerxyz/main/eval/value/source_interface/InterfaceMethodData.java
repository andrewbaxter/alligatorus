package compilerxyz.main.eval.value.source_interface;

import compilerxyz.main.artifact.ArtifactSupport;
import compilerxyz.main.eval.CallTarget;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.StatementSite;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JavaMethodDescriptor;
import compilerxyz.main.eval.dynamic.JvmSort;
import compilerxyz.main.gen.GenAspectRecord;
import compilerxyz.main.gen.GenType;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;

public final class InterfaceMethodData implements CallTarget {
    public static Type dynamicType() {
        return GenType.dynamicType();
    }

    public final ConstKey key;
    public final Type argType;
    public final Opt<Type> retType;
    public final Opt<Type> exceptionType;
    public final String jvmName;
    public final JavaMethodDescriptor jvmDescriptor;
    public final Opt<StatementSite> site;
    public final Opt<QExprId> keyLiteral;
    public final ArtifactSupport.ArtifactIdHolder artifactIdCell = new ArtifactSupport.ArtifactIdHolder();
    public final ArtifactSupport.ArtifactIdHolder metadataIdCell;

    public InterfaceMethodData(
            ConstKey key,
            Type argType,
            Opt<Type> retType,
            Opt<Type> exceptionType,
            String jvmName,
            JavaMethodDescriptor jvmDescriptor,
            Opt<StatementSite> site,
            Opt<QExprId> keyLiteral,
            ArtifactSupport.ArtifactIdHolder metadataIdCell) {
        this.key = key;
        this.metadataIdCell = metadataIdCell;
        this.argType = argType;
        this.retType = retType;
        this.exceptionType = exceptionType;
        this.jvmName = jvmName;
        this.jvmDescriptor = jvmDescriptor;
        this.site = site;
        this.keyLiteral = keyLiteral;
    }

    @Override
    public Opt<StatementSite> callTargetSite() {
        return site;
    }

    public static JavaMethodDescriptor deriveDescriptor(ExprContext xx, Type arg, Opt<Type> ret) {
        var argDescs = new TList<JavaDataDescriptor>();
        var recordOpt = GenAspectRecord.getMaybe(xx, arg);
        if (recordOpt.optIsSome()) {
            for (var entry : recordOpt.optUnwrap().aspectRecordFieldTypes().entrySet()) {
                argDescs.add(JvmSort.descriptor(xx, entry.getValue()));
            }
        } else {
            argDescs.add(JvmSort.descriptor(xx, arg));
        }
        var retDesc = ret.optIsSome() ? JvmSort.descriptor(xx, ret.optUnwrap()) : JavaDataDescriptor.DESC_VOID;
        return JavaMethodDescriptor.fromParts(retDesc, argDescs);
    }
}
