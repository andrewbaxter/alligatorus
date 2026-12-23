package compilerxyz.main.eval;

import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.annotations.CodegenDescriptor;
import compilerxyz.prelude.util.Opt;

@BuiltinFull(uniqueId = 6016L)
public sealed interface Code permits Code.None, Code.Target {

    @BuiltinFull(uniqueId = 6506L)
    record None(QExprId loc) implements Code {
        @Override
        public boolean codeIsNone() {
            return true;
        }
    }

    @BuiltinFull(uniqueId = 6507L)
    record Target(Unique tag, TargetCode impl) implements Code, OpenUnion<TargetCode> {
        @Override
        public boolean codeIsNone() {
            return false;
        }

        @Override
        public Unique openUnionTag() {
            return tag;
        }

        @Override
        public TargetCode openUnionData() {
            return impl;
        }
    }

    boolean codeIsNone();

    static Code none(QExprId loc) {
        return new None(loc);
    }

    static <T extends TargetCode> Code target(OpenUnionMember<TargetCode, T> member, T impl) {
        return new Target(member.tag(), impl);
    }

    @CodegenDescriptor
    static Code targetTagged(TargetCode impl, Unique tag) {
        return new Target(tag, impl);
    }

    static <T extends TargetCode> EResult<Opt<T>> codeCast(
            QExprId loc, Code code, OpenUnionMember<TargetCode, T> member) {
        return switch (code) {
            case None codeVariant -> EResult.ok(Opt.none());
            case Target codeVariant ->
                switch (OpenUnion.openUnionCast(loc, codeVariant, member, "code")) {
                    case EResult.Ok<T> result -> EResult.ok(Opt.some(result.value()));
                    case EResult.Failed<T> result -> result.failedReerr();
                };
        };
    }

    @CodegenDescriptor
    static EResult<TargetCode> castTargetCode(Code.Target self, QExprId loc, Unique tag, String desc) {
        return OpenUnion.openUnionCast(loc, self, new OpenUnionMember<>(tag, desc, TargetCode.class), "code");
    }

    @CodegenDescriptor
    static Code.Target targetImpl(Code code) {
        return switch (code) {
            case Code.Target codeVariant -> codeVariant;
            case Code.None codeVariant -> throw new IllegalStateException("Code::targetImpl: code is None, not Target");
        };
    }
}
