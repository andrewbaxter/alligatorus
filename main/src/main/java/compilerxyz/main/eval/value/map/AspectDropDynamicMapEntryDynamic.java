package compilerxyz.main.eval.value.map;

import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.ExprErr;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.value.ValueDynamic;
import compilerxyz.main.gen.AspectDropDynamic;
import compilerxyz.main.gen.GenAspectDropDynamic;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.TList;

public record AspectDropDynamicMapEntryDynamic(TypeMapEntryDynamic type) implements AspectDropDynamic {

    @Override
    public EResult<Code> aspectDropDynamicDrop(ExprContext xx, QExprId loc, CodeValue cv) {
        if (cv.value().optIsNone()) {
            throw new IllegalStateException("TypeMapEntryDynamic::drop: called on absent CodeValue");
        }
        var vd = MustCast.mustCast(ValueDynamic.class, cv.value().optUnwrap());
        var b = new JavaBytecodeBuilder(loc);
        boolean any = false;
        var dropErrors = new TList<ExprErr>();
        for (var spec : TList.of(type.keySpec(), type.valueSpec())) {
            var dropOpt = GenAspectDropDynamic.getMaybe(xx, spec.type());
            if (dropOpt.optIsNone()) continue;
            var access = new JavaBytecodeBuilder(loc);
            var child = TypeMapEntryDynamic.fieldReg(xx, access, DynUtil.sourceReg(xx, access, vd), spec);
            var childCv = DynUtil.regToValue(access.code(), child, spec.type());
            var childDropRes = dropOpt.optUnwrap().aspectDropDynamicDrop(xx, loc, childCv);
            if (childDropRes.hasErrors()) {
                childDropRes.drainInto(dropErrors);
                continue;
            }
            b.add(access.code());
            var dropRes = b.addCode(loc, childDropRes.requireValue("map entry child drop"));
            if (dropRes.optIsSome()) dropErrors.addAll(dropRes.optUnwrap());
            any = true;
        }
        if (!dropErrors.isEmpty()) return EResult.errs(dropErrors);
        if (!any) return EResult.ok(Code.none(loc));
        return EResult.ok(Code.target(b.code()));
    }
}
