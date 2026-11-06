package compilerxyz.main.eval.value.source_function;

import compilerxyz.main.artifact.Artifact;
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
import compilerxyz.main.eval.ExternalHost;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.StageLiftCell;
import compilerxyz.main.eval.expr.StagedExprCell;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.eval.value.expr.TypeExpr;
import compilerxyz.main.eval.value.unique.TypeUniqueDynamic;
import compilerxyz.main.gen.GenQExprId;
import compilerxyz.main.gen.GenTrivialIdentityAspects;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;

public final class ExternalCodec {
    private ExternalCodec() {}

    private static Opt<Artifact> drain(EResult<Artifact> res, TList<ExprErr> errors) {
        if (res.hasErrors()) {
            res.drainInto(errors);
            return Opt.none();
        }
        return Opt.some(res.requireValue("ExternalCodec::export artifact"));
    }

    public static EResult<TList<ArtifactExternal>> exportExternals(
            ExprContext xx, QExprId loc, TList<EvalContext.ExternalEntry> entries) {
        var errors = new TList<ExprErr>();
        var out = new TList<ArtifactExternal>(entries.size());
        for (var entry : entries) {
            switch (entry.external().host()) {
                case ExternalHost.Staged s -> {
                    var value = s.cell().value();
                    if (value.valueType()
                            .typeAspect(xx, GenTrivialIdentityAspects.TYPE_EXPR_IDENTITY)
                            .optIsSome()) {
                        var exprArtRes = ExprArtifacts.exprToArtifact(xx, MustCast.mustCast(Expr.class, value));
                        if (exprArtRes.hasErrors()) {
                            exprArtRes.drainInto(errors);
                            return EResult.errs(errors);
                        }
                        out.add(new ArtifactExternal.StagedExpr(
                                exprArtRes.requireValue("ExternalCodec::export StagedExpr artifact")));
                    } else {
                        var art = drain(Exporters.exportValue(xx, loc, value), errors);
                        if (art.optIsNone()) return EResult.errs(errors);
                        out.add(new ArtifactExternal.Lowered(art.optUnwrap()));
                    }
                }
                case ExternalHost.Lift l -> {
                    var art = drain(Exporters.exportType(xx, loc, l.cell().sourceType()), errors);
                    if (art.optIsNone()) return EResult.errs(errors);
                    out.add(new ArtifactExternal.StageLift(art.optUnwrap()));
                }
                case ExternalHost.HostType t -> {
                    var art = drain(Exporters.exportType(xx, loc, t.type()), errors);
                    if (art.optIsNone()) return EResult.errs(errors);
                    var entryArt = drain(Exporters.exportType(xx, loc, entry.type()), errors);
                    if (entryArt.optIsNone()) return EResult.errs(errors);
                    out.add(new ArtifactExternal.HostType(art.optUnwrap(), entryArt.optUnwrap()));
                }
                case ExternalHost.HostValue v -> {
                    var art = drain(Exporters.exportValue(xx, loc, v.value()), errors);
                    if (art.optIsNone()) return EResult.errs(errors);
                    var entryArt = drain(Exporters.exportType(xx, loc, entry.type()), errors);
                    if (entryArt.optIsNone()) return EResult.errs(errors);
                    out.add(new ArtifactExternal.HostValue(art.optUnwrap(), entryArt.optUnwrap()));
                }
                case ExternalHost.Id i -> out.add(new ArtifactExternal.UniqueRef(i.unique()));
                case ExternalHost.Loc l ->
                    out.add(new ArtifactExternal.Loc(ArtifactExpr.ArtifactQExprId.fromQExprId(l.loc())));
                case ExternalHost.Graft g -> {
                    var data = exportData(xx, loc, entry.type(), g.cv(), errors);
                    if (data.optIsNone()) return EResult.errs(errors);
                    out.add(data.optUnwrap());
                }
                case ExternalHost.Data d -> {
                    var data = exportData(xx, loc, entry.type(), d.data(), errors);
                    if (data.optIsNone()) return EResult.errs(errors);
                    out.add(data.optUnwrap());
                }
            }
        }
        return EResult.ok(out);
    }

    private static Opt<ArtifactExternal> exportData(
            ExprContext xx, QExprId loc, Type type, Object host, TList<ExprErr> errors) {
        var art = drain(Exporters.exportData(xx, loc, TypeForms.constForm(xx, type), host), errors);
        if (art.optIsNone()) return Opt.none();
        var typeArt = drain(Exporters.exportType(xx, loc, type), errors);
        if (typeArt.optIsNone()) return Opt.none();
        return Opt.some(new ArtifactExternal.ExportedData(art.optUnwrap(), typeArt.optUnwrap()));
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
                    var cell = new StagedExprCell(exprRes.requireValue("ExternalCodec::import StagedExpr expr"));
                    out.add(EvalContext.ExternalEntry.of(
                            xx, new BindingId(), new TypeExpr(), new External(new ExternalHost.Staged(cell))));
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
                    out.add(EvalContext.ExternalEntry.of(
                            xx, new BindingId(), sourceType, new External(new ExternalHost.Lift(liftCell))));
                }
                case ArtifactExternal.Lowered lw -> {
                    var importedRes = ArtifactSupport.independentFinalizeImportArtifact(xx, loc, lw.artifact());
                    if (importedRes.hasErrors()) {
                        importedRes.drainInto(errors);
                        return EResult.errs(errors);
                    }
                    var value = MustCast.mustCast(
                            Value.class, importedRes.requireValue("ExternalCodec::import lowered external"));
                    out.add(EvalContext.ExternalEntry.of(
                            xx,
                            new BindingId(),
                            new TypeExpr(),
                            new External(new ExternalHost.Staged(new StagedExprCell(value)))));
                }
                case ArtifactExternal.HostType ht -> {
                    var typeRes = ArtifactSupport.independentFinalizeImportTypeArtifact(xx, loc, ht.artifact());
                    if (typeRes.hasErrors()) {
                        typeRes.drainInto(errors);
                        return EResult.errs(errors);
                    }
                    var type = typeRes.requireValue("ExternalCodec::import host type external");
                    var entryTypeRes = ArtifactSupport.independentFinalizeImportTypeArtifact(xx, loc, ht.entryType());
                    if (entryTypeRes.hasErrors()) {
                        entryTypeRes.drainInto(errors);
                        return EResult.errs(errors);
                    }
                    out.add(EvalContext.ExternalEntry.of(
                            xx,
                            new BindingId(),
                            entryTypeRes.requireValue("ExternalCodec::import host type entry type"),
                            new External(new ExternalHost.HostType(type))));
                }
                case ArtifactExternal.HostValue hv -> {
                    var importedRes = ArtifactSupport.independentFinalizeImportArtifact(xx, loc, hv.artifact());
                    if (importedRes.hasErrors()) {
                        importedRes.drainInto(errors);
                        return EResult.errs(errors);
                    }
                    var value = MustCast.mustCast(
                            Value.class, importedRes.requireValue("ExternalCodec::import host value external"));
                    var entryTypeRes = ArtifactSupport.independentFinalizeImportTypeArtifact(xx, loc, hv.entryType());
                    if (entryTypeRes.hasErrors()) {
                        entryTypeRes.drainInto(errors);
                        return EResult.errs(errors);
                    }
                    out.add(EvalContext.ExternalEntry.of(
                            xx,
                            new BindingId(),
                            entryTypeRes.requireValue("ExternalCodec::import host value entry type"),
                            new External(new ExternalHost.HostValue(value))));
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
                    out.add(EvalContext.ExternalEntry.of(
                            xx,
                            new BindingId(),
                            typeRes.requireValue("ExternalCodec::import exported data external type"),
                            new External(new ExternalHost.Data(imported))));
                }
                case ArtifactExternal.UniqueRef uq -> {
                    out.add(EvalContext.ExternalEntry.of(
                            xx,
                            new BindingId(),
                            new TypeUniqueDynamic(),
                            new External(new ExternalHost.Id(uq.unique()))));
                }
                case ArtifactExternal.Loc l -> {
                    out.add(EvalContext.ExternalEntry.of(
                            xx,
                            new BindingId(),
                            GenQExprId.dynamicType(),
                            new External(new ExternalHost.Loc(l.loc().toQExprId()))));
                }
            }
        }
        return EResult.ok(out);
    }
}
