package compilerxyz.main.eval.value.source;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.aspect.AspectLookup;
import compilerxyz.main.eval.value.object.TypeObjectConst;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.gen.AspectStringConst;
import compilerxyz.main.gen.GenAspectStringConst;
import compilerxyz.main.gen.GenSourceSpecAbsolute;
import compilerxyz.main.gen.GenTrivialIdentityAspects;
import compilerxyz.main.gen.Value;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;

public final class SourceSpecs {
    private SourceSpecs() {}

    public static Value spec(SourceSpecAbsolute value) {
        return new ValueObjectConst(GenSourceSpecAbsolute.dynamicType().pairedConst(), value);
    }

    public static EResult<Value> argValue(QExprId loc, CodeValue argument, String context) {
        Opt.Some<Value> some;
        switch (argument.value()) {
            case Opt.Some<Value> opt -> some = opt;
            case Opt.None<Value> opt -> {
                return EResult.err(loc, context + ": argument has no compile-time value");
            }
        }
        return EResult.ok(some.value());
    }

    public static EResult<String> constString(ExprContext xx, QExprId loc, Value value, String context) {
        Opt.Some<AspectStringConst> some;
        switch (GenAspectStringConst.getMaybe(xx, value.valueType())) {
            case Opt.Some<AspectStringConst> opt -> some = opt;
            case Opt.None<AspectStringConst> opt -> {
                return EResult.err(
                        loc,
                        context + ": expected a const string, got "
                                + value.valueType().typeDesc());
            }
        }
        return EResult.ok(some.value().aspectStringConstGet(value));
    }

    public static EResult<SourceSpecAbsolute> constSpec(ExprContext xx, QExprId loc, Value value, String context) {
        var constOpt = AspectLookup.getMaybe(
                xx, value.valueType(), GenTrivialIdentityAspects.TYPE_OBJECT_CONST_IDENTITY, TypeObjectConst.class);
        if (constOpt.optIsNone()
                || !constOpt.optUnwrap()
                        .typeAspectId()
                        .equals(GenSourceSpecAbsolute.dynamicType()
                                .pairedConst()
                                .typeAspectId())) {
            return EResult.err(
                    loc,
                    context + ": expected a source spec, got "
                            + value.valueType().typeDesc());
        }
        return EResult.ok(MustCast.mustCast(
                SourceSpecAbsolute.class,
                MustCast.mustCast(ValueObjectConst.class, value).data()));
    }
}
