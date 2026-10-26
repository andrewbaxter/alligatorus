package compilerxyz.main.eval.value.source_function;

import compilerxyz.main.artifact.ArtifactSupport;
import compilerxyz.main.artifact.Exporters;
import compilerxyz.main.eval.ArtifactExpr;
import compilerxyz.main.eval.ArtifactExternal;
import compilerxyz.main.eval.BindingId;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.EvalContext;
import compilerxyz.main.eval.Expr;
import compilerxyz.main.eval.ExprArtifacts;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.ExprErr;
import compilerxyz.main.eval.External;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.eval.dynamic.StageLiftCell;
import compilerxyz.main.eval.expr.StagedExprCell;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.eval.value.expr.TypeExpr;
import compilerxyz.main.eval.value.unique.TypeUniqueDynamic;
import compilerxyz.main.gen.GenQExprId;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.TList;

public final class ExternalCodec {
    private ExternalCodec() {}

    public static EResult<TList<ArtifactExternal>> exportExternals(
            ExprContext xx, QExprId loc, TList<EvalContext.ExternalEntry> entries) {
        var errors = new TList<ExprErr>();
        var out = new TList<ArtifactExternal>(entries.size());
        for (var entry : entries) {
            var host = entry.external().hostValue();
            if (host instanceof StagedExprCell cell && cell.value() instanceof Expr expr) {
                var exprArtRes = ExprArtifacts.exprToArtifact(xx, expr);
                if (exprArtRes.hasErrors()) {
                    exprArtRes.drainInto(errors);
                    return EResult.errs(errors);
                }
                var exprArt = exprArtRes.requireValue("ExternalCodec::export StagedExpr artifact");
                out.add(new ArtifactExternal.StagedExpr(exprArt));
            } else if (host instanceof StagedExprCell cell && cell.value() instanceof Value lowered) {
                var artRes = Exporters.exportValue(xx, loc, lowered);
                if (artRes.hasErrors()) {
                    artRes.drainInto(errors);
                    return EResult.errs(errors);
                }
                out.add(new ArtifactExternal.Exported(
                        artRes.requireValue("ExternalCodec::export lowered value artifact"), true));
            } else if (host instanceof StagedExprCell cell && cell.value() instanceof Type lowered) {
                var artRes = Exporters.exportType(xx, loc, lowered);
                if (artRes.hasErrors()) {
                    artRes.drainInto(errors);
                    return EResult.errs(errors);
                }
                out.add(new ArtifactExternal.Exported(
                        artRes.requireValue("ExternalCodec::export lowered artifact"), true));
            } else if (host instanceof StagedExprCell cell) {
                return EResult.err(
                        loc,
                        "ExternalCodec: lowered value is not exportable: "
                                + cell.value().getClass().getSimpleName());
            } else if (host instanceof StageLiftCell liftCell) {
                var srcTypeArtRes = Exporters.exportType(xx, loc, liftCell.sourceType());
                if (srcTypeArtRes.hasErrors()) {
                    srcTypeArtRes.drainInto(errors);
                    return EResult.errs(errors);
                }
                var srcTypeArt = srcTypeArtRes.requireValue("ExternalCodec::export StageLift source type artifact");
                out.add(new ArtifactExternal.StageLift(srcTypeArt));
            } else if (host instanceof Type type) {
                var artRes = Exporters.exportType(xx, loc, type);
                if (artRes.hasErrors()) {
                    artRes.drainInto(errors);
                    return EResult.errs(errors);
                }
                out.add(new ArtifactExternal.Exported(
                        artRes.requireValue("ExternalCodec::export host type artifact"), false));
            } else if (host instanceof Value value) {
                var artRes = Exporters.exportValue(xx, loc, value);
                if (artRes.hasErrors()) {
                    artRes.drainInto(errors);
                    return EResult.errs(errors);
                }
                out.add(new ArtifactExternal.Exported(
                        artRes.requireValue("ExternalCodec::export host value artifact"), false));
            } else if (host instanceof Unique u) {
                out.add(new ArtifactExternal.UniqueRef(u));
            } else if (host instanceof QExprId q) {
                out.add(new ArtifactExternal.Loc(ArtifactExpr.ArtifactQExprId.fromQExprId(q)));
            } else {
                var artRes = Exporters.exportData(xx, loc, TypeForms.constForm(xx, entry.type()), host);
                if (artRes.hasErrors()) {
                    artRes.drainInto(errors);
                    return EResult.errs(errors);
                }
                var typeArtRes = Exporters.exportType(xx, loc, entry.type());
                if (typeArtRes.hasErrors()) {
                    typeArtRes.drainInto(errors);
                    return EResult.errs(errors);
                }
                out.add(new ArtifactExternal.ExportedData(
                        artRes.requireValue("ExternalCodec::export host artifact"),
                        typeArtRes.requireValue("ExternalCodec::export host artifact type")));
            }
        }
        return EResult.ok(out);
    }

    public static EResult<TList<EvalContext.ExternalEntry>> importExternals(
            ExprContext xx, QExprId loc, TList<ArtifactExternal> entries) {
        var errors = new TList<ExprErr>();
        var out = new TList<EvalContext.ExternalEntry>(entries.size());
        for (var entry : entries) {
            switch (entry) {
                case ArtifactExternal.StagedExpr se -> {
                    var exprRes = ExprArtifacts.exprFromArtifact(xx, se.expr());
                    if (exprRes.hasErrors()) {
                        exprRes.drainInto(errors);
                        return EResult.errs(errors);
                    }
                    var expr = exprRes.requireValue("ExternalCodec::import StagedExpr expr");
                    var cell = new StagedExprCell(expr);
                    out.add(new EvalContext.ExternalEntry(
                            new BindingId(), new TypeExpr(), new External(StagedExprCell.class, cell)));
                }
                case ArtifactExternal.StageLift sl -> {
                    var typeRes =
                            ArtifactSupport.independentFinalizeImportTypeArtifact(xx, loc, sl.sourceTypeArtifact());
                    if (typeRes.hasErrors()) {
                        typeRes.drainInto(errors);
                        return EResult.errs(errors);
                    }
                    var sourceType = typeRes.requireValue("ExternalCodec::import StageLift source type");
                    var liftCell = new StageLiftCell(
                            loc, xx.vx, xx.importState, xx.scope, sourceType, xx.currentExceptionType, xx.target);
                    out.add(new EvalContext.ExternalEntry(
                            new BindingId(), sourceType, new External(StageLiftCell.class, liftCell)));
                }
                case ArtifactExternal.Exported ex -> {
                    var importedRes = ArtifactSupport.independentFinalizeImportArtifact(xx, loc, ex.artifact());
                    if (importedRes.hasErrors()) {
                        importedRes.drainInto(errors);
                        return EResult.errs(errors);
                    }
                    var imported = importedRes.requireValue("ExternalCodec::import exported external");
                    if (ex.lowered()) {
                        var cell = new StagedExprCell(imported);
                        out.add(new EvalContext.ExternalEntry(
                                new BindingId(), new TypeExpr(), new External(StagedExprCell.class, cell)));
                    } else {
                        var entryType =
                                switch (imported) {
                                    case Type t -> t;
                                    case Value v -> v.valueType();
                                    default ->
                                        throw new IllegalStateException("ExternalCodec: imported host external "
                                                + imported.getClass().getName() + " is neither a type nor a value");
                                };
                        out.add(new EvalContext.ExternalEntry(
                                new BindingId(), entryType, new External(imported.getClass(), imported)));
                    }
                }
                case ArtifactExternal.ExportedData ed -> {
                    var importedRes = ArtifactSupport.independentFinalizeImportArtifact(xx, loc, ed.artifact());
                    if (importedRes.hasErrors()) {
                        importedRes.drainInto(errors);
                        return EResult.errs(errors);
                    }
                    var typeRes = ArtifactSupport.independentFinalizeImportTypeArtifact(xx, loc, ed.type());
                    if (typeRes.hasErrors()) {
                        typeRes.drainInto(errors);
                        return EResult.errs(errors);
                    }
                    var imported = importedRes.requireValue("ExternalCodec::import exported data external");
                    out.add(new EvalContext.ExternalEntry(
                            new BindingId(),
                            typeRes.requireValue("ExternalCodec::import exported data external type"),
                            new External(imported.getClass(), imported)));
                }
                case ArtifactExternal.UniqueRef uq -> {
                    out.add(new EvalContext.ExternalEntry(
                            new BindingId(), new TypeUniqueDynamic(), new External(Unique.class, uq.unique())));
                }
                case ArtifactExternal.Loc l -> {
                    var q = l.loc().toQExprId();
                    out.add(new EvalContext.ExternalEntry(
                            new BindingId(), GenQExprId.dynamicType(), new External(QExprId.class, q)));
                }
            }
        }
        return EResult.ok(out);
    }
}
