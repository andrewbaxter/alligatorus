package compilerxyz.main.eval.value.unique;

import compilerxyz.main.artifact.ArtifactExporter;
import compilerxyz.main.artifact.ExporterRoot;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.CompileId;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.ImportStateId;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.SourceId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.eval.aspect.Aspect;
import compilerxyz.main.eval.aspect.AspectBindDynamicDefault;
import compilerxyz.main.eval.aspect.AspectBindViaTarget;
import compilerxyz.main.eval.aspect.AspectDynamicFixed;
import compilerxyz.main.eval.aspect.AspectElementUseDynamicDefault;
import compilerxyz.main.eval.aspect.AspectLookup;
import compilerxyz.main.eval.aspect.AspectReferenceDynamicSlot;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.value.AspectDynamicConstOf;
import compilerxyz.main.eval.value.TypeForms;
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
import compilerxyz.main.gen.GenAspectOperatorEq;
import compilerxyz.main.gen.GenAspectReference;
import compilerxyz.main.gen.GenTrivialIdentityAspects;
import compilerxyz.main.gen.Value;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.main.safejson.JsonValueArray;
import compilerxyz.main.safejson.JsonValueBoolean;
import compilerxyz.main.safejson.JsonValueNull;
import compilerxyz.main.safejson.JsonValueNumber;
import compilerxyz.main.safejson.JsonValueNumberFloat;
import compilerxyz.main.safejson.JsonValueNumberInt;
import compilerxyz.main.safejson.JsonValueObject;
import compilerxyz.main.safejson.JsonValueString;
import compilerxyz.prelude.annotations.BuiltinLight;
import compilerxyz.prelude.annotations.BuiltinPath;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;

@BuiltinPath("types.unique")
@BuiltinLight(uniqueId = 6003L)
public record TypeUniqueDynamic() implements Aspect, Type {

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
        return "unique";
    }

    @Override
    public Opt<Aspect> typeAspect(ExprContext xx, Unique key) {
        if (key.equals(GenAspectDynamicConst.AspectId)) {
            return Opt.some(new AspectDynamicConstOf(new TypeUniqueConst()));
        }
        if (key.equals(GenAspectInitialBind.AspectId)) {
            return Opt.some(AspectInitialBindUniqueDynamic.INSTANCE);
        }
        if (key.equals(GenAspectFieldUseDynamic.AspectId)) {
            return Opt.some(new AspectFieldUseDynamicUniqueDynamic(this));
        }
        if (key.equals(GenAspectElementUseDynamic.AspectId)) {
            return Opt.some(new AspectElementUseDynamicDefault(this));
        }
        if (key.equals(GenAspectBindDynamic.AspectId)) {
            return Opt.some(AspectBindDynamicDefault.INSTANCE);
        }
        if (key.equals(GenAspectArtifact.AspectId)) {
            return GenAspectArtifact.getMaybe(xx, TypeForms.constForm(xx, this)).optMap(a -> a);
        }
        if (key.equals(GenAspectLift.AspectId)) {
            return Opt.some(AspectLiftUniqueDynamic.INSTANCE);
        }
        if (key.equals(GenAspectOperatorEq.AspectId)) {
            return Opt.some(AspectOperatorEqUniqueDynamic.INSTANCE);
        }
        if (key.equals(GenAspectReference.AspectId)) {
            return Opt.some(new AspectReferenceDynamicSlot(this));
        }
        if (key.equals(GenAspectConsumeDynamic.AspectId)) {
            return Opt.some(AspectConsumeDynamicUniqueDynamic.INSTANCE);
        }
        if (key.equals(GenAspectDynamic.AspectId)) {
            return Opt.some(new AspectDynamicFixed(JavaDataDescriptor.fromClass(compilerxyz.main.eval.Unique.class)));
        }
        if (key.equals(GenAspectBind.AspectId)) {
            return Opt.some(AspectBindViaTarget.INSTANCE);
        }
        if (key.equals(GenTrivialIdentityAspects.TYPE_UNIQUE_DYNAMIC_IDENTITY) || key.equals(GenAspectLift.AspectId)) {
            return Opt.some(this);
        }
        return Opt.none();
    }

    static JsonValue encodeUnique(Unique u) {
        var m = new TOrderedMap<String, JsonValue>();
        switch (u) {
            case Unique.Builtin unique -> {
                var inner = new TOrderedMap<String, JsonValue>();
                inner.put("id", new JsonValueNumberInt(unique.id()));
                m.put("builtin", new JsonValueObject(inner));
            }
            case Unique.Source unique -> {
                var inner = new TOrderedMap<String, JsonValue>();
                var ci = new TOrderedMap<String, JsonValue>();
                ci.put(
                        "import_state",
                        new JsonValueNumberInt(unique.compileId().importState().value()));
                ci.put(
                        "source",
                        new JsonValueNumberInt(unique.compileId().source().value()));
                inner.put("compile_id", new JsonValueObject(ci));
                inner.put("id", new JsonValueNumberInt(unique.id()));
                m.put("source", new JsonValueObject(inner));
            }
        }
        return new JsonValueObject(m);
    }

    static EResult<Unique> decodeUnique(QExprId loc, JsonValueObject obj) {
        if (obj.len() != 1) return EResult.err(loc, "expected tagged object");
        var tag = obj.keys().get(0);
        JsonValueObject inner;
        switch (obj.get(tag).optUnwrap()) {
            case JsonValueObject json -> inner = json;
            case JsonValueNull json -> {
                return EResult.err(loc, "expected inner object");
            }
            case JsonValueBoolean json -> {
                return EResult.err(loc, "expected inner object");
            }
            case JsonValueNumber json -> {
                return EResult.err(loc, "expected inner object");
            }
            case JsonValueString json -> {
                return EResult.err(loc, "expected inner object");
            }
            case JsonValueArray json -> {
                return EResult.err(loc, "expected inner object");
            }
        }
        return switch (tag) {
            case "builtin" -> {
                var idRawOpt = inner.get("id");
                if (idRawOpt.optIsNone()) yield EResult.err(loc, "builtin: missing id");
                var idRaw = idRawOpt.optUnwrap();
                yield switch (idRaw) {
                    case JsonValueNumberInt json -> EResult.ok(new Unique.Builtin(json.value()));
                    case JsonValueNumberFloat json -> EResult.err(loc, "builtin: missing id");
                    case JsonValueNull json -> EResult.err(loc, "builtin: missing id");
                    case JsonValueBoolean json -> EResult.err(loc, "builtin: missing id");
                    case JsonValueString json -> EResult.err(loc, "builtin: missing id");
                    case JsonValueArray json -> EResult.err(loc, "builtin: missing id");
                    case JsonValueObject json -> EResult.err(loc, "builtin: missing id");
                };
            }
            case "source" -> {
                var ciRawOpt = inner.get("compile_id");
                var idRawOpt = inner.get("id");
                if (ciRawOpt.optIsNone() || idRawOpt.optIsNone())
                    yield EResult.err(loc, "source: malformed compile_id/id");
                var ciRaw = ciRawOpt.optUnwrap();
                var idRaw = idRawOpt.optUnwrap();
                JsonValueObject ci;
                switch (ciRaw) {
                    case JsonValueObject json -> ci = json;
                    case JsonValueNull json -> {
                        yield EResult.err(loc, "source: malformed compile_id/id");
                    }
                    case JsonValueBoolean json -> {
                        yield EResult.err(loc, "source: malformed compile_id/id");
                    }
                    case JsonValueNumber json -> {
                        yield EResult.err(loc, "source: malformed compile_id/id");
                    }
                    case JsonValueString json -> {
                        yield EResult.err(loc, "source: malformed compile_id/id");
                    }
                    case JsonValueArray json -> {
                        yield EResult.err(loc, "source: malformed compile_id/id");
                    }
                }
                long nVal;
                switch (idRaw) {
                    case JsonValueNumberInt json -> nVal = json.value();
                    case JsonValueNumberFloat json -> {
                        yield EResult.err(loc, "source: malformed compile_id/id");
                    }
                    case JsonValueNull json -> {
                        yield EResult.err(loc, "source: malformed compile_id/id");
                    }
                    case JsonValueBoolean json -> {
                        yield EResult.err(loc, "source: malformed compile_id/id");
                    }
                    case JsonValueString json -> {
                        yield EResult.err(loc, "source: malformed compile_id/id");
                    }
                    case JsonValueArray json -> {
                        yield EResult.err(loc, "source: malformed compile_id/id");
                    }
                    case JsonValueObject json -> {
                        yield EResult.err(loc, "source: malformed compile_id/id");
                    }
                }
                var isRawOpt = ci.get("import_state");
                var srcRawOpt = ci.get("source");
                if (isRawOpt.optIsNone() || srcRawOpt.optIsNone())
                    yield EResult.err(loc, "source: malformed compile_id/id");
                var isRaw = isRawOpt.optUnwrap();
                var srcRaw = srcRawOpt.optUnwrap();
                long isVal;
                switch (isRaw) {
                    case JsonValueNumberInt json -> isVal = json.value();
                    case JsonValueNumberFloat json -> {
                        yield EResult.err(loc, "source: malformed compile_id/id");
                    }
                    case JsonValueNull json -> {
                        yield EResult.err(loc, "source: malformed compile_id/id");
                    }
                    case JsonValueBoolean json -> {
                        yield EResult.err(loc, "source: malformed compile_id/id");
                    }
                    case JsonValueString json -> {
                        yield EResult.err(loc, "source: malformed compile_id/id");
                    }
                    case JsonValueArray json -> {
                        yield EResult.err(loc, "source: malformed compile_id/id");
                    }
                    case JsonValueObject json -> {
                        yield EResult.err(loc, "source: malformed compile_id/id");
                    }
                }
                long srcVal;
                switch (srcRaw) {
                    case JsonValueNumberInt json -> srcVal = json.value();
                    case JsonValueNumberFloat json -> {
                        yield EResult.err(loc, "source: malformed compile_id/id");
                    }
                    case JsonValueNull json -> {
                        yield EResult.err(loc, "source: malformed compile_id/id");
                    }
                    case JsonValueBoolean json -> {
                        yield EResult.err(loc, "source: malformed compile_id/id");
                    }
                    case JsonValueString json -> {
                        yield EResult.err(loc, "source: malformed compile_id/id");
                    }
                    case JsonValueArray json -> {
                        yield EResult.err(loc, "source: malformed compile_id/id");
                    }
                    case JsonValueObject json -> {
                        yield EResult.err(loc, "source: malformed compile_id/id");
                    }
                }
                yield EResult.ok(
                        new Unique.Source(new CompileId(new ImportStateId(isVal), new SourceId(srcVal)), nVal));
            }
            default -> EResult.err(loc, "unknown unique tag: " + tag);
        };
    }

    static Opt<Unique> extractUnique(ExprContext xx, CodeValue cv) {
        if (cv.value().optIsNone()
                || cv.value()
                        .optUnwrap()
                        .valueType()
                        .typeAspect(xx, GenTrivialIdentityAspects.TYPE_UNIQUE_CONST_IDENTITY)
                        .optIsNone()) return Opt.none();
        return TypeUniqueConst.extractUnique(cv);
    }

    @Override
    public boolean typeIsEqual(ExprContext xx, Type other) {
        return other.typeAspect(xx, GenTrivialIdentityAspects.TYPE_UNIQUE_DYNAMIC_IDENTITY)
                .optIsSome();
    }

    @Override
    public boolean typeCanCastFrom(ExprContext xx, QExprId loc, Type sourceType) {
        return sourceType
                        .typeAspect(xx, GenTrivialIdentityAspects.TYPE_UNIQUE_DYNAMIC_IDENTITY)
                        .optIsSome()
                || sourceType
                        .typeAspect(xx, GenTrivialIdentityAspects.TYPE_UNIQUE_CONST_IDENTITY)
                        .optIsSome();
    }

    @Override
    public EResult<CodeValue> typeCastFrom(ExprContext xx, QExprId loc, CodeValue cv) {
        if (cv.value().optIsNone()) {
            return EResult.err(loc, "unique::typeCastFrom: CodeValue has no value");
        }
        var srcType = cv.value().optUnwrap().valueType();
        if (srcType.typeAspect(xx, GenTrivialIdentityAspects.TYPE_UNIQUE_DYNAMIC_IDENTITY)
                .optIsSome()) {
            return EResult.ok(cv);
        }
        var constType = AspectLookup.getMaybe(
                        xx, srcType, GenTrivialIdentityAspects.TYPE_UNIQUE_CONST_IDENTITY, TypeUniqueConst.class)
                .optUnwrap();
        return new ConvertUniqueConst(constType).convertToDynamic(xx, loc, cv);
    }

    @Override
    public EResult<CodeValue> typeCastTo(ExprContext xx, QExprId loc, CodeValue cv, Type destType) {
        return EResult.ok(cv);
    }

    @Override
    public boolean typeCanCastTo(ExprContext xx, QExprId loc, Type destType) {
        return false;
    }

    @Override
    public Opt<ArtifactExporter> typeArtifactExporter(ExprContext xx) {
        return Opt.some(ExporterRoot.UNIQUE_TYPE);
    }

    @Override
    public EResult<Type> typeMerge(ExprContext xx, QExprId loc, TList<Type> others) {
        return Type.typeMergeDefault(xx, loc, this, others);
    }
}
