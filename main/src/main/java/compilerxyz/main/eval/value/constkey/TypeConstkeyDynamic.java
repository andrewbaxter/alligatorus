package compilerxyz.main.eval.value.constkey;

import compilerxyz.main.artifact.ArtifactExporter;
import compilerxyz.main.artifact.ExporterRoot;
import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.eval.aspect.Aspect;
import compilerxyz.main.eval.aspect.AspectBindDynamicDefault;
import compilerxyz.main.eval.aspect.AspectBindViaTarget;
import compilerxyz.main.eval.aspect.AspectDynamicFixed;
import compilerxyz.main.eval.aspect.AspectElementUseDynamicDefault;
import compilerxyz.main.eval.aspect.AspectFieldUseDynamicDefault;
import compilerxyz.main.eval.dynamic.CodeDynamicReg;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaBytecodeReg;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.value.AspectDynamicConstOf;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.eval.value.unique.TypeUniqueConst;
import compilerxyz.main.eval.value.unique.TypeUniqueDynamic;
import compilerxyz.main.gen.GenAspectArtifact;
import compilerxyz.main.gen.GenAspectBind;
import compilerxyz.main.gen.GenAspectBindDynamic;
import compilerxyz.main.gen.GenAspectConstKey;
import compilerxyz.main.gen.GenAspectConsumeDynamic;
import compilerxyz.main.gen.GenAspectDynamic;
import compilerxyz.main.gen.GenAspectDynamicConst;
import compilerxyz.main.gen.GenAspectElementUseDynamic;
import compilerxyz.main.gen.GenAspectFieldUseDynamic;
import compilerxyz.main.gen.GenAspectInitialBind;
import compilerxyz.main.gen.GenAspectLift;
import compilerxyz.main.gen.GenAspectOperatorEq;
import compilerxyz.main.gen.GenAspectOperatorNe;
import compilerxyz.main.gen.GenAspectRecord;
import compilerxyz.main.gen.GenAspectStringDynamic;
import compilerxyz.main.gen.GenCodegenDescriptors;
import compilerxyz.main.gen.GenTrivialIdentityAspects;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.annotations.BuiltinLight;
import compilerxyz.prelude.annotations.BuiltinPath;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;

@BuiltinLight(uniqueId = 6015L)
@BuiltinPath("types.constkey")
public record TypeConstkeyDynamic() implements Aspect, Type {

    @Override
    public Type typeUnderlying(ExprContext xx) {
        return this;
    }

    @Override
    public Value typeValueOfUnderlying(ExprContext xx, Value underlying) {
        return underlying;
    }

    @Override
    public String typeDesc() {
        return "constkey";
    }

    @Override
    public Opt<Aspect> typeAspect(ExprContext xx, Unique key) {
        if (key.equals(GenAspectInitialBind.AspectId)) {
            return Opt.some(new AspectInitialBindConstkeyDynamic(this));
        }
        if (key.equals(GenAspectDynamicConst.AspectId)) {
            return Opt.some(new AspectDynamicConstOf(new TypeConstkeyConst()));
        }
        if (key.equals(GenAspectArtifact.AspectId)) {
            return GenAspectArtifact.getMaybe(xx, TypeForms.constForm(xx, this)).optMap(a -> a);
        }
        if (key.equals(GenAspectLift.AspectId)) {
            return Opt.some(AspectLiftConstkeyDynamic.INSTANCE);
        }
        if (key.equals(GenAspectConsumeDynamic.AspectId)) {
            return Opt.some(AspectConsumeDynamicConstkeyDynamic.INSTANCE);
        }
        if (key.equals(GenAspectDynamic.AspectId)) {
            return Opt.some(new AspectDynamicFixed(JavaDataDescriptor.fromClass(compilerxyz.main.eval.ConstKey.class)));
        }
        if (key.equals(GenAspectFieldUseDynamic.AspectId)) {
            return Opt.some(new AspectFieldUseDynamicDefault(this));
        }
        if (key.equals(GenAspectElementUseDynamic.AspectId)) {
            return Opt.some(new AspectElementUseDynamicDefault(this));
        }
        if (key.equals(GenAspectBindDynamic.AspectId)) {
            return Opt.some(AspectBindDynamicDefault.INSTANCE);
        }
        if (key.equals(GenAspectOperatorEq.AspectId)) {
            return Opt.some(AspectOperatorEqConstkey.INSTANCE);
        }
        if (key.equals(GenAspectOperatorNe.AspectId)) {
            return Opt.some(AspectOperatorNeConstkey.INSTANCE);
        }
        if (key.equals(GenAspectBind.AspectId)) {
            return Opt.some(AspectBindViaTarget.INSTANCE);
        }
        if (key.equals(GenTrivialIdentityAspects.TYPE_CONSTKEY_DYNAMIC_IDENTITY)) {
            return Opt.some(this);
        }
        return Opt.none();
    }

    @Override
    public boolean typeIsEqual(ExprContext xx, Type other) {
        return other.typeAspect(xx, GenTrivialIdentityAspects.TYPE_CONSTKEY_DYNAMIC_IDENTITY)
                .optIsSome();
    }

    @Override
    public boolean typeCanCastFrom(ExprContext xx, QExprId loc, Type sourceType) {
        if (GenAspectStringDynamic.getMaybe(xx, sourceType).optIsSome()
                || isUniqueDynamic(xx, sourceType)
                || GenAspectConstKey.getMaybe(xx, sourceType).optIsSome()) return true;
        var recordOpt = GenAspectRecord.getMaybe(xx, sourceType);
        if (recordOpt.optIsNone()) return false;
        for (var part : recordOpt.optUnwrap().aspectRecordFieldTypes().values()) {
            if (!typeCanCastFrom(xx, loc, part)) return false;
        }
        return true;
    }

    @Override
    public EResult<CodeValue> typeCastFrom(ExprContext xx, QExprId loc, CodeValue cv) {
        if (cv.value().optIsNone()) {
            return EResult.err(loc, "TypeConstkeyDynamic::typeCastFrom: CodeValue has no value");
        }
        var sourceValue = cv.value().optUnwrap();
        var sourceType = sourceValue.valueType();
        var b = new JavaBytecodeBuilder(loc);
        if (GenAspectStringDynamic.getMaybe(xx, sourceType).optIsSome()) {
            CodeDynamicReg dynValue;
            switch (DynUtil.materialize(xx, loc, cv)) {
                case EResult.Ok<CodeDynamicReg> result -> dynValue = result.value();
                case EResult.Failed<CodeDynamicReg> result -> {
                    return result.failedReerr();
                }
            }
            var str = b.reg(dynValue);
            var out = b.invokeStatic(GenCodegenDescriptors.CONST_KEY_NEW_DYNAMIC_STR, str);
            return EResult.ok(DynUtil.regToValue(xx, b.code(), out, new TypeConstkeyDynamic()));
        }
        if (isUniqueDynamic(xx, sourceType)) {
            CodeDynamicReg dynValue;
            switch (DynUtil.materialize(xx, loc, cv)) {
                case EResult.Ok<CodeDynamicReg> result -> dynValue = result.value();
                case EResult.Failed<CodeDynamicReg> result -> {
                    return result.failedReerr();
                }
            }
            var unique = b.reg(dynValue);
            var out = b.invokeStatic(GenCodegenDescriptors.CONST_KEY_NEW_DYNAMIC_UNIQ, unique);
            return EResult.ok(DynUtil.regToValue(xx, b.code(), out, new TypeConstkeyDynamic()));
        }
        if (GenAspectConstKey.getMaybe(xx, sourceType).optIsNone()) {
            var recordOpt = GenAspectRecord.getMaybe(xx, sourceType);
            if (recordOpt.optIsSome()) {
                var carryRes = b.addCode(loc, cv.code());
                if (carryRes.optIsSome()) return EResult.errs(carryRes.optUnwrap());
                var elems = new TList<JavaBytecodeReg>();
                var erb = new Erb(loc);
                for (var part : recordOpt
                        .optUnwrap()
                        .aspectRecordTakeFields(xx, loc, sourceValue)
                        .entrySet()) {
                    var keyReg = erb.mustEr(emitKey(xx, loc, b, part.getKey()));
                    var partCv = erb.mustEr(part.getValue());
                    if (partCv.optIsNone()) continue;
                    var partKey = erb.mustEr(typeCastFrom(xx, loc, partCv.optUnwrap()));
                    if (partKey.optIsNone()) continue;
                    var partReg = erb.mustEr(DynUtil.materialize(xx, loc, partKey.optUnwrap()));
                    if (keyReg.optIsNone() || partReg.optIsNone()) continue;
                    elems.add(keyReg.optUnwrap());
                    elems.add(b.reg(partReg.optUnwrap()));
                }
                if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
                var out = b.invokeStatic(GenCodegenDescriptors.CONST_KEY_NEW_DYNAMIC_RECORD, b.newObjectArray(elems));
                return EResult.ok(DynUtil.regToValue(xx, b.code(), out, new TypeConstkeyDynamic()));
            }
        }
        switch (Eval.extractConstKey(xx, loc, sourceValue)) {
            case EResult.Failed<ConstKey> result -> {
                return result.failedReerr();
            }
            case EResult.Ok<ConstKey> result -> {
                var carryRes = b.addCode(loc, cv.code());
                if (carryRes.optIsSome()) return EResult.errs(carryRes.optUnwrap());
                return switch (emitKey(xx, loc, b, result.value())) {
                    case EResult.Ok<JavaBytecodeReg> resultVariant ->
                        EResult.ok(DynUtil.regToValue(xx, b.code(), resultVariant.value(), new TypeConstkeyDynamic()));
                    case EResult.Failed<JavaBytecodeReg> resultVariant -> resultVariant.failedReerr();
                };
            }
        }
    }

    public static EResult<JavaBytecodeReg> emitKey(ExprContext xx, QExprId loc, JavaBytecodeBuilder b, ConstKey key) {
        return switch (key) {
            case ConstKey.Str constKey ->
                EResult.ok(b.invokeStatic(
                        GenCodegenDescriptors.CONST_KEY_NEW_DYNAMIC_STR, b.constString(constKey.value())));
            case ConstKey.Int constKey ->
                EResult.ok(b.invokeStatic(
                        GenCodegenDescriptors.CONST_KEY_NEW_DYNAMIC_INT,
                        b.constString(constKey.value().toString())));
            case ConstKey.Bool constKey ->
                EResult.ok(b.invokeStatic(
                        GenCodegenDescriptors.CONST_KEY_NEW_DYNAMIC_BOOL, b.constBool(constKey.value())));
            case ConstKey.Uniq constKey -> {
                var constCv = new CodeValue(
                        Code.none(loc),
                        EvalOutcome.ofValue(new ValueObjectConst(new TypeUniqueConst(), constKey.value())));
                yield switch (Eval.typecheckConvert(xx, loc, new TypeUniqueDynamic(), constCv)) {
                    case EResult.Ok<CodeValue> result ->
                        switch (DynUtil.materialize(xx, loc, result.value())) {
                            case EResult.Ok<CodeDynamicReg> resultVariant ->
                                EResult.ok(b.invokeStatic(
                                        GenCodegenDescriptors.CONST_KEY_NEW_DYNAMIC_UNIQ,
                                        b.reg(resultVariant.value())));
                            case EResult.Failed<CodeDynamicReg> resultVariant -> resultVariant.failedReerr();
                        };
                    case EResult.Failed<CodeValue> result -> result.failedReerr();
                };
            }
            case ConstKey.Record constKey -> {
                var elems = new TList<JavaBytecodeReg>(constKey.entries().size() * 2);
                var erb = new Erb(loc);
                for (var e : constKey.entries()) {
                    var k = erb.mustEr(emitKey(xx, loc, b, e.key()));
                    var v = erb.mustEr(emitKey(xx, loc, b, e.value()));
                    if (k.optIsNone() || v.optIsNone()) continue;
                    elems.add(k.optUnwrap());
                    elems.add(v.optUnwrap());
                }
                if (!erb.errors().isEmpty()) yield EResult.errs(erb.errors());
                yield EResult.ok(
                        b.invokeStatic(GenCodegenDescriptors.CONST_KEY_NEW_DYNAMIC_RECORD, b.newObjectArray(elems)));
            }
        };
    }

    private static boolean isUniqueDynamic(ExprContext xx, Type type) {
        return type.typeAspect(xx, GenTrivialIdentityAspects.TYPE_UNIQUE_DYNAMIC_IDENTITY)
                .optIsSome();
    }

    @Override
    public boolean typeCanCastTo(ExprContext xx, QExprId loc, Type destType) {
        return destType.typeAspect(xx, GenTrivialIdentityAspects.TYPE_CONSTKEY_DYNAMIC_IDENTITY)
                .optIsSome();
    }

    @Override
    public EResult<CodeValue> typeCastTo(ExprContext xx, QExprId loc, CodeValue cv, Type destType) {
        if (destType.typeAspect(xx, GenTrivialIdentityAspects.TYPE_CONSTKEY_DYNAMIC_IDENTITY)
                .optIsSome()) {
            return EResult.ok(cv);
        }
        throw new UnsupportedOperationException(
                getClass().getSimpleName() + "::typeCastTo unreachable (typeCanCastTo returned false)");
    }

    @Override
    public Opt<ArtifactExporter> typeArtifactExporter(ExprContext xx) {
        return Opt.some(ExporterRoot.CONSTKEY_DYNAMIC);
    }

    @Override
    public EResult<Type> typeMerge(ExprContext xx, QExprId loc, TList<Type> others) {
        return Type.typeMergeDefault(xx, loc, this, others);
    }
}
