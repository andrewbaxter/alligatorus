package compilerxyz.main.eval.value.argrecord;

import compilerxyz.main.artifact.ArtifactExporter;
import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.eval.aspect.Aspect;
import compilerxyz.main.eval.aspect.AspectLookup;
import compilerxyz.main.eval.value.record.Record;
import compilerxyz.main.gen.GenAspectField;
import compilerxyz.main.gen.GenAspectRecord;
import compilerxyz.main.gen.GenAspectSet;
import compilerxyz.main.gen.GenTrivialIdentityAspects;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.annotations.BuiltinLight;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;
import java.util.stream.Collectors;

@BuiltinLight(uniqueId = 6100L)
public record TypeArgumentRecord(TOrderedMap<ConstKey, Type> fieldTypes) implements Aspect, Type {
    public static TypeArgumentRecord of(TOrderedMap<ConstKey, ArgumentEntry> fields) {
        var types = new TOrderedMap<ConstKey, Type>();
        for (var entry : fields.entrySet()) {
            types.put(entry.getKey(), entry.getValue().type());
        }
        return new TypeArgumentRecord(types);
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
        var keys =
                fieldTypes.keySet().stream().map(ConstKey::constKeyToCanonical).collect(Collectors.joining(", "));
        return "argument_record(" + keys + ")";
    }

    @Override
    public Opt<Aspect> typeAspect(ExprContext xx, Unique key) {
        if (key.equals(GenTrivialIdentityAspects.TYPE_ARGUMENT_RECORD_IDENTITY)) {
            return Opt.some(this);
        }
        if (key.equals(GenAspectField.AspectId)) {
            return Opt.some(AspectFieldArgumentRecord.INSTANCE);
        }
        if (key.equals(GenAspectRecord.AspectId)) {
            return Opt.some(new AspectRecordArgumentRecord(this));
        }
        if (key.equals(GenAspectSet.AspectId)) {
            return Opt.some(new AspectSetArgumentRecord(this));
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
                xx, other, GenTrivialIdentityAspects.TYPE_ARGUMENT_RECORD_IDENTITY, TypeArgumentRecord.class);
        if (oOpt.optIsNone()) return false;
        var o = oOpt.optUnwrap();
        if (fieldTypes.size() != o.fieldTypes.size()) return false;
        for (var entry : fieldTypes.entrySet()) {
            var otherTypeOpt = o.fieldTypes.getOpt(entry.getKey());
            if (otherTypeOpt.optIsNone()) return false;
            var otherType = otherTypeOpt.optUnwrap();
            if (!entry.getValue().typeIsEqual(xx, otherType)) return false;
        }
        return true;
    }

    @Override
    public boolean typeCanCastFrom(ExprContext xx, QExprId loc, Type sourceType) {
        return false;
    }

    @Override
    public boolean typeCanCastTo(ExprContext xx, QExprId loc, Type destType) {
        var destOptCheck = AspectLookup.getMaybe(xx, destType, GenTrivialIdentityAspects.RECORD_IDENTITY, Record.class);
        if (destOptCheck.optIsNone()) {
            return false;
        }
        var dest = destOptCheck.optUnwrap();
        if (dest.fields().size() != fieldTypes.size()) return false;
        for (var k : dest.fields().keys()) {
            if (fieldTypes.getOpt(k).optIsNone()) return false;
        }
        return true;
    }

    @Override
    public EResult<CodeValue> typeCastTo(ExprContext xx, QExprId loc, CodeValue cv, Type destType) {
        var destOpt = AspectLookup.getMaybe(xx, destType, GenTrivialIdentityAspects.RECORD_IDENTITY, Record.class);
        if (destOpt.optIsNone()) {
            throw new IllegalStateException(
                    "ArgumentRecord::typeCastTo: dest is not a record type (typeCanCastTo returned true)");
        }
        var dest = destOpt.optUnwrap();
        var destFieldTypes = GenAspectRecord.getMaybe(xx, dest).optUnwrap().aspectRecordFieldTypes();
        var record = MustCast.mustCast(ArgumentRecord.class, cv.value().optUnwrap());
        var erb = new Erb(loc);
        var convertedFields = new TOrderedMap<ConstKey, EResult<CodeValue>>();
        for (var destEntry : destFieldTypes.entrySet()) {
            var key = destEntry.getKey();
            var srcEntryOpt = record.fields().getOpt(key);
            if (srcEntryOpt.optIsNone()) {
                erb.errPush("ArgumentRecord::typeCastTo: missing field '" + key.constKeyToCanonical() + "'");
                continue;
            }
            var srcEntry = srcEntryOpt.optUnwrap();
            var srcCvOpt = erb.mustEr(srcEntry.binding()
                    .bindingUse(xx, loc, new BindingSetterArgumentField(key, record.setter()), Code.none(loc)));
            if (srcCvOpt.optIsNone()) continue;
            var convOpt = erb.mustErCv(Eval.typecheckConvert(xx, loc, destEntry.getValue(), srcCvOpt.optUnwrap()));
            if (convOpt.optIsNone()) continue;
            convertedFields.put(key, EResult.ok(convOpt.optUnwrap()));
        }
        if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
        return EResult.ok(xx.target.targetRecord(xx, loc, cv.code(), convertedFields));
    }

    @Override
    public Opt<ArtifactExporter> typeArtifactExporter(ExprContext xx) {
        return Opt.none();
    }

    @Override
    public EResult<Type> typeMerge(ExprContext xx, QExprId loc, TList<Type> others) {
        return Type.typeMergeDefault(xx, loc, this, others);
    }
}
