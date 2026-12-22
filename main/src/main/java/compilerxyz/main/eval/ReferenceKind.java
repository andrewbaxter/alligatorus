package compilerxyz.main.eval;

import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.annotations.BuiltinPath;

@BuiltinFull(uniqueId = 6600L)
@BuiltinPath("types.reference_kind")
public sealed interface ReferenceKind {
    @BuiltinFull(uniqueId = 6601L)
    @BuiltinPath("types.reference_kind_ref")
    record Ref() implements ReferenceKind {}

    @BuiltinFull(uniqueId = 6602L)
    @BuiltinPath("types.reference_kind_mut")
    record Mut() implements ReferenceKind {}
}
