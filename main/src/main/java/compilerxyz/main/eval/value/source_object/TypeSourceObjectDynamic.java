package compilerxyz.main.eval.value.source_object;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.ArtifactBody;
import compilerxyz.main.artifact.ArtifactExporter;
import compilerxyz.main.artifact.ArtifactIdSource;
import compilerxyz.main.artifact.ArtifactSupport;
import compilerxyz.main.artifact.ExporterRoot;
import compilerxyz.main.artifact.ExporterRootDelegate;
import compilerxyz.main.artifact.Exporters;
import compilerxyz.main.eval.ArtifactExpr;
import compilerxyz.main.eval.ArtifactExternal;
import compilerxyz.main.eval.BindingId;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.DefSetId;
import compilerxyz.main.eval.DefinitionSet;
import compilerxyz.main.eval.DefinitionSetClassLoader;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.EvalContext;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.External;
import compilerxyz.main.eval.ExternalHost;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.TypeMetadata;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.eval.aspect.Aspect;
import compilerxyz.main.eval.aspect.AspectBindDynamicDefault;
import compilerxyz.main.eval.aspect.AspectBindViaTarget;
import compilerxyz.main.eval.aspect.AspectDynamicDependencyDefinitionSet;
import compilerxyz.main.eval.aspect.AspectElementUseDynamicDefault;
import compilerxyz.main.eval.aspect.AspectLookup;
import compilerxyz.main.eval.aspect.AspectReferenceDynamicObject;
import compilerxyz.main.eval.dynamic.ArtifactJavaClassCompiled;
import compilerxyz.main.eval.dynamic.CodeDynamicReg;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaClassCompiled;
import compilerxyz.main.eval.dynamic.SourceObjectEmitter;
import compilerxyz.main.eval.value.AspectDynamicConstOf;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.eval.value.code.TypeCodeDynamic;
import compilerxyz.main.eval.value.jvm_object.TypeJvmObjectDynamic;
import compilerxyz.main.eval.value.source_function.ExternalCodec;
import compilerxyz.main.eval.value.source_interface.InterfaceData;
import compilerxyz.main.eval.value.source_interface.TypeInterfaceMethodDynamic;
import compilerxyz.main.eval.value.source_interface.TypeSourceInterfaceDynamic;
import compilerxyz.main.gen.GenAspect;
import compilerxyz.main.gen.GenAspectArtifact;
import compilerxyz.main.gen.GenAspectBind;
import compilerxyz.main.gen.GenAspectBindDynamic;
import compilerxyz.main.gen.GenAspectConsumeDynamic;
import compilerxyz.main.gen.GenAspectDynamic;
import compilerxyz.main.gen.GenAspectDynamicConst;
import compilerxyz.main.gen.GenAspectDynamicDependency;
import compilerxyz.main.gen.GenAspectElementUseDynamic;
import compilerxyz.main.gen.GenAspectField;
import compilerxyz.main.gen.GenAspectFieldUseDynamic;
import compilerxyz.main.gen.GenAspectInitialBind;
import compilerxyz.main.gen.GenAspectLift;
import compilerxyz.main.gen.GenAspectMetadata;
import compilerxyz.main.gen.GenAspectReference;
import compilerxyz.main.gen.GenAspectState;
import compilerxyz.main.gen.GenCodegenDescriptors;
import compilerxyz.main.gen.GenTrivialIdentityAspects;
import compilerxyz.main.gen.GenType;
import compilerxyz.main.gen.Value;
import compilerxyz.main.gen.codec.ArtifactDataDefSetObjectCodec;
import compilerxyz.main.langhelp.CacheDamaged;
import compilerxyz.main.safejson.Json;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.prelude.annotations.BuiltinLight;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;
import java.util.function.Function;

@BuiltinLight(uniqueId = 6020L)
public final class TypeSourceObjectDynamic implements Aspect, Type {

    public DefSetId setId;

    @SuppressWarnings("NullAway.Init")
    public final DefinitionSet set;

    public final Opt<String> name;
    public Opt<String> description = Opt.none();
    public Opt<Type> underlyingType = Opt.none();
    public final Unique identity;

    public Unique state;
    public final String binaryName;

    public final TList<SourceDataMethodData> methods;
    public final TList<SourceObjectInterfaceImplData> interfaceImpls;
    private Opt<TypeMetadata> metadata = Opt.none();

    public TypeMetadata metadataOf() {
        if (metadata.optIsNone()) {
            var methodFields = new TList<TypeMetadata.Field>(methods.size());
            for (var method : methods) {
                methodFields.add(TypeMetadata.function(
                        method.key,
                        method.metadataIdCell,
                        method.display(),
                        method.argType,
                        method.retType,
                        method.keyLiteral));
            }
            var interfaces = new TList<Unique>(interfaceImpls.size());
            for (var impl : interfaceImpls) interfaces.add(impl.interface_.identity);
            metadata = Opt.some(TypeMetadata.shared(
                    new TypeMetadata.Content.TypeObject(typeDesc(), name, new TList<>(), methodFields, interfaces)));
        }
        return metadata.optUnwrap();
    }

    public void mutated(Unique state) {
        this.state = state;
        metadata = Opt.none();
    }

    public void metadataImport(Artifact artifact) {
        metadata = Opt.some(TypeMetadata.imported(artifact));
    }

    public final ArtifactSupport.ArtifactIdHolder artifactIdCell = new ArtifactSupport.ArtifactIdHolder();
    public final ArtifactSupport.ArtifactIdHolder newArtifactIdCell = new ArtifactSupport.ArtifactIdHolder();
    public Opt<JavaClassCompiled> compiledClass = Opt.none();

    public Opt<TOrderedMap<String, Object>> compiledStaticFieldValues = Opt.none();

    public Opt<JavaClassCompiled> compiledExporterClass = Opt.none();

    private Opt<ArtifactExporter> exporterInstance = Opt.none();

    public EResult<ArtifactExporter> exporter(ExprContext xx, QExprId loc) {
        if (exporterInstance.optIsSome()) return EResult.ok(exporterInstance.optUnwrap());
        if (set == null) {
            return EResult.err(
                    loc,
                    "object '" + name.optUnwrapOr("(unnamed)")
                            + "' instances cannot be exported: the object is not attached to a definition set");
        }
        var loaderRes = set.install(xx, loc);
        DefinitionSetClassLoader loader;
        switch (loaderRes) {
            case EResult.Ok<DefinitionSetClassLoader> result -> loader = result.value();
            case EResult.Failed<DefinitionSetClassLoader> result -> {
                return result.failedReerr();
            }
        }
        Object instance;
        try {
            var cls = Class.forName(SourceObjectExport.exporterBinaryName(binaryName), true, loader);
            instance = cls.getDeclaredConstructor().newInstance();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(
                    "TypeSourceObjectDynamic::exporter: emitted exporter of " + binaryName + " failed to load", e);
        }
        exporterInstance = Opt.some(MustCast.mustCast(ArtifactExporter.class, instance));
        return EResult.ok(exporterInstance.optUnwrap());
    }

    public TypeSourceObjectDynamic(
            DefSetId setId, String name, Unique identity, Unique state, DefinitionSet set, String binaryName) {
        this.setId = setId;
        this.set = set;
        this.name = Opt.some(name);
        this.identity = identity;
        this.state = state;
        this.binaryName = binaryName;
        this.methods = new TList<>();
        this.interfaceImpls = new TList<>();
    }

    @SuppressWarnings("NullAway")
    public TypeSourceObjectDynamic(DefSetId setId, Opt<String> name, Unique identity, Unique state, String binaryName) {
        this.setId = setId;
        this.set = (DefinitionSet) null;
        this.name = name;
        this.identity = identity;
        this.state = state;
        this.binaryName = binaryName;
        this.methods = new TList<>();
        this.interfaceImpls = new TList<>();
    }

    public String internalName() {
        return binaryName.replace('.', '/');
    }

    public void initSetReflectively(DefinitionSet set) {
        try {
            var f = TypeSourceObjectDynamic.class.getDeclaredField("set");
            f.setAccessible(true);
            f.set(this, set);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(
                    "TypeSourceObjectDynamic.initSetReflectively: failed to write final 'set' field", e);
        }
    }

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
        return description.optUnwrapOr("object(" + name.optUnwrapOr("?") + ")");
    }

    @Override
    public Opt<ArtifactExporter> typeArtifactExporter(ExprContext xx) {
        return Opt.some(ExporterRoot.SOURCE_OBJECT_DYNAMIC);
    }

    @Override
    public Opt<Aspect> typeAspect(ExprContext xx, Unique key) {
        if (key.equals(GenAspectDynamicConst.AspectId)) {
            return Opt.some(new AspectDynamicConstOf(new TypeSourceObjectConst(this)));
        }
        if (key.equals(GenAspectInitialBind.AspectId)) {
            return Opt.some(new AspectInitialBindSourceObjectDynamic(this));
        }
        if (key.equals(identity) || key.equals(GenTrivialIdentityAspects.TYPE_SOURCE_OBJECT_DYNAMIC_IDENTITY)) {
            return Opt.some(this);
        }
        if (key.equals(GenAspectFieldUseDynamic.AspectId)) {
            return Opt.some(new AspectFieldUseDynamicSourceObjectDynamic(this));
        }
        if (key.equals(GenAspectMetadata.AspectId)) {
            return Opt.some(new AspectMetadataSourceObjectDynamic(this));
        }
        if (key.equals(GenAspectState.AspectId)) {
            return Opt.some(new AspectStateSourceObjectDynamic(this));
        }
        if (key.equals(GenAspectElementUseDynamic.AspectId)) {
            return Opt.some(new AspectElementUseDynamicDefault(this));
        }
        if (key.equals(GenAspectField.AspectId)) {
            return Opt.some(new AspectFieldSourceObjectDynamic(this));
        }
        if (key.equals(GenAspectReference.AspectId)) {
            return Opt.some(new AspectReferenceDynamicObject(this));
        }
        if (key.equals(GenAspectConsumeDynamic.AspectId)) {
            return Opt.some(new AspectConsumeDynamicSourceObjectDynamic(this));
        }
        if (key.equals(GenAspectDynamic.AspectId)) {
            return Opt.some(new AspectDynamicSourceObjectDynamic(this));
        }
        if (key.equals(GenAspectDynamicDependency.AspectId) && set != null) {
            return Opt.some(new AspectDynamicDependencyDefinitionSet(set));
        }
        if (key.equals(GenAspectBindDynamic.AspectId)) {
            return Opt.some(AspectBindDynamicDefault.INSTANCE);
        }
        if (key.equals(GenAspectBind.AspectId)) {
            return Opt.some(AspectBindViaTarget.INSTANCE);
        }

        if (key.equals(GenAspectArtifact.AspectId)) {
            return GenAspectArtifact.getMaybe(xx, TypeForms.constForm(xx, this)).optMap(a -> a);
        }
        if (key.equals(GenAspectLift.AspectId)) {
            return Opt.some(new AspectLiftSourceObjectDynamic(this));
        }
        return Opt.none();
    }

    @Override
    public boolean typeCanCastTo(ExprContext xx, QExprId loc, Type destType) {
        if (destType.typeAspect(xx, identity).optIsSome()) {
            return true;
        }
        for (var impl : interfaceImpls) {
            if (destType.typeAspect(xx, impl.interface_.identity).optIsSome()) {
                return true;
            }
        }
        if (destType.typeAspect(xx, GenTrivialIdentityAspects.TYPE_IDENTITY).optIsSome()) {
            for (var impl : interfaceImpls) {
                if (impl.interface_.identity.equals(GenTrivialIdentityAspects.TYPE_IDENTITY)) {
                    return true;
                }
            }
        }
        if (destType.typeAspect(xx, GenTrivialIdentityAspects.CODE_IDENTITY).optIsSome()) {
            for (var impl : interfaceImpls) {
                if (impl.interface_.identity.equals(GenTrivialIdentityAspects.CODE_DYN_IDENTITY)) {
                    return true;
                }
            }
        }
        if (destType.typeAspect(xx, GenTrivialIdentityAspects.ASPECT_IDENTITY).optIsSome()) {
            return true;
        }
        if (destType.typeAspect(xx, GenTrivialIdentityAspects.TYPE_JVM_OBJECT_DYNAMIC_IDENTITY)
                .optIsSome()) {
            return true;
        }
        return false;
    }

    @Override
    public EResult<CodeValue> typeCastTo(ExprContext xx, QExprId loc, CodeValue cv, Type destType) {
        if (destType.typeAspect(xx, identity).optIsSome()) {
            return EResult.ok(DynUtil.dynamicCastKeepingSource(xx, cv, this));
        }
        if (destType.typeAspect(xx, GenTrivialIdentityAspects.TYPE_JVM_OBJECT_DYNAMIC_IDENTITY)
                .optIsSome()) {
            return switch (DynUtil.valueReg(xx, loc, cv)) {
                case EResult.Ok<CodeDynamicReg> result ->
                    EResult.ok(DynUtil.regToValue(xx, result.value(), new TypeJvmObjectDynamic()));
                case EResult.Failed<CodeDynamicReg> result -> result.failedReerr();
            };
        }
        if (destType.typeAspect(xx, GenTrivialIdentityAspects.TYPE_IDENTITY).optIsSome()) {
            boolean hasTypeImpl = false;
            for (var impl : interfaceImpls) {
                if (impl.interface_.identity.equals(GenTrivialIdentityAspects.TYPE_IDENTITY)) {
                    hasTypeImpl = true;
                    break;
                }
            }
            if (hasTypeImpl) {
                return switch (DynUtil.valueReg(xx, loc, cv)) {
                    case EResult.Ok<CodeDynamicReg> result ->
                        EResult.ok(DynUtil.regToValue(xx, result.value(), GenType.dynamicType()));
                    case EResult.Failed<CodeDynamicReg> result -> result.failedReerr();
                };
            }
        }
        if (destType.typeAspect(xx, GenTrivialIdentityAspects.CODE_IDENTITY).optIsSome()) {
            for (var impl : interfaceImpls) {
                if (impl.interface_.identity.equals(GenTrivialIdentityAspects.CODE_DYN_IDENTITY)) {
                    return switch (DynUtil.valueReg(xx, loc, cv)) {
                        case EResult.Ok<CodeDynamicReg> result -> {
                            var b = new JavaBytecodeBuilder(loc);
                            var tagEntry = EvalContext.ExternalEntry.of(
                                    xx,
                                    new BindingId(),
                                    Unique.dynamicType(),
                                    new External(new ExternalHost.Id(identity)));
                            var out = b.invokeStatic(
                                    GenCodegenDescriptors.CODE_TARGET_TAGGED,
                                    b.reg(result.value()),
                                    b.external(tagEntry));
                            yield EResult.ok(DynUtil.regToValue(xx, b.code(), out, new TypeCodeDynamic()));
                        }
                        case EResult.Failed<CodeDynamicReg> result -> result.failedReerr();
                    };
                }
            }
            return EResult.err(loc, "cast " + typeDesc() + " -> code: object does not implement code_dyn");
        }
        for (var impl : interfaceImpls) {
            if (destType.typeAspect(xx, impl.interface_.identity).optIsSome()) {
                InterfaceData frozen;
                switch (impl.interface_.frozenAt(loc)) {
                    case EResult.Ok<InterfaceData> result -> frozen = result.value();
                    case EResult.Failed<InterfaceData> result -> {
                        return result.failedReerr();
                    }
                }
                Type resultType = null;
                if (frozen.builtinType.optIsSome() && !frozen.isAspect) {
                    resultType = frozen.builtinType.optUnwrap();
                }
                if (resultType != null) {
                    return switch (DynUtil.valueReg(xx, loc, cv)) {
                        case EResult.Ok<CodeDynamicReg> result ->
                            EResult.ok(DynUtil.regToValue(xx, result.value(), resultType));
                        case EResult.Failed<CodeDynamicReg> result -> result.failedReerr();
                    };
                }
                return EResult.ok(
                        DynUtil.dynamicCastKeepingSource(xx, cv, new TypeSourceInterfaceDynamic(impl.interface_)));
            }
        }
        if (destType.typeAspect(xx, GenTrivialIdentityAspects.ASPECT_IDENTITY).optIsSome()) {
            return switch (DynUtil.valueReg(xx, loc, cv)) {
                case EResult.Ok<CodeDynamicReg> result ->
                    EResult.ok(DynUtil.regToValue(xx, result.value(), GenAspect.dynamicType()));
                case EResult.Failed<CodeDynamicReg> result -> result.failedReerr();
            };
        }
        return EResult.err(loc, "Cannot convert " + typeDesc() + " to " + destType.typeDesc());
    }

    @Override
    public boolean typeIsEqual(ExprContext xx, Type other) {
        return other.typeAspect(xx, identity).optIsSome();
    }

    @Override
    public boolean typeCanCastFrom(ExprContext xx, QExprId loc, Type sourceType) {
        return sourceType.typeAspect(xx, identity).optIsSome()
                || constFormOf(xx, sourceType).optIsSome();
    }

    private Opt<TypeSourceObjectConst> constFormOf(ExprContext xx, Type sourceType) {
        var constOpt = AspectLookup.getMaybe(
                xx,
                sourceType,
                GenTrivialIdentityAspects.TYPE_SOURCE_OBJECT_CONST_IDENTITY,
                TypeSourceObjectConst.class);
        if (constOpt.optIsNone() || !constOpt.optUnwrap().dynamic().identity.equals(identity)) return Opt.none();
        return constOpt;
    }

    @Override
    public EResult<CodeValue> typeCastFrom(ExprContext xx, QExprId loc, CodeValue cv) {
        if (cv.value().optIsNone()) {
            return EResult.err(loc, typeDesc() + "::typeCastFrom: CodeValue has no value");
        }
        var constOpt = constFormOf(xx, cv.value().optUnwrap().valueType());
        if (constOpt.optIsNone()) return EResult.ok(cv);
        return new ConvertSourceObjectConst(constOpt.optUnwrap()).convertToDynamic(xx, loc, cv);
    }

    public static final ExporterRootDelegate DELEGATE = new ExporterRootDelegate() {
        @Override
        public EResult<Artifact> exporterRootDelegateSelfExport(
                ExprContext xx, QExprId loc, Object self, Function<JsonValue, ArtifactBody> makeBody) {
            var dt = MustCast.mustCast(TypeSourceObjectDynamic.class, self);
            var set = dt.set;
            if (set == null) {
                return EResult.err(
                        loc,
                        "TypeTypeSourceObjectConst::exporterRootDelegateSelfExport: object '"
                                + dt.name.optUnwrapOr("(unnamed)")
                                + "' is not attached to a definition set");
            }
            return ArtifactSupport.implExportIndependentArtifact(xx, dt.artifactIdCell, () -> {
                var erb = new Erb(loc);
                var defSetArt = erb.mustEr(ExporterRoot.DEFINITION_SET.artifactExporterExport(xx, loc, set));
                if (defSetArt.optIsNone()) return erb.failed();
                if (dt.underlyingType.optIsNone() || dt.compiledClass.optIsNone()) {
                    throw new AssertionError(
                            "object '" + dt.name.optUnwrapOr("(unnamed)") + "' in a finished set is not compiled");
                }
                var underlyingFinal = dt.underlyingType.optUnwrap();
                var underlyingArt = erb.mustEr(Exporters.exportType(xx, loc, underlyingFinal));
                var methods = new TList<ArtifactDataDefSetMethod>();
                for (var m : dt.methods) {
                    var argT = m.argType;
                    var retT = m.retType;
                    if (argT.optIsNone() || m.compiledBodyCode.optIsNone()) {
                        throw new AssertionError(
                                "object method " + m.key.constKeyToCanonical() + " in a finished set is not compiled");
                    }
                    var argArt = erb.mustEr(Exporters.exportType(xx, loc, argT.optUnwrap()));
                    Opt<Artifact> retArt = Opt.none();
                    if (retT.optIsSome()) {
                        retArt = erb.mustEr(Exporters.exportType(xx, loc, retT.optUnwrap()));
                    }
                    var excT = m.exceptionType;
                    Opt<Artifact> excArt = Opt.none();
                    if (excT.optIsSome()) {
                        excArt = erb.mustEr(Exporters.exportType(xx, loc, excT.optUnwrap()));
                    }
                    var ext = erb.mustEr(ExternalCodec.exportExternals(xx, loc, m.capturedExternals));
                    var methodMetadata = erb.mustEr(TypeMetadata.exportFunction(
                            xx, loc, new TypeMetadata.Share.Cell(m.metadataIdCell), m.display(), argT, retT));
                    if (argArt.optIsNone()
                            || ext.optIsNone()
                            || methodMetadata.optIsNone()
                            || retT.optIsSome() && retArt.optIsNone()
                            || excT.optIsSome() && excArt.optIsNone()) continue;
                    methods.add(new ArtifactDataDefSetMethod(
                            m.key,
                            argArt.optUnwrap(),
                            retArt,
                            excArt,
                            m.jvmMethodName,
                            ext.optUnwrap(),
                            ArtifactExpr.ArtifactQExprId.fromQExprId(m.declaration),
                            m.keyLiteral.optMap(ArtifactExpr.ArtifactQExprId::fromQExprId),
                            methodMetadata.optUnwrap()));
                }
                var ifaceImpls = new TList<ArtifactDataDefSetInterfaceImpl>();
                for (var impl : dt.interfaceImpls) {
                    var ifaceArt =
                            erb.mustEr(Exporters.exportType(xx, loc, new TypeSourceInterfaceDynamic(impl.interface_)));
                    var methodImpls = new TList<ArtifactDataDefSetInterfaceMethodImpl>();
                    for (var mi : impl.methodImpls) {
                        if (mi.compiledBodyCode.optIsNone()) {
                            throw new AssertionError(
                                    "interface method impl " + mi.interfaceMethod.key.constKeyToCanonical()
                                            + " in a finished set is not compiled");
                        }
                        var methodArt = erb.mustEr(Exporters.exportType(
                                xx, loc, new TypeInterfaceMethodDynamic(impl.interface_, mi.interfaceMethod)));
                        var ext = erb.mustEr(ExternalCodec.exportExternals(xx, loc, mi.capturedExternals));
                        if (methodArt.optIsNone() || ext.optIsNone()) continue;
                        methodImpls.add(new ArtifactDataDefSetInterfaceMethodImpl(
                                methodArt.optUnwrap(), mi.jvmMethodName, ext.optUnwrap()));
                    }
                    if (ifaceArt.optIsNone()) continue;
                    ifaceImpls.add(new ArtifactDataDefSetInterfaceImpl(
                            ifaceArt.optUnwrap(),
                            methodImpls,
                            ArtifactExpr.ArtifactQExprId.fromQExprId(impl.declaration)));
                }
                var metadataArt = erb.mustEr(dt.metadataOf().typeMetadataExport(xx, loc));
                if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
                var body = new ArtifactDataDefSetObject(
                        defSetArt.optUnwrap(),
                        set.defSetId,
                        dt.name,
                        dt.identity,
                        dt.state,
                        metadataArt.optUnwrap(),
                        underlyingArt.optUnwrap(),
                        methods,
                        ifaceImpls,
                        dt.binaryName,
                        dt.compiledClass.optMap(ArtifactJavaClassCompiled::fromCompiled),
                        dt.compiledExporterClass.optMap(ArtifactJavaClassCompiled::fromCompiled));
                return EResult.ok(makeBody.apply(ArtifactDataDefSetObjectCodec.toValue(body)));
            });
        }

        @Override
        public EResult<Object> exporterRootDelegateSelfFromArtifactData(
                ExprContext xx, QExprId loc, Opt<ArtifactIdSource> id, JsonValue data) {
            if (id.optIsNone()) {
                return EResult.err(loc, "TypeTypeSourceObjectConst requires an artifact id to deserialize");
            }
            var idValue = id.optUnwrap();
            return ArtifactSupport.implImportIndependentArtifact(
                    xx,
                    loc,
                    idValue,
                    data,
                    (raw) -> {
                        ArtifactDataDefSetObject body;
                        try {
                            body = ArtifactDataDefSetObjectCodec.fromValue(raw);
                        } catch (Json.DeserializationException e) {
                            throw new CacheDamaged("TypeTypeSourceObjectConst type_: failed to parse "
                                    + "ArtifactDataDefSetObject: "
                                    + e.getMessage());
                        }
                        return new Result.Ok<>(body);
                    },
                    (body) -> {
                        var dt = new TypeSourceObjectDynamic(
                                body.defSetId(), body.name(), body.identity(), body.state(), body.binaryName());
                        dt.artifactIdCell.set(idValue);
                        dt.compiledClass = body.compiledClass().optMap(ArtifactJavaClassCompiled::toCompiled);
                        dt.compiledExporterClass =
                                body.compiledExporterClass().optMap(ArtifactJavaClassCompiled::toCompiled);
                        dt.metadataImport(body.metadata());
                        for (var m : body.methods()) {
                            var md = new SourceDataMethodData(
                                    m.key(),
                                    m.jvmMethodName(),
                                    m.declaration().toQExprId(),
                                    m.keyLiteral().optMap(ArtifactExpr.ArtifactQExprId::toQExprId));
                            md.metadataIdCell.set(TypeMetadata.importedId(m.metadata()));
                            dt.methods.add(md);
                        }

                        var deps = new TList<Artifact>();
                        deps.add(body.defSet());
                        deps.add(body.underlyingType());
                        for (var m : body.methods()) {
                            deps.add(m.argType());
                            if (m.retType().optIsSome()) deps.add(m.retType().optUnwrap());
                            if (m.exceptionType().optIsSome())
                                deps.add(m.exceptionType().optUnwrap());
                            for (var ce : m.capturedExternals()) {
                                switch (ce) {
                                    case ArtifactExternal.StageLift artifactExternal ->
                                        deps.add(artifactExternal.sourceTypeArtifact());
                                    case ArtifactExternal.Lowered artifactExternal ->
                                        deps.add(artifactExternal.artifact());
                                    case ArtifactExternal.HostType artifactExternal ->
                                        deps.add(artifactExternal.artifact());
                                    case ArtifactExternal.HostValue artifactExternal ->
                                        deps.add(artifactExternal.artifact());
                                    case ArtifactExternal.ExportedData artifactExternal -> {
                                        deps.add(artifactExternal.artifact());
                                        deps.add(artifactExternal.type());
                                    }
                                    case ArtifactExternal.Graft artifactExternal ->
                                        deps.add(artifactExternal.artifact());
                                    case ArtifactExternal.UniqueRef artifactExternal -> {}
                                    case ArtifactExternal.Loc artifactExternal -> {}
                                    case ArtifactExternal.Origin artifactExternal -> {}
                                }
                            }
                        }
                        for (var impl : body.interfaceImpls()) {
                            deps.add(impl.iface());
                            for (var mi : impl.methodImpls()) {
                                deps.add(mi.interfaceMethod());
                                for (var ce : mi.capturedExternals()) {
                                    switch (ce) {
                                        case ArtifactExternal.StageLift artifactExternal ->
                                            deps.add(artifactExternal.sourceTypeArtifact());
                                        case ArtifactExternal.Lowered artifactExternal ->
                                            deps.add(artifactExternal.artifact());
                                        case ArtifactExternal.HostType artifactExternal ->
                                            deps.add(artifactExternal.artifact());
                                        case ArtifactExternal.HostValue artifactExternal ->
                                            deps.add(artifactExternal.artifact());
                                        case ArtifactExternal.ExportedData artifactExternal -> {
                                            deps.add(artifactExternal.artifact());
                                            deps.add(artifactExternal.type());
                                        }
                                        case ArtifactExternal.Graft artifactExternal ->
                                            deps.add(artifactExternal.artifact());
                                        case ArtifactExternal.UniqueRef artifactExternal -> {}
                                        case ArtifactExternal.Loc artifactExternal -> {}
                                        case ArtifactExternal.Origin artifactExternal -> {}
                                    }
                                }
                            }
                        }
                        ArtifactSupport.ImportIndependentResult.Finalizer fin = (xx2, loc2) -> {
                            var defSetAny = ArtifactSupport.independentFinalizeImportArtifact(xx2, loc2, body.defSet());
                            var defSetVal = switch (defSetAny) {
                                case EResult.Ok<Object> result -> result.value();
                                case EResult.Failed<Object> result ->
                                    throw new IllegalStateException(
                                            "TypeTypeSourceObjectConst::finalizer defSet artifact: "
                                                    + result.failedErrors());
                            };
                            var set = MustCast.mustCast(DefinitionSet.class, defSetVal);
                            dt.initSetReflectively(set);
                            dt.setId = set.defSetId;
                            var underlyingRes = ArtifactSupport.independentFinalizeImportTypeArtifact(
                                    xx2, loc2, body.underlyingType());
                            var underlyingVal = switch (underlyingRes) {
                                case EResult.Ok<Type> result -> result.value();
                                case EResult.Failed<Type> result ->
                                    throw new IllegalStateException(
                                            "TypeTypeSourceObjectConst::finalizer underlying type: "
                                                    + result.failedErrors());
                            };
                            dt.underlyingType = Opt.some(underlyingVal);
                            var bodyMethodsIt = body.methods().iterator();
                            for (var md : dt.methods) {
                                var sm = bodyMethodsIt.next();
                                var argRes =
                                        ArtifactSupport.independentFinalizeImportTypeArtifact(xx2, loc2, sm.argType());
                                var argVal = switch (argRes) {
                                    case EResult.Ok<Type> result -> result.value();
                                    case EResult.Failed<Type> result ->
                                        throw new IllegalStateException(
                                                "TypeTypeSourceObjectConst::finalizer method arg type: "
                                                        + result.failedErrors());
                                };
                                md.argType = Opt.some(argVal);
                                if (sm.retType().optIsSome()) {
                                    var retRes = ArtifactSupport.independentFinalizeImportTypeArtifact(
                                            xx2, loc2, sm.retType().optUnwrap());
                                    var retVal = switch (retRes) {
                                        case EResult.Ok<Type> result -> result.value();
                                        case EResult.Failed<Type> result ->
                                            throw new IllegalStateException(
                                                    "TypeTypeSourceObjectConst::finalizer method ret type: "
                                                            + result.failedErrors());
                                    };
                                    md.retType = Opt.some(retVal);
                                }
                                if (sm.exceptionType().optIsSome()) {
                                    var excRes = ArtifactSupport.independentFinalizeImportTypeArtifact(
                                            xx2, loc2, sm.exceptionType().optUnwrap());
                                    var excVal = switch (excRes) {
                                        case EResult.Ok<Type> result -> result.value();
                                        case EResult.Failed<Type> result ->
                                            throw new IllegalStateException(
                                                    "TypeTypeSourceObjectConst::finalizer method exception type: "
                                                            + result.failedErrors());
                                    };
                                    md.exceptionType = Opt.some(excVal);
                                }
                                var extRes = ExternalCodec.importExternals(xx2, loc2, sm.capturedExternals());
                                var extVal = switch (extRes) {
                                    case EResult.Ok<TList<EvalContext.ExternalEntry>> result -> result.value();
                                    case EResult.Failed<TList<EvalContext.ExternalEntry>> result ->
                                        throw new IllegalStateException(
                                                "TypeTypeSourceObjectConst::finalizer method externals: "
                                                        + result.failedErrors());
                                };
                                md.capturedExternals.addAll(extVal);
                            }
                            for (var impl : body.interfaceImpls()) {
                                var ifaceAny =
                                        ArtifactSupport.independentFinalizeImportArtifact(xx2, loc2, impl.iface());
                                var ifaceVal = switch (ifaceAny) {
                                    case EResult.Ok<Object> result -> result.value();
                                    case EResult.Failed<Object> result ->
                                        throw new IllegalStateException(
                                                "TypeTypeSourceObjectConst::finalizer iface artifact: "
                                                        + result.failedErrors());
                                };
                                var iface = MustCast.mustCast(TypeSourceInterfaceDynamic.class, ifaceVal)
                                        .cell();
                                var implData = new SourceObjectInterfaceImplData(
                                        iface, impl.declaration().toQExprId());
                                for (var mi : impl.methodImpls()) {
                                    var methodAny = ArtifactSupport.independentFinalizeImportArtifact(
                                            xx2, loc2, mi.interfaceMethod());
                                    var methodVal = switch (methodAny) {
                                        case EResult.Ok<Object> result -> result.value();
                                        case EResult.Failed<Object> result ->
                                            throw new IllegalStateException(
                                                    "TypeTypeSourceObjectConst::finalizer iface method artifact: "
                                                            + result.failedErrors());
                                    };
                                    var mid = new SourceObjectInterfaceMethodImplData(
                                            MustCast.mustCast(TypeInterfaceMethodDynamic.class, methodVal)
                                                    .method(),
                                            mi.jvmMethodName(),
                                            implData.declaration);
                                    var extRes = ExternalCodec.importExternals(xx2, loc2, mi.capturedExternals());
                                    var extVal = switch (extRes) {
                                        case EResult.Ok<TList<EvalContext.ExternalEntry>> result -> result.value();
                                        case EResult.Failed<TList<EvalContext.ExternalEntry>> result ->
                                            throw new IllegalStateException(
                                                    "TypeTypeSourceObjectConst::finalizer iface method externals: "
                                                            + result.failedErrors());
                                    };
                                    mid.capturedExternals.addAll(extVal);
                                    implData.methodImpls.add(mid);
                                }
                                dt.interfaceImpls.add(implData);
                            }
                            dt.compiledStaticFieldValues = Opt.some(SourceObjectEmitter.rebuildStaticFieldValues(dt));
                            return dt;
                        };
                        return new Result.Ok<>(new ArtifactSupport.ImportIndependentResult(Opt.some(dt), deps, fin));
                    });
        }
    };

    @Override
    public EResult<Type> typeMerge(ExprContext xx, QExprId loc, TList<Type> others) {
        return Type.typeMergeDefault(xx, loc, this, others);
    }
}
