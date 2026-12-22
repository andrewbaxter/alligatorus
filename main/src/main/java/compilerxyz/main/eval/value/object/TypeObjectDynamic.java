package compilerxyz.main.eval.value.object;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.ArtifactBody;
import compilerxyz.main.artifact.ArtifactExporter;
import compilerxyz.main.artifact.ArtifactIdSource;
import compilerxyz.main.artifact.ExporterRoot;
import compilerxyz.main.artifact.ExporterRootDelegate;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.TypeAspect;
import compilerxyz.main.eval.TypeImmutable;
import compilerxyz.main.eval.TypeMetadata;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.eval.aspect.Aspect;
import compilerxyz.main.eval.aspect.AspectBindDynamicDefault;
import compilerxyz.main.eval.aspect.AspectBindViaTarget;
import compilerxyz.main.eval.aspect.AspectElementUseDynamicDefault;
import compilerxyz.main.eval.aspect.AspectReferenceDynamicObject;
import compilerxyz.main.eval.aspect.AspectSetDynamicDefault;
import compilerxyz.main.eval.dynamic.CodeDynamicReg;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JavaInternalName;
import compilerxyz.main.eval.value.AspectDynamicConstOf;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.eval.value.source_interface.InterfaceCell;
import compilerxyz.main.gen.GenAspectArtifact;
import compilerxyz.main.gen.GenAspectAspect;
import compilerxyz.main.gen.GenAspectBind;
import compilerxyz.main.gen.GenAspectBindDynamic;
import compilerxyz.main.gen.GenAspectConsumeDynamic;
import compilerxyz.main.gen.GenAspectDropDynamic;
import compilerxyz.main.gen.GenAspectDynamic;
import compilerxyz.main.gen.GenAspectDynamicConst;
import compilerxyz.main.gen.GenAspectElementUseDynamic;
import compilerxyz.main.gen.GenAspectField;
import compilerxyz.main.gen.GenAspectFieldTypeValue;
import compilerxyz.main.gen.GenAspectFieldUseDynamic;
import compilerxyz.main.gen.GenAspectInitialBind;
import compilerxyz.main.gen.GenAspectLift;
import compilerxyz.main.gen.GenAspectMetadata;
import compilerxyz.main.gen.GenAspectOperatorEq;
import compilerxyz.main.gen.GenAspectReference;
import compilerxyz.main.gen.GenAspectSet;
import compilerxyz.main.gen.GenAspectUnion;
import compilerxyz.main.gen.GenBuiltinInterfaces;
import compilerxyz.main.gen.GenCodegenDescriptors;
import compilerxyz.main.gen.GenDynamicTypes;
import compilerxyz.main.gen.GenTrivialIdentityAspects;
import compilerxyz.main.gen.Value;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.main.safejson.JsonValueArray;
import compilerxyz.main.safejson.JsonValueBoolean;
import compilerxyz.main.safejson.JsonValueNull;
import compilerxyz.main.safejson.JsonValueNumber;
import compilerxyz.main.safejson.JsonValueObject;
import compilerxyz.main.safejson.JsonValueString;
import compilerxyz.prelude.annotations.BuiltinLight;
import compilerxyz.prelude.annotations.CodegenDescriptor;
import compilerxyz.prelude.util.IList;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import java.util.function.Function;

@SuppressWarnings("rawtypes")
@BuiltinLight(uniqueId = 6130L)
public final class TypeObjectDynamic implements Aspect, TypeImmutable, TypeAspect {

    private final TypeObjectMeta meta;
    final JavaInternalName jvmClass;
    final JavaDataDescriptor jvmClassDesc;
    private final Class hostClass;
    final Opt<IList<ObjectDataField>> dataFields;
    final Opt<IList<ObjectMethod>> methods;
    private final ObjectDropKind dropKind;
    final Opt<JavaInternalName> interfaceRepresented;
    private final Opt<IList<ObjectUnionVariant>> unionVariants;

    public TypeObjectDynamic(
            TypeObjectMeta meta,
            JavaInternalName jvmClass,
            JavaDataDescriptor jvmClassDesc,
            Class hostClass,
            ObjectDropKind dropKind,
            Opt<JavaInternalName> interfaceRepresented) {
        this.meta = meta;
        this.jvmClass = jvmClass;
        this.jvmClassDesc = jvmClassDesc;
        this.hostClass = hostClass;
        this.dataFields = Opt.none();
        this.methods = Opt.none();
        this.dropKind = dropKind;
        this.interfaceRepresented = interfaceRepresented;
        this.unionVariants = Opt.none();
    }

    public void linkInit(IList<ObjectDataField> dataFields, IList<ObjectMethod> methods) {
        if (this.dataFields.optIsSome() || this.methods.optIsSome()) {
            throw new IllegalStateException("TypeObjectDynamic.linkInit: already initialized");
        }
        try {
            var df = TypeObjectDynamic.class.getDeclaredField("dataFields");
            df.setAccessible(true);
            df.set(this, Opt.some(dataFields));
            var m = TypeObjectDynamic.class.getDeclaredField("methods");
            m.setAccessible(true);
            m.set(this, Opt.some(methods));
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("TypeObjectDynamic.linkInit: failed to set final list fields", e);
        }
    }

    public void linkUnion(IList<ObjectUnionVariant> variants) {
        if (unionVariants.optIsSome()) {
            throw new IllegalStateException("TypeObjectDynamic.linkUnion: already linked");
        }
        try {
            var f = TypeObjectDynamic.class.getDeclaredField("unionVariants");
            f.setAccessible(true);
            f.set(this, Opt.some(variants));
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("TypeObjectDynamic.linkUnion: failed to set the final field", e);
        }
    }

    public IList<ObjectUnionVariant> unionVariants() {
        return unionVariants.optUnwrap();
    }

    public IList<ObjectDataField> dataFields() {
        return dataFields.optUnwrap();
    }

    public IList<ObjectMethod> methods() {
        return methods.optUnwrap();
    }

    public Opt<JavaInternalName> interfaceRepresented() {
        return interfaceRepresented;
    }

    @Override
    public Type typeUnderlying(ExprContext xx) {
        return this;
    }

    @Override
    public Value typeValueOfUnderlying(ExprContext xx, Value underlying) {
        return underlying;
    }

    public String typeDesc() {
        return meta.typeDesc();
    }

    public Unique identity() {
        return meta.identity();
    }

    public TypeMetadata.Content metadataContent() {
        if (unionVariants.optIsSome()) {
            var variants =
                    new TList<TypeMetadata.Field>(unionVariants.optUnwrap().size());
            for (var variant : unionVariants.optUnwrap()) {
                variants.add(new TypeMetadata.Field(
                        variant.key(),
                        variant.type().typeDesc(),
                        Opt.some(new TypeMetadata.Nested.OfType(variant.type())),
                        Opt.none()));
            }
            return new TypeMetadata.Content.TypeUnion(typeDesc(), variants);
        }
        var fields = new TList<TypeMetadata.Field>(dataFields().size());
        for (var field : dataFields()) {
            fields.add(new TypeMetadata.Field(
                    new ConstKey.Str(field.langName()),
                    field.fieldType().typeDesc(),
                    Opt.some(new TypeMetadata.Nested.OfType(field.fieldType())),
                    Opt.none()));
        }
        var methods = new TList<TypeMetadata.Field>(methods().size());
        for (var method : methods()) {
            methods.add(new TypeMetadata.Field(
                    new ConstKey.Str(method.langName()),
                    method.funcType().typeDesc(),
                    Opt.some(new TypeMetadata.Nested.OfType(method.funcType())),
                    Opt.none()));
        }
        return new TypeMetadata.Content.TypeObject(typeDesc(), fields, methods, new TList<>());
    }

    public IList<Unique> trivialIdentityAspects() {
        return meta.trivialIdentityAspects();
    }

    public IList<TypeObjectCastRule> castRules() {
        return meta.castRules();
    }

    public IList<TypeObjectCastFromRule> castFromRules() {
        return meta.castFromRules();
    }

    public Opt<ObjectAspectSource> aspectSource() {
        return meta.aspectSource();
    }

    @Override
    public boolean typeIsEqual(ExprContext xx, Type other) {
        if (other.typeAspect(xx, GenTrivialIdentityAspects.TYPE_OBJECT_DYNAMIC_IDENTITY)
                .optIsNone()) return false;
        for (var idAspect : trivialIdentityAspects()) {
            if (other.typeAspect(xx, idAspect).optIsNone()) return false;
        }
        return true;
    }

    @Override
    public Unique typeAspectId() {
        var aspSrcOpt = aspectSource();
        if (aspSrcOpt.optIsNone()) {
            throw new IllegalStateException(typeDesc() + "::id: TypeObjectDynamic is not an aspect metatype");
        }
        ObjectAspectSource.Static staticSrc;
        switch (aspSrcOpt.optUnwrap()) {
            case ObjectAspectSource.Static objectAspectSource -> staticSrc = objectAspectSource;
            case ObjectAspectSource.FromInterfaceData objectAspectSource ->
                throw new IllegalStateException(typeDesc() + "::id: aspect id is not statically known");
        }
        return staticSrc.id();
    }

    @Override
    public Opt<ArtifactExporter> typeArtifactExporter(ExprContext xx) {
        return Opt.some(ExporterRoot.OBJECT_DYNAMIC);
    }

    public static final ExporterRootDelegate DELEGATE = new ExporterRootDelegate() {
        @Override
        public EResult<Artifact> exporterRootDelegateSelfExport(
                ExprContext xx, QExprId loc, Object self, Function<JsonValue, ArtifactBody> makeBody) {
            var obj = MustCast.mustCast(TypeObjectDynamic.class, self);
            return EResult.ok(new Artifact.Inline(makeBody.apply(new JsonValueString(obj.hostClass.getName()))));
        }

        @Override
        public EResult<Object> exporterRootDelegateSelfFromArtifactData(
                ExprContext xx, QExprId loc, Opt<ArtifactIdSource> id, JsonValue data) {
            JsonValueString s;
            switch (data) {
                case JsonValueString json -> s = json;
                case JsonValueNull json -> {
                    return EResult.err(loc, "TypeObjectDynamic::import: expected host class name string, got " + data);
                }
                case JsonValueBoolean json -> {
                    return EResult.err(loc, "TypeObjectDynamic::import: expected host class name string, got " + data);
                }
                case JsonValueNumber json -> {
                    return EResult.err(loc, "TypeObjectDynamic::import: expected host class name string, got " + data);
                }
                case JsonValueArray json -> {
                    return EResult.err(loc, "TypeObjectDynamic::import: expected host class name string, got " + data);
                }
                case JsonValueObject json -> {
                    return EResult.err(loc, "TypeObjectDynamic::import: expected host class name string, got " + data);
                }
            }
            var found = GenDynamicTypes.byClassName(s.value());
            if (found.optIsNone()) {
                return EResult.err(
                        loc, "TypeObjectDynamic::import: no registered dynamic type for host class " + s.value());
            }
            return EResult.ok(found.optUnwrap());
        }
    };

    @Override
    public Opt<Aspect> typeAspect(ExprContext xx, Unique key) {
        if (key.equals(GenAspectMetadata.AspectId)) {
            return Opt.some(new AspectMetadataObjectDynamic(this));
        }
        if (key.equals(GenAspectDynamicConst.AspectId)) {
            return Opt.some(new AspectDynamicConstOf(pairedConst()));
        }
        if (key.equals(GenAspectInitialBind.AspectId)) {
            return Opt.some(new AspectInitialBindObjectDynamic(this));
        }
        if (key.equals(GenTrivialIdentityAspects.TYPE_OBJECT_DYNAMIC_IDENTITY)) {
            return Opt.some(this);
        }
        if (key.equals(GenAspectArtifact.AspectId)) {
            return GenAspectArtifact.getMaybe(xx, TypeForms.constForm(xx, this)).optMap(a -> a);
        }
        if (key.equals(GenAspectLift.AspectId)) {
            switch (meta.lift()) {
                case OBJECT -> {
                    return Opt.some(new AspectLiftObjectDynamic(this));
                }
                case SELF -> {
                    return Opt.some(AspectLiftObjectSelf.INSTANCE);
                }
                case NONE -> {}
            }
        }
        if (unionVariants.optIsSome() && key.equals(GenAspectUnion.AspectId)) {
            return Opt.some(new AspectUnionObjectDynamic(this));
        }
        if (key.equals(GenAspectBindDynamic.AspectId)) {
            return Opt.some(AspectBindDynamicDefault.INSTANCE);
        }
        if (key.equals(GenAspectSet.AspectId)) {
            return Opt.some(AspectSetDynamicDefault.INSTANCE);
        }
        if (key.equals(GenAspectBind.AspectId)) {
            return Opt.some(AspectBindViaTarget.INSTANCE);
        }
        if (key.equals(GenAspectReference.AspectId)) {
            return Opt.some(new AspectReferenceDynamicObject(this));
        }
        if (key.equals(GenAspectConsumeDynamic.AspectId)) {
            return Opt.some(new AspectConsumeDynamicObjectDynamic(this));
        }
        if (key.equals(GenAspectDynamic.AspectId)) {
            return Opt.some(new AspectDynamicObjectDynamic(this));
        }
        if (interfaceRepresented.optIsSome() && key.equals(GenAspectFieldTypeValue.AspectId)) {
            return Opt.some(new AspectFieldTypeValueObjectDynamic(this));
        }
        if (key.equals(GenAspectFieldUseDynamic.AspectId)) {
            return Opt.some(new AspectFieldUseDynamicObjectDynamic(this));
        }
        if (key.equals(GenAspectElementUseDynamic.AspectId)) {
            return Opt.some(new AspectElementUseDynamicDefault(this));
        }
        if ((!dataFields().isEmpty() || (!methods().isEmpty() && interfaceRepresented.optIsNone()))
                && key.equals(GenAspectField.AspectId)) {
            return Opt.some(new AspectFieldObjectDynamic(this));
        }
        if (aspectSource().optIsSome() && key.equals(GenAspectAspect.AspectId)) {
            return Opt.some(new AspectAspectObjectDynamic(this));
        }
        if (meta.identityEq() && key.equals(GenAspectOperatorEq.AspectId)) {
            return Opt.some(AspectOperatorEqObjectIdentity.INSTANCE);
        }
        switch (dropKind) {
            case DYNAMIC -> {
                if (key.equals(GenAspectDropDynamic.AspectId)) {
                    return Opt.some(AspectDropDynamicObjectDynamic.INSTANCE);
                }
            }
            case NONE -> {}
        }
        for (var idAspect : trivialIdentityAspects()) {
            if (key.equals(idAspect)) return Opt.some(this);
        }
        return Opt.none();
    }

    @Override
    public boolean typeCanCastFrom(ExprContext xx, QExprId loc, Type sourceType) {
        for (var rule : castFromRules()) {
            if (rule.typeObjectCastFromRuleMatches(xx, sourceType)) return true;
        }
        return false;
    }

    @Override
    public EResult<CodeValue> typeCastFrom(ExprContext xx, QExprId loc, CodeValue cv) {
        if (cv.value().optIsNone()) {
            return EResult.err(loc, typeDesc() + "::typeCastFrom: CodeValue has no value");
        }
        var sourceType = cv.value().optUnwrap().valueType();
        for (var rule : castFromRules()) {
            if (rule.typeObjectCastFromRuleMatches(xx, sourceType)) {
                return rule.typeObjectCastFromRuleApply(xx, loc, this, cv);
            }
        }
        return EResult.err(loc, "Cannot cast " + sourceType.typeDesc() + " to " + typeDesc());
    }

    @Override
    public boolean typeCanCastTo(ExprContext xx, QExprId loc, Type destType) {
        if (interfaceRepresented.optIsSome()
                && destType.typeAspect(xx, GenTrivialIdentityAspects.INTERFACE_CELL_IDENTITY)
                        .optIsSome()) {
            return true;
        }
        for (var idAspect : trivialIdentityAspects()) {
            if (destType.typeAspect(xx, idAspect).optIsSome()) return true;
        }
        for (var rule : castRules()) {
            if (rule.typeObjectCastRuleMatches(xx, destType)) return true;
        }
        return false;
    }

    @Override
    public EResult<CodeValue> typeCastTo(ExprContext xx, QExprId loc, CodeValue cv, Type destType) {
        if (interfaceRepresented.optIsSome()
                && destType.typeAspect(xx, GenTrivialIdentityAspects.INTERFACE_CELL_IDENTITY)
                        .optIsSome()) {
            CodeDynamicReg source;
            switch (DynUtil.valueReg(xx, loc, cv)) {
                case EResult.Ok<CodeDynamicReg> result -> source = result.value();
                case EResult.Failed<CodeDynamicReg> result -> {
                    return result.failedReerr();
                }
            }
            var b = new JavaBytecodeBuilder(loc);
            var out = b.invokeVirtual(GenCodegenDescriptors.TYPE_OBJECT_DYNAMIC_GET_INTERFACE_CELL, b.reg(source));
            return EResult.ok(DynUtil.regToValue(xx, b.code(), out, destType));
        }
        for (var idAspect : trivialIdentityAspects()) {
            if (destType.typeAspect(xx, idAspect).optIsSome()) {
                if (typeIsEqual(xx, destType)) return EResult.ok(cv);
                return EResult.ok(DynUtil.dynamicCastKeepingSource(xx, cv, destType));
            }
        }
        for (var rule : castRules()) {
            if (rule.typeObjectCastRuleMatches(xx, destType)) {
                return rule.typeObjectCastRuleApply(xx, loc, cv, destType);
            }
        }
        return EResult.err(loc, "Cannot cast " + typeDesc() + " to " + destType.typeDesc());
    }

    public TypeObjectConst pairedConst() {
        return new TypeObjectConst(meta, hostClass);
    }

    @CodegenDescriptor
    public InterfaceCell getInterfaceCell() {
        var aspSrcOpt = aspectSource();
        if (aspSrcOpt.optIsNone()) {
            throw new IllegalStateException(typeDesc() + "::getInterfaceCell: missing aspect source");
        }
        ObjectAspectSource.Static staticSrc;
        switch (aspSrcOpt.optUnwrap()) {
            case ObjectAspectSource.Static objectAspectSource -> staticSrc = objectAspectSource;
            case ObjectAspectSource.FromInterfaceData objectAspectSource ->
                throw new IllegalStateException(typeDesc() + "::getInterfaceCell: missing static aspect source");
        }
        var data = GenBuiltinInterfaces.byIdentity(staticSrc.identity());
        if (data.optIsNone()) {
            throw new IllegalStateException(typeDesc() + "::getInterfaceCell: not a builtin interface type");
        }
        return InterfaceCell.ofBuiltin(data.optUnwrap());
    }

    @Override
    public EResult<Type> typeMerge(ExprContext xx, QExprId loc, TList<Type> others) {
        return Type.typeMergeDefault(xx, loc, this, others);
    }
}
