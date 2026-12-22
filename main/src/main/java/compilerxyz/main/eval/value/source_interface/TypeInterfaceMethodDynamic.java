package compilerxyz.main.eval.value.source_interface;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.ArtifactBody;
import compilerxyz.main.artifact.ArtifactExporter;
import compilerxyz.main.artifact.ArtifactIdSource;
import compilerxyz.main.artifact.ArtifactSupport;
import compilerxyz.main.artifact.ExporterRoot;
import compilerxyz.main.artifact.ExporterRootDelegate;
import compilerxyz.main.artifact.Exporters;
import compilerxyz.main.eval.ArtifactExpr;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.TypeMetadata;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.eval.aspect.Aspect;
import compilerxyz.main.eval.aspect.AspectBindConstValue;
import compilerxyz.main.eval.aspect.AspectLookup;
import compilerxyz.main.gen.GenAspectBind;
import compilerxyz.main.gen.GenAspectFunction;
import compilerxyz.main.gen.GenAspectMetadata;
import compilerxyz.main.gen.GenBuiltinInterfaces;
import compilerxyz.main.gen.GenTrivialIdentityAspects;
import compilerxyz.main.gen.Value;
import compilerxyz.main.gen.codec.ArtifactDataDefSetInterfaceMethodCodec;
import compilerxyz.main.langhelp.CacheDamaged;
import compilerxyz.main.safejson.Json;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.prelude.annotations.BuiltinLight;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import java.util.function.Function;

@BuiltinLight(uniqueId = 6136L)
public record TypeInterfaceMethodDynamic(InterfaceCell iface, InterfaceMethodData method) implements Aspect, Type {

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
        return "interface method " + method.key.constKeyToCanonical();
    }

    @Override
    public Opt<Aspect> typeAspect(ExprContext xx, Unique key) {
        if (key.equals(GenAspectMetadata.AspectId)) {
            return Opt.some(new AspectMetadataInterfaceMethodDynamic(this));
        }
        if (key.equals(GenAspectBind.AspectId)) {
            return Opt.some(AspectBindConstValue.INSTANCE);
        }
        if (key.equals(GenTrivialIdentityAspects.TYPE_INTERFACE_METHOD_DYNAMIC_IDENTITY)) {
            return Opt.some(this);
        }
        if (key.equals(GenAspectFunction.AspectId)) {
            return Opt.some(new AspectFunctionInterfaceMethodDynamic(this));
        }
        return Opt.none();
    }

    @Override
    public EResult<CodeValue> typeCastFrom(ExprContext xx, QExprId loc, CodeValue cv) {
        throw new UnsupportedOperationException(
                getClass().getSimpleName() + "::typeCastFrom unreachable (typeCanCastFrom returned false)");
    }

    @Override
    public boolean typeIsEqual(ExprContext xx, Type other) {
        var oOpt = AspectLookup.getMaybe(
                xx,
                other,
                GenTrivialIdentityAspects.TYPE_INTERFACE_METHOD_DYNAMIC_IDENTITY,
                TypeInterfaceMethodDynamic.class);
        return oOpt.optIsSome()
                && iface.identity.equals(oOpt.optUnwrap().iface.identity)
                && method.key.equals(oOpt.optUnwrap().method.key);
    }

    @Override
    public boolean typeCanCastFrom(ExprContext xx, QExprId loc, Type sourceType) {
        return false;
    }

    @Override
    public boolean typeCanCastTo(ExprContext xx, QExprId loc, Type destType) {
        return false;
    }

    @Override
    public EResult<CodeValue> typeCastTo(ExprContext xx, QExprId loc, CodeValue cv, Type destType) {
        throw new UnsupportedOperationException(
                getClass().getSimpleName() + "::typeCastTo unreachable (typeCanCastTo returned false)");
    }

    @Override
    public Opt<ArtifactExporter> typeArtifactExporter(ExprContext xx) {
        return Opt.some(ExporterRoot.SOURCE_INTERFACE_METHOD);
    }

    public static final ExporterRootDelegate DELEGATE = new ExporterRootDelegate() {
        @Override
        public EResult<Artifact> exporterRootDelegateSelfExport(
                ExprContext xx, QExprId loc, Object self, Function<JsonValue, ArtifactBody> makeBody) {
            var ref = MustCast.mustCast(TypeInterfaceMethodDynamic.class, self);
            var iface = ref.iface;
            var method = ref.method;
            if (iface.set.optIsNone()) {
                var body = new ArtifactDataDefSetInterfaceMethod.Builtin(iface.identity, method.key);
                return EResult.ok(
                        new Artifact.Inline(makeBody.apply(ArtifactDataDefSetInterfaceMethodCodec.toValue(body))));
            }
            return ArtifactSupport.implExportIndependentArtifact(xx, method.artifactIdCell, () -> {
                var erb = new Erb(loc);
                var ifaceArt = erb.mustEr(Exporters.exportType(xx, loc, new TypeSourceInterfaceDynamic(iface)));
                var argArt = erb.mustEr(Exporters.exportType(xx, loc, method.argType));
                Opt<Artifact> retArt = Opt.none();
                if (method.retType.optIsSome()) {
                    retArt = erb.mustEr(Exporters.exportType(xx, loc, method.retType.optUnwrap()));
                }
                Opt<Artifact> excArt = Opt.none();
                if (method.exceptionType.optIsSome()) {
                    excArt = erb.mustEr(Exporters.exportType(xx, loc, method.exceptionType.optUnwrap()));
                }
                var metadataArt = erb.mustEr(TypeMetadata.exportFunction(
                        xx,
                        loc,
                        new TypeMetadata.Share.Cell(method.metadataIdCell),
                        ref.typeDesc(),
                        Opt.some(method.argType),
                        method.retType));
                if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
                var body = new ArtifactDataDefSetInterfaceMethod.User(
                        ifaceArt.optUnwrap(),
                        method.key,
                        method.jvmName,
                        argArt.optUnwrap(),
                        retArt,
                        excArt,
                        method.site.optUnwrap(),
                        method.keyLiteral.optMap(ArtifactExpr.ArtifactQExprId::fromQExprId),
                        metadataArt.optUnwrap());
                return EResult.ok(makeBody.apply(ArtifactDataDefSetInterfaceMethodCodec.toValue(body)));
            });
        }

        @Override
        public EResult<Object> exporterRootDelegateSelfFromArtifactData(
                ExprContext xx, QExprId loc, Opt<ArtifactIdSource> id, JsonValue data) {
            ArtifactDataDefSetInterfaceMethod body;
            try {
                body = ArtifactDataDefSetInterfaceMethodCodec.fromValue(data);
            } catch (Json.DeserializationException e) {
                throw new CacheDamaged(
                        "TypeInterfaceMethodDynamic data: failed to parse ArtifactDataDefSetInterfaceMethod: "
                                + e.getMessage());
            }
            return switch (body) {
                case ArtifactDataDefSetInterfaceMethod.Builtin artifactDataDefSetInterfaceMethod -> {
                    if (id.optIsSome()) {
                        yield EResult.err(
                                loc, "TypeInterfaceMethodDynamic: builtin interface method carries an artifact id");
                    }
                    var builtinData = GenBuiltinInterfaces.byIdentity(artifactDataDefSetInterfaceMethod.iface());
                    if (builtinData.optIsNone()) {
                        yield EResult.err(
                                loc,
                                "TypeInterfaceMethodDynamic: unknown builtin interface "
                                        + artifactDataDefSetInterfaceMethod.iface());
                    }
                    var cell = InterfaceCell.ofBuiltin(builtinData.optUnwrap());
                    for (var m : builtinData.optUnwrap().methods) {
                        if (m.key.equals(artifactDataDefSetInterfaceMethod.key())) {
                            yield EResult.ok(new TypeInterfaceMethodDynamic(cell, m));
                        }
                    }
                    throw new IllegalStateException("TypeInterfaceMethodDynamic: builtin interface "
                            + artifactDataDefSetInterfaceMethod.iface() + " has no method "
                            + artifactDataDefSetInterfaceMethod.key().constKeyToCanonical());
                }
                case ArtifactDataDefSetInterfaceMethod.User artifactDataDefSetInterfaceMethod -> {
                    if (id.optIsNone()) {
                        yield EResult.err(
                                loc, "TypeInterfaceMethodDynamic: source interface method requires an artifact id");
                    }
                    var idValue = id.optUnwrap();
                    yield ArtifactSupport.implImportIndependentArtifact(
                            xx,
                            loc,
                            idValue,
                            data,
                            (raw) -> new Result.Ok<>(artifactDataDefSetInterfaceMethod),
                            (user) -> {
                                var deps = new TList<Artifact>();
                                deps.add(user.iface());
                                deps.add(user.argType());
                                if (user.retType().optIsSome())
                                    deps.add(user.retType().optUnwrap());
                                if (user.exceptionType().optIsSome())
                                    deps.add(user.exceptionType().optUnwrap());
                                ArtifactSupport.ImportIndependentResult.Finalizer fin = (xx2, loc2) -> {
                                    var ifaceAny =
                                            ArtifactSupport.independentFinalizeImportArtifact(xx2, loc2, user.iface());
                                    var ifaceVal = switch (ifaceAny) {
                                        case EResult.Ok<Object> result -> result.value();
                                        case EResult.Failed<Object> result ->
                                            throw new IllegalStateException(
                                                    "TypeInterfaceMethodDynamic::finalizer iface: "
                                                            + result.failedErrors());
                                    };
                                    var cell = MustCast.mustCast(TypeSourceInterfaceDynamic.class, ifaceVal)
                                            .cell();
                                    var argRes = ArtifactSupport.independentFinalizeImportTypeArtifact(
                                            xx2, loc2, user.argType());
                                    var argVal = switch (argRes) {
                                        case EResult.Ok<Type> result -> result.value();
                                        case EResult.Failed<Type> result ->
                                            throw new IllegalStateException(
                                                    "TypeInterfaceMethodDynamic::finalizer arg: "
                                                            + result.failedErrors());
                                    };
                                    Opt<Type> retVal = Opt.none();
                                    if (user.retType().optIsSome()) {
                                        var retRes = ArtifactSupport.independentFinalizeImportTypeArtifact(
                                                xx2, loc2, user.retType().optUnwrap());
                                        retVal = Opt.some(
                                                switch (retRes) {
                                                    case EResult.Ok<Type> result -> result.value();
                                                    case EResult.Failed<Type> result ->
                                                        throw new IllegalStateException(
                                                                "TypeInterfaceMethodDynamic::finalizer ret: "
                                                                        + result.failedErrors());
                                                });
                                    }
                                    Opt<Type> excVal = Opt.none();
                                    if (user.exceptionType().optIsSome()) {
                                        var excRes = ArtifactSupport.independentFinalizeImportTypeArtifact(
                                                xx2, loc2, user.exceptionType().optUnwrap());
                                        excVal = Opt.some(
                                                switch (excRes) {
                                                    case EResult.Ok<Type> result -> result.value();
                                                    case EResult.Failed<Type> result ->
                                                        throw new IllegalStateException(
                                                                "TypeInterfaceMethodDynamic::finalizer exception type: "
                                                                        + result.failedErrors());
                                                });
                                    }
                                    var metadataCell = new ArtifactSupport.ArtifactIdHolder();
                                    metadataCell.set(TypeMetadata.importedId(user.metadata()));
                                    var method = new InterfaceMethodData(
                                            user.key(),
                                            argVal,
                                            retVal,
                                            excVal,
                                            user.jvmName(),
                                            InterfaceMethodData.deriveDescriptor(xx2, argVal, retVal),
                                            Opt.some(user.site()),
                                            user.keyLiteral().optMap(ArtifactExpr.ArtifactQExprId::toQExprId),
                                            metadataCell);
                                    method.artifactIdCell.set(idValue);
                                    return new TypeInterfaceMethodDynamic(cell, method);
                                };
                                return new Result.Ok<>(
                                        new ArtifactSupport.ImportIndependentResult(Opt.none(), deps, fin));
                            });
                }
            };
        }
    };

    @Override
    public EResult<Type> typeMerge(ExprContext xx, QExprId loc, TList<Type> others) {
        return Type.typeMergeDefault(xx, loc, this, others);
    }
}
