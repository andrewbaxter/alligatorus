package compilerxyz.main.eval.value.source_union;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.ArtifactBody;
import compilerxyz.main.artifact.ArtifactExporter;
import compilerxyz.main.artifact.ArtifactIdSource;
import compilerxyz.main.artifact.ArtifactSupport;
import compilerxyz.main.artifact.ArtifactSupport.ArtifactIdHolder;
import compilerxyz.main.artifact.ExporterRoot;
import compilerxyz.main.artifact.ExporterRootDelegate;
import compilerxyz.main.artifact.Exporters;
import compilerxyz.main.eval.ArtifactExpr;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.DefinitionSet;
import compilerxyz.main.eval.DefinitionSetClassLoader;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.TypeMetadata;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.eval.aspect.Aspect;
import compilerxyz.main.eval.aspect.AspectBindDynamicDefault;
import compilerxyz.main.eval.aspect.AspectConsumeDynamicObject;
import compilerxyz.main.eval.aspect.AspectDynamicFixed;
import compilerxyz.main.eval.aspect.AspectElementUseDynamicDefault;
import compilerxyz.main.eval.aspect.AspectLiftLookup;
import compilerxyz.main.eval.aspect.AspectReferenceDynamicObject;
import compilerxyz.main.eval.dynamic.ArtifactJavaClassCompiled;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JavaInternalName;
import compilerxyz.main.eval.dynamic.JvmConstants;
import compilerxyz.main.eval.dynamic.SourceUnionEmitter;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.eval.value.ValueDynamic;
import compilerxyz.main.gen.GenAspectArtifact;
import compilerxyz.main.gen.GenAspectBind;
import compilerxyz.main.gen.GenAspectBindDynamic;
import compilerxyz.main.gen.GenAspectConsumeDynamic;
import compilerxyz.main.gen.GenAspectDynamic;
import compilerxyz.main.gen.GenAspectDynamicConst;
import compilerxyz.main.gen.GenAspectElementUseDynamic;
import compilerxyz.main.gen.GenAspectFieldUseDynamic;
import compilerxyz.main.gen.GenAspectInitialBind;
import compilerxyz.main.gen.GenAspectLift;
import compilerxyz.main.gen.GenAspectMetadata;
import compilerxyz.main.gen.GenAspectReference;
import compilerxyz.main.gen.GenAspectSet;
import compilerxyz.main.gen.GenAspectState;
import compilerxyz.main.gen.GenAspectUnion;
import compilerxyz.main.gen.GenTrivialIdentityAspects;
import compilerxyz.main.gen.GenType;
import compilerxyz.main.gen.Value;
import compilerxyz.main.gen.codec.ArtifactDataSourceUnionCodec;
import compilerxyz.main.langhelp.CacheDamaged;
import compilerxyz.main.safejson.Json;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.prelude.annotations.BuiltinLight;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import java.util.function.Function;

@BuiltinLight(uniqueId = 6021L)
public final class TypeSourceUnionDynamic implements Aspect, Type {

    @SuppressWarnings("NullAway.Init")
    public final DefinitionSet set;

    public final String baseBinaryName;

    public final Unique identity;

    public Unique state;
    public final TList<SourceUnionVariant> variants;
    public final TList<Integer> active;
    public final ArtifactIdHolder artifactIdCell;
    public final SourceUnionCompiled compiled;
    private Opt<TypeMetadata> metadata = Opt.none();

    public TypeMetadata metadataOf() {
        if (metadata.optIsNone()) {
            var fields = new TList<TypeMetadata.Field>(active.size());
            for (var index : active) {
                var variant = variants.get(index);
                fields.add(new TypeMetadata.Field(
                        variant.tag,
                        variant.type.typeDesc(),
                        Opt.some(new TypeMetadata.Nested.OfType(variant.type)),
                        variant.keyLiteral));
            }
            metadata = Opt.some(TypeMetadata.shared(new TypeMetadata.Content.TypeUnion(typeDesc(), fields)));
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

    public TypeSourceUnionDynamic(DefinitionSet set, Unique identity, Unique state, String baseBinaryName) {
        this.set = set;
        this.baseBinaryName = baseBinaryName;
        this.identity = identity;
        this.state = state;
        this.variants = new TList<>();
        this.active = new TList<>();
        this.artifactIdCell = new ArtifactIdHolder();
        this.compiled = new SourceUnionCompiled();
    }

    @SuppressWarnings("NullAway")
    public TypeSourceUnionDynamic(Unique identity, Unique state, String baseBinaryName) {
        this.set = (DefinitionSet) null;
        this.baseBinaryName = baseBinaryName;
        this.identity = identity;
        this.state = state;
        this.variants = new TList<>();
        this.active = new TList<>();
        this.artifactIdCell = new ArtifactIdHolder();
        this.compiled = new SourceUnionCompiled();
    }

    private TypeSourceUnionDynamic(TypeSourceUnionDynamic base, TList<Integer> active) {
        this.set = base.set;
        this.baseBinaryName = base.baseBinaryName;
        this.identity = base.identity;
        this.state = base.state;
        this.variants = base.variants;
        this.active = active;
        this.artifactIdCell = base.artifactIdCell;
        this.compiled = base.compiled;
    }

    private Opt<SourceUnionConstructor> constructorInstance = Opt.none();

    public EResult<SourceUnionConstructor> constructor(ExprContext xx, QExprId loc) {
        if (constructorInstance.optIsSome()) return EResult.ok(constructorInstance.optUnwrap());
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
            var cls = Class.forName(SourceUnionEmitter.constructorBinaryNameFor(baseBinaryName), true, loader);
            instance = cls.getDeclaredConstructor().newInstance();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(
                    "TypeSourceUnionDynamic::constructor: emitted constructor of " + baseBinaryName + " failed to load",
                    e);
        }
        constructorInstance = Opt.some(MustCast.mustCast(SourceUnionConstructor.class, instance));
        return EResult.ok(constructorInstance.optUnwrap());
    }

    public TypeSourceUnionDynamic withActiveVariants(TList<Integer> newActive) {
        var normalized = new TList<Integer>(newActive.size());
        for (var i : newActive) {
            if (!normalized.contains(i)) normalized.add(i);
        }
        normalized.sort(Integer::compareTo);
        return new TypeSourceUnionDynamic(this, normalized);
    }

    public void initSetReflectively(DefinitionSet set) {
        try {
            var f = TypeSourceUnionDynamic.class.getDeclaredField("set");
            f.setAccessible(true);
            f.set(this, set);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(
                    "TypeSourceUnionDynamic.initSetReflectively: failed to write final 'set' field", e);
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
        if (active.size() == variants.size()) {
            return "union_dyn";
        }
        var sb = new StringBuilder("union_dyn(");
        var first = true;
        for (var i : active) {
            if (!first) sb.append("|");
            first = false;
            sb.append(variants.get(i).tag.constKeyToCanonical());
        }
        sb.append(")");
        return sb.toString();
    }

    @Override
    public Opt<ArtifactExporter> typeArtifactExporter(ExprContext xx) {
        return Opt.some(ExporterRoot.SOURCE_UNION_DYNAMIC);
    }

    @Override
    public Opt<Aspect> typeAspect(ExprContext xx, Unique key) {
        if (key.equals(GenAspectInitialBind.AspectId)) {
            return Opt.some(new AspectInitialBindSourceUnionDynamic(this));
        }
        if (key.equals(GenAspectUnion.AspectId)) {
            return Opt.some(new AspectUnionSourceUnionDynamic(this));
        }
        if (key.equals(GenAspectMetadata.AspectId)) {
            return Opt.some(new AspectMetadataSourceUnionDynamic(this));
        }
        if (key.equals(GenAspectState.AspectId)) {
            return Opt.some(new AspectStateSourceUnionDynamic(this));
        }
        if (key.equals(GenAspectSet.AspectId)) {
            return Opt.some(new AspectSetSourceUnionDynamic(this));
        }
        if (key.equals(GenAspectReference.AspectId)) {
            return Opt.some(new AspectReferenceDynamicObject(this));
        }
        if (key.equals(GenAspectConsumeDynamic.AspectId)) {
            return Opt.some(AspectConsumeDynamicObject.INSTANCE);
        }
        if (key.equals(GenAspectDynamic.AspectId)) {
            return Opt.some(new AspectDynamicFixed(JavaDataDescriptor.fromInternalName(JvmConstants.INTNAME_OBJECT)));
        }
        if (key.equals(GenAspectBindDynamic.AspectId)) {
            return Opt.some(AspectBindDynamicDefault.INSTANCE);
        }
        if (key.equals(GenAspectBind.AspectId)) {
            return Opt.some(new AspectBindSourceUnionDynamic(this));
        }
        if (key.equals(GenAspectFieldUseDynamic.AspectId)) {
            return Opt.some(new AspectFieldUseDynamicSourceUnionDynamic(this));
        }
        if (key.equals(GenAspectElementUseDynamic.AspectId)) {
            return Opt.some(new AspectElementUseDynamicDefault(this));
        }
        if (key.equals(GenAspectDynamicConst.AspectId)) {
            return Opt.some(new AspectDynamicConstSourceUnionDynamic(this));
        }
        if (key.equals(GenAspectArtifact.AspectId)) {
            return GenAspectArtifact.getMaybe(xx, TypeForms.constForm(xx, this)).optMap(a -> a);
        }
        if (key.equals(GenAspectLift.AspectId)) {
            var liftable = AspectLiftLookup.nominalLiftable(xx, identity, () -> {
                for (var v : variants) {
                    if (GenAspectLift.getMaybe(xx, TypeForms.registerForm(xx, v.type))
                            .optIsNone()) return false;
                }
                return true;
            });
            if (!liftable) return Opt.none();
            return Opt.some(new AspectLiftSourceUnionDynamic(this));
        }
        if (key.equals(identity) || key.equals(GenTrivialIdentityAspects.TYPE_SOURCE_UNION_DYNAMIC_IDENTITY)) {
            return Opt.some(this);
        }
        return Opt.none();
    }

    JavaInternalName variantInternal(int variantIndex) {
        return JavaInternalName.of(SourceUnionEmitter.variantBinaryNameFor(baseBinaryName, variantIndex)
                .replace('.', '/'));
    }

    @Override
    public EResult<CodeValue> typeCastFrom(ExprContext xx, QExprId loc, CodeValue cv) {
        return EResult.ok(retype(cv, this));
    }

    @Override
    public boolean typeIsEqual(ExprContext xx, Type other) {
        return other.typeAspect(xx, identity).optIsSome();
    }

    @Override
    public boolean typeCanCastFrom(ExprContext xx, QExprId loc, Type sourceType) {
        return sourceType.typeAspect(xx, identity).optIsSome();
    }

    @Override
    public boolean typeCanCastTo(ExprContext xx, QExprId loc, Type destType) {
        return destType.typeAspect(xx, identity).optIsSome();
    }

    @Override
    public EResult<CodeValue> typeCastTo(ExprContext xx, QExprId loc, CodeValue cv, Type destType) {
        return EResult.ok(retype(cv, destType));
    }

    private static CodeValue retype(CodeValue cv, Type dest) {
        var vd = MustCast.mustCast(ValueDynamic.class, cv.value().optUnwrap().valueUnderlying());
        return new CodeValue(cv.code(), EvalOutcome.ofValue(new ValueDynamic(vd.source(), dest)));
    }

    public static final ExporterRootDelegate DELEGATE = new ExporterRootDelegate() {
        @Override
        public EResult<Artifact> exporterRootDelegateSelfExport(
                ExprContext xx, QExprId loc, Object self, Function<JsonValue, ArtifactBody> makeBody) {
            var tu = MustCast.mustCast(TypeSourceUnionDynamic.class, self);
            var set = tu.set;
            if (set == null) {
                return EResult.err(
                        loc,
                        "TypeSourceUnionDynamic::exporterRootDelegateSelfExport: union not attached to a"
                                + " definition set");
            }
            return ArtifactSupport.implExportIndependentArtifact(xx, tu.artifactIdCell, () -> {
                var erb = new Erb(loc);
                var defSetArt = erb.mustEr(ExporterRoot.DEFINITION_SET.artifactExporterExport(xx, loc, set));
                var variantsOut = new TList<ArtifactDataSourceUnionVariant>();
                for (var v : tu.variants) {
                    var tArt = erb.mustEr(Exporters.exportType(xx, loc, v.type));
                    if (tArt.optIsSome()) {
                        variantsOut.add(new ArtifactDataSourceUnionVariant(
                                v.tag,
                                tArt.optUnwrap(),
                                v.keyLiteral.optMap(ArtifactExpr.ArtifactQExprId::fromQExprId)));
                    }
                }
                var metadataArt = erb.mustEr(tu.metadataOf().typeMetadataExport(xx, loc));
                if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
                var body = new ArtifactDataSourceUnion(
                        defSetArt.optUnwrap(),
                        set.defSetId,
                        tu.identity,
                        tu.state,
                        metadataArt.optUnwrap(),
                        variantsOut,
                        tu.baseBinaryName,
                        tu.compiled.base.optMap(ArtifactJavaClassCompiled::fromCompiled),
                        tu.compiled.variants.optMap(ArtifactJavaClassCompiled::fromCompiledList),
                        tu.compiled.constructor.optMap(ArtifactJavaClassCompiled::fromCompiled));
                return EResult.ok(makeBody.apply(ArtifactDataSourceUnionCodec.toValue(body)));
            });
        }

        @Override
        public EResult<Object> exporterRootDelegateSelfFromArtifactData(
                ExprContext xx, QExprId loc, Opt<ArtifactIdSource> id, JsonValue data) {
            if (id.optIsNone()) {
                return EResult.err(loc, "TypeSourceUnionDynamic requires an artifact id to deserialize");
            }
            var idValue = id.optUnwrap();
            return ArtifactSupport.implImportIndependentArtifact(
                    xx,
                    loc,
                    idValue,
                    data,
                    (raw) -> {
                        ArtifactDataSourceUnion body;
                        try {
                            body = ArtifactDataSourceUnionCodec.fromValue(raw);
                        } catch (Json.DeserializationException e) {
                            throw new CacheDamaged("TypeSourceUnionDynamic data: failed to parse "
                                    + "ArtifactDataSourceUnion: " + e.getMessage());
                        }
                        return new Result.Ok<>(body);
                    },
                    (body) -> {
                        var tu = new TypeSourceUnionDynamic(body.identity(), body.state(), body.baseBinaryName());
                        tu.artifactIdCell.set(idValue);
                        tu.compiled.base = body.compiledBase().optMap(ArtifactJavaClassCompiled::toCompiled);
                        tu.compiled.variants =
                                body.compiledVariants().optMap(ArtifactJavaClassCompiled::toCompiledList);
                        tu.compiled.constructor =
                                body.compiledConstructor().optMap(ArtifactJavaClassCompiled::toCompiled);
                        tu.metadataImport(body.metadata());
                        for (var v : body.variants()) {
                            tu.active.add(tu.variants.size());
                            tu.variants.add(new SourceUnionVariant(
                                    v.tag(),
                                    GenType.dynamicType(),
                                    v.keyLiteral().optMap(ArtifactExpr.ArtifactQExprId::toQExprId)));
                        }
                        var deps = new TList<Artifact>();
                        deps.add(body.defSet());
                        for (var v : body.variants()) deps.add(v.type());
                        ArtifactSupport.ImportIndependentResult.Finalizer fin = (xx2, loc2) -> {
                            var defSetAny = ArtifactSupport.independentFinalizeImportArtifact(xx2, loc2, body.defSet());
                            var defSetVal = switch (defSetAny) {
                                case EResult.Ok<Object> result -> result.value();
                                case EResult.Failed<Object> result ->
                                    throw new IllegalStateException(
                                            "TypeSourceUnionDynamic::finalizer defSet artifact: "
                                                    + result.failedErrors());
                            };
                            var set = MustCast.mustCast(DefinitionSet.class, defSetVal);
                            tu.initSetReflectively(set);
                            var variantsIt = body.variants().iterator();
                            for (int i = 0; i < tu.variants.size(); i++) {
                                var v = tu.variants.get(i);
                                var artV = variantsIt.next();
                                var tRes =
                                        ArtifactSupport.independentFinalizeImportTypeArtifact(xx2, loc2, artV.type());
                                var tVal = switch (tRes) {
                                    case EResult.Ok<Type> result -> result.value();
                                    case EResult.Failed<Type> result ->
                                        throw new IllegalStateException(
                                                "TypeSourceUnionDynamic::finalizer variant type: "
                                                        + result.failedErrors());
                                };
                                tu.variants.set(i, new SourceUnionVariant(v.tag, tVal, v.keyLiteral));
                            }
                            return tu;
                        };
                        return new Result.Ok<>(new ArtifactSupport.ImportIndependentResult(Opt.some(tu), deps, fin));
                    });
        }
    };

    @Override
    public EResult<Type> typeMerge(ExprContext xx, QExprId loc, TList<Type> others) {
        return Type.typeMergeDefault(xx, loc, this, others);
    }
}
