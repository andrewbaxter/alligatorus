package compilerxyz.main.eval.value.source_function;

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
import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.DefinitionSet;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.EvalContext;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.TypeMetadata;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.eval.aspect.Aspect;
import compilerxyz.main.eval.aspect.AspectLookup;
import compilerxyz.main.eval.aspect.PostDeserializeIdentity;
import compilerxyz.main.eval.dynamic.DefSetFunctionsClass;
import compilerxyz.main.eval.dynamic.DefSetFunctionsEmitter;
import compilerxyz.main.gen.Binding;
import compilerxyz.main.gen.BindingSetter;
import compilerxyz.main.gen.GenAspectArtifact;
import compilerxyz.main.gen.GenAspectBind;
import compilerxyz.main.gen.GenAspectFunction;
import compilerxyz.main.gen.GenAspectMetadata;
import compilerxyz.main.gen.GenAspectPostDeserialize;
import compilerxyz.main.gen.GenAspectType;
import compilerxyz.main.gen.GenTrivialIdentityAspects;
import compilerxyz.main.gen.Value;
import compilerxyz.main.gen.codec.ArtifactDataDefSetFunctionCodec;
import compilerxyz.main.langhelp.CacheDamaged;
import compilerxyz.main.safejson.Json;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.prelude.annotations.BuiltinLight;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import java.util.function.Function;

@BuiltinLight(uniqueId = 6022L)
public record TypeSourceFunctionConst(SourceFunctionData data) implements Aspect, Type {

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
        return data.description.optUnwrapOr("definition_set_function");
    }

    @Override
    public Opt<Aspect> typeAspect(ExprContext xx, Unique key) {
        if (key.equals(GenAspectMetadata.AspectId)) {
            return Opt.some(new AspectMetadataSourceFunctionConst(this));
        }
        if (key.equals(GenTrivialIdentityAspects.TYPE_SOURCE_FUNCTION_CONST_IDENTITY)) {
            return Opt.some(this);
        }
        if (key.equals(GenAspectType.AspectId)) {
            return Opt.some(new AspectTypeSourceFunctionConst(this));
        }
        if (key.equals(GenAspectFunction.AspectId)) {
            return Opt.some(new AspectFunctionSourceFunctionConst(this));
        }
        if (key.equals(GenAspectBind.AspectId)) {
            return Opt.some(AspectBindSourceFunctionConst.INSTANCE);
        }
        if (key.equals(GenAspectArtifact.AspectId)) {
            return Opt.some(AspectArtifactSourceFunctionConst.INSTANCE);
        }
        if (key.equals(GenAspectFunction.AspectId)) {
            return Opt.some(this);
        }
        if (key.equals(GenAspectPostDeserialize.AspectId)) {
            return Opt.some(PostDeserializeIdentity.INSTANCE);
        }
        return Opt.none();
    }

    public static final ExporterRootDelegate DELEGATE = new ExporterRootDelegate() {
        @Override
        public EResult<Artifact> exporterRootDelegateSelfExport(
                ExprContext xx, QExprId loc, Object self, Function<JsonValue, ArtifactBody> makeBody) {
            var fc = MustCast.mustCast(TypeSourceFunctionConst.class, self);
            var data = fc.data;
            var set = data.set;
            if (set == null) {
                return EResult.err(
                        loc,
                        "TypeSourceFunctionConst::exporterRootDelegateSelfExport: function '"
                                + data.name.optUnwrapOr("(unnamed)")
                                + "' is not attached to a definition set");
            }
            return ArtifactSupport.implExportIndependentArtifact(xx, data.artifactIdCell, () -> {
                var erb = new Erb(loc);
                var defSetArt = erb.mustEr(ExporterRoot.DEFINITION_SET.artifactExporterExport(xx, loc, set));
                if (defSetArt.optIsNone()) return erb.failed();
                if (data.argType.optIsNone() || data.compiledClass.optIsNone()) {
                    throw new AssertionError(
                            "function '" + data.name.optUnwrapOr("(unnamed)") + "' in a finished set is not compiled");
                }
                var argType = data.argType.optUnwrap();
                var retType = data.retType;
                var exceptionType = data.exceptionType;
                var compiledClass = data.compiledClass.optUnwrap();
                var classArt =
                        erb.mustEr(ExporterRoot.DEF_SET_FUNCTIONS_CLASS.artifactExporterExport(xx, loc, compiledClass));
                var argArt = erb.mustEr(Exporters.exportType(xx, loc, argType));
                Opt<Artifact> retArt = Opt.none();
                if (retType.optIsSome()) {
                    retArt = erb.mustEr(Exporters.exportType(xx, loc, retType.optUnwrap()));
                }
                Opt<Artifact> excArt = Opt.none();
                if (exceptionType.optIsSome()) {
                    excArt = erb.mustEr(Exporters.exportType(xx, loc, exceptionType.optUnwrap()));
                }
                var externals = erb.mustEr(ExternalCodec.exportExternals(xx, loc, data.capturedExternals));
                var metadataArt = erb.mustEr(TypeMetadata.exportFunction(
                        xx,
                        loc,
                        new TypeMetadata.Share.Cell(data.metadataIdCell),
                        fc.typeDesc(),
                        data.argType,
                        data.retType));
                if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
                var body = new ArtifactDataDefSetFunction(
                        defSetArt.optUnwrap(),
                        set.defSetId,
                        data.name,
                        data.identity,
                        argArt.optUnwrap(),
                        retArt,
                        excArt,
                        data.jvmMethodName,
                        classArt.optUnwrap(),
                        externals.optUnwrap(),
                        ArtifactExpr.ArtifactQExprId.fromQExprId(data.declaration),
                        metadataArt.optUnwrap());
                return EResult.ok(makeBody.apply(ArtifactDataDefSetFunctionCodec.toValue(body)));
            });
        }

        @Override
        public EResult<Object> exporterRootDelegateSelfFromArtifactData(
                ExprContext xx, QExprId loc, Opt<ArtifactIdSource> id, JsonValue data) {
            if (id.optIsNone()) {
                return EResult.err(loc, "TypeSourceFunctionConst requires an artifact id to deserialize");
            }
            var idValue = id.optUnwrap();
            return ArtifactSupport.implImportIndependentArtifact(
                    xx,
                    loc,
                    idValue,
                    data,
                    (raw) -> {
                        ArtifactDataDefSetFunction body;
                        try {
                            body = ArtifactDataDefSetFunctionCodec.fromValue(raw);
                        } catch (Json.DeserializationException e) {
                            throw new CacheDamaged("TypeSourceFunctionConst data: failed to parse "
                                    + "ArtifactDataDefSetFunction: "
                                    + e.getMessage());
                        }
                        return new Result.Ok<>(body);
                    },
                    (body) -> {
                        var funcData = new SourceFunctionData(
                                body.name(),
                                body.identity(),
                                body.jvmMethodName(),
                                body.declaration().toQExprId());
                        funcData.artifactIdCell.set(idValue);
                        funcData.metadataIdCell.set(TypeMetadata.importedId(body.metadata()));
                        var fc = new TypeSourceFunctionConst(funcData);
                        var deps = new TList<Artifact>();
                        deps.add(body.defSet());
                        deps.add(body.compiledClass());
                        deps.add(body.argType());
                        if (body.retType().optIsSome()) deps.add(body.retType().optUnwrap());
                        if (body.exceptionType().optIsSome())
                            deps.add(body.exceptionType().optUnwrap());
                        for (var ext : body.capturedExternals()) {
                            switch (ext) {
                                case ArtifactExternal.StageLift artifactExternal ->
                                    deps.add(artifactExternal.sourceTypeArtifact());
                                case ArtifactExternal.Lowered artifactExternal -> deps.add(artifactExternal.artifact());
                                case ArtifactExternal.HostType artifactExternal ->
                                    deps.add(artifactExternal.artifact());
                                case ArtifactExternal.HostValue artifactExternal ->
                                    deps.add(artifactExternal.artifact());
                                case ArtifactExternal.ExportedData artifactExternal -> {
                                    deps.add(artifactExternal.artifact());
                                    deps.add(artifactExternal.type());
                                }
                                case ArtifactExternal.Graft artifactExternal -> deps.add(artifactExternal.artifact());
                                case ArtifactExternal.UniqueRef artifactExternal -> {}
                                case ArtifactExternal.Loc artifactExternal -> {}
                                case ArtifactExternal.Origin artifactExternal -> {}
                            }
                        }
                        ArtifactSupport.ImportIndependentResult.Finalizer fin = (xx2, loc2) -> {
                            var defSetAny = ArtifactSupport.independentFinalizeImportArtifact(xx2, loc2, body.defSet());
                            var defSetVal = switch (defSetAny) {
                                case EResult.Ok<Object> result -> result.value();
                                case EResult.Failed<Object> result ->
                                    throw new IllegalStateException(
                                            "TypeSourceFunctionConst::finalizer defSet artifact: "
                                                    + result.failedErrors());
                            };
                            var set = MustCast.mustCast(DefinitionSet.class, defSetVal);
                            funcData.initSetReflectively(set);
                            var classAny =
                                    ArtifactSupport.independentFinalizeImportArtifact(xx2, loc2, body.compiledClass());
                            funcData.compiledClass = Opt.some(MustCast.mustCast(
                                    DefSetFunctionsClass.class,
                                    switch (classAny) {
                                        case EResult.Ok<Object> result -> result.value();
                                        case EResult.Failed<Object> result ->
                                            throw new IllegalStateException(
                                                    "TypeSourceFunctionConst::finalizer compiled class: "
                                                            + result.failedErrors());
                                    }));
                            var argRes =
                                    ArtifactSupport.independentFinalizeImportTypeArtifact(xx2, loc2, body.argType());
                            var argVal = switch (argRes) {
                                case EResult.Ok<Type> result -> result.value();
                                case EResult.Failed<Type> result ->
                                    throw new IllegalStateException(
                                            "TypeSourceFunctionConst::finalizer arg type: " + result.failedErrors());
                            };
                            funcData.argType = Opt.some(argVal);
                            if (body.retType().optIsSome()) {
                                var retRes = ArtifactSupport.independentFinalizeImportTypeArtifact(
                                        xx2, loc2, body.retType().optUnwrap());
                                var retVal = switch (retRes) {
                                    case EResult.Ok<Type> result -> result.value();
                                    case EResult.Failed<Type> result ->
                                        throw new IllegalStateException("TypeSourceFunctionConst::finalizer ret type: "
                                                + result.failedErrors());
                                };
                                funcData.retType = Opt.some(retVal);
                            }
                            if (body.exceptionType().optIsSome()) {
                                var excRes = ArtifactSupport.independentFinalizeImportTypeArtifact(
                                        xx2, loc2, body.exceptionType().optUnwrap());
                                var excVal = switch (excRes) {
                                    case EResult.Ok<Type> result -> result.value();
                                    case EResult.Failed<Type> result ->
                                        throw new IllegalStateException(
                                                "TypeSourceFunctionConst::finalizer exception type: "
                                                        + result.failedErrors());
                                };
                                funcData.exceptionType = Opt.some(excVal);
                            }
                            var extRes = ExternalCodec.importExternals(xx2, loc2, body.capturedExternals());
                            var extVal = switch (extRes) {
                                case EResult.Ok<TList<EvalContext.ExternalEntry>> result -> result.value();
                                case EResult.Failed<TList<EvalContext.ExternalEntry>> result ->
                                    throw new IllegalStateException(
                                            "TypeSourceFunctionConst::finalizer externals: " + result.failedErrors());
                            };
                            funcData.capturedExternals.addAll(extVal);
                            funcData.compiledStaticFieldValues =
                                    Opt.some(DefSetFunctionsEmitter.rebuildStaticFieldValues(funcData));
                            return fc;
                        };
                        return new Result.Ok<>(new ArtifactSupport.ImportIndependentResult(Opt.some(fc), deps, fin));
                    });
        }
    };

    record SourceFunctionConstBinding(Value value) implements Binding {
        @Override
        public EResult<CodeValue> bindingUse(ExprContext xx, QExprId loc, BindingSetter setter, Code code) {
            return EResult.ok(new CodeValue(Code.none(loc), EvalOutcome.ofValue(value)));
        }

        @Override
        public Binding bindingFork() {
            return this;
        }

        @Override
        public EResult<Binding> bindingMerge(ExprContext xx, QExprId loc, TList<Binding> others) {
            return EResult.ok(this);
        }

        @Override
        public EResult<Opt<Code>> bindingDrop(ExprContext xx, QExprId loc) {
            return Binding.bindingDrop(xx, loc, this);
        }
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
                GenTrivialIdentityAspects.TYPE_SOURCE_FUNCTION_CONST_IDENTITY,
                TypeSourceFunctionConst.class);
        return oOpt.optIsSome() && data.identity.equals(oOpt.optUnwrap().data.identity);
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
        return Opt.some(AspectArtifactSourceFunctionConst.INSTANCE.aspectArtifactExporter());
    }

    @Override
    public EResult<Type> typeMerge(ExprContext xx, QExprId loc, TList<Type> others) {
        return Type.typeMergeDefault(xx, loc, this, others);
    }
}
