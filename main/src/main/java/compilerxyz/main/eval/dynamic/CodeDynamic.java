package compilerxyz.main.eval.dynamic;

import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.OpenUnionMember;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.TargetCode;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.gen.GenType;
import compilerxyz.prelude.util.Opt;

public record CodeDynamic(CodeLoc loc, JavaBytecode code) implements TargetCode, JavaBytecode {
    public static final OpenUnionMember<TargetCode, CodeDynamic> MEMBER =
            new OpenUnionMember<>(new Unique.Builtin(6615L), "dynamic target code", CodeDynamic.class);

    public CodeDynamic(QExprId qExprId, JavaBytecode code) {
        this(new CodeLoc.Some(qExprId), code);
    }

    public static Type dynamicType() {
        return GenType.dynamicType();
    }

    public static EResult<Opt<CodeDynamic>> castOpt(QExprId loc, Code code) {
        return Code.codeCast(loc, code, MEMBER);
    }

    public static EResult<CodeDynamic> castRequired(QExprId loc, Code code, String message) {
        return switch (Code.codeCast(loc, code, MEMBER)) {
            case EResult.Ok<Opt<CodeDynamic>> result -> {
                if (result.value().optIsNone()) yield EResult.err(loc, message);
                yield EResult.ok(result.value().optUnwrap());
            }
            case EResult.Failed<Opt<CodeDynamic>> result -> result.failedReerr();
        };
    }
}
