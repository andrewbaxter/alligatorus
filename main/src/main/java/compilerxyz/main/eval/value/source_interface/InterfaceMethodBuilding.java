package compilerxyz.main.eval.value.source_interface;

import compilerxyz.main.artifact.ArtifactSupport;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.StatementSite;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.JavaMethodDescriptor;
import compilerxyz.main.gen.GenType;
import compilerxyz.prelude.util.Opt;

public final class InterfaceMethodBuilding {
    public static Type dynamicType() {
        return GenType.dynamicType();
    }

    public final ConstKey key;
    public final Type argType;
    public final Opt<Type> retType;
    public final Opt<Type> exceptionType;
    public final JavaMethodDescriptor jvmDescriptor;
    public final StatementSite site;
    public final Opt<QExprId> keyLiteral;
    public final ArtifactSupport.ArtifactIdHolder metadataIdCell = new ArtifactSupport.ArtifactIdHolder();

    public InterfaceMethodBuilding(
            ConstKey key,
            Type argType,
            Opt<Type> retType,
            Opt<Type> exceptionType,
            JavaMethodDescriptor jvmDescriptor,
            StatementSite site,
            Opt<QExprId> keyLiteral) {
        this.key = key;
        this.argType = argType;
        this.retType = retType;
        this.exceptionType = exceptionType;
        this.jvmDescriptor = jvmDescriptor;
        this.site = site;
        this.keyLiteral = keyLiteral;
    }
}
