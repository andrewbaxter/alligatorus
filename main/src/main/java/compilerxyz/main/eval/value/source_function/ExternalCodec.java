package compilerxyz.main.eval.value.source_function;

import compilerxyz.main.artifact.ArtifactSupport;
import compilerxyz.main.artifact.Exporters;
import compilerxyz.main.eval.ArtifactExpr;
import compilerxyz.main.eval.ArtifactExternal;
import compilerxyz.main.eval.BindingId;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.EvalContext;
import compilerxyz.main.eval.Expr;
import compilerxyz.main.eval.ExprArtifacts;
import compilerxyz.main.eval.ExprContext;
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

    public static EResult<TList<ArtifactExternal>> exportExternals(
            ExprContext xx, QExprId loc, TList<EvalContext.ExternalEntry> entries) {
        var erb = new Erb(loc);
        var out = new TList<ArtifactExternal>(entries.size());
        for (var entry : entries) {
            switch (entry.external().host()) {
                case ExternalHost.Staged externalHost -> {
                    var value = externalHost.cell().value();
                    if (value.valueType()
                            .typeAspect(xx, GenTrivialIdentityAspects.TYPE_EXPR_IDENTITY)
                            .optIsSome()) {
                        var exprArt =
                                erb.mustEr(ExprArtifacts.exprToArtifact(xx, MustCast.mustCast(Expr.class, value)));
                        if (exprArt.optIsNone()) continue;
                        out.add(new ArtifactExternal.StagedExpr(exprArt.optUnwrap()));
                    } else {
                        var art = erb.mustEr(Exporters.exportValue(xx, loc, value));
                        if (art.optIsNone()) continue;
                        out.add(new ArtifactExternal.Lowered(art.optUnwrap()));
                    }
                }
                case ExternalHost.Lift externalHost -> {
                    var art = erb.mustEr(
                            Exporters.exportType(xx, loc, externalHost.cell().sourceType()));
                    if (art.optIsNone()) continue;
                    out.add(new ArtifactExternal.StageLift(art.optUnwrap()));
                }
                case ExternalHost.HostType externalHost -> {
                    var art = erb.mustEr(Exporters.exportType(xx, loc, externalHost.type()));
                    var entryArt = erb.mustEr(Exporters.exportType(xx, loc, entry.type()));
                    if (art.optIsNone() || entryArt.optIsNone()) continue;
                    out.add(new ArtifactExternal.HostType(art.optUnwrap(), entryArt.optUnwrap()));
                }
                case ExternalHost.HostValue externalHost -> {
                    var art = erb.mustEr(Exporters.exportValue(xx, loc, externalHost.value()));
                    var entryArt = erb.mustEr(Exporters.exportType(xx, loc, entry.type()));
                    if (art.optIsNone() || entryArt.optIsNone()) continue;
                    out.add(new ArtifactExternal.HostValue(art.optUnwrap(), entryArt.optUnwrap()));
                }
                case ExternalHost.Id externalHost -> out.add(new ArtifactExternal.UniqueRef(externalHost.unique()));
                case ExternalHost.Loc externalHost ->
                    out.add(new ArtifactExternal.Loc(ArtifactExpr.ArtifactQExprId.fromQExprId(externalHost.loc())));
                case ExternalHost.Graft externalHost -> {
                    var data = exportData(xx, loc, entry.type(), externalHost.cv(), erb);
                    if (data.optIsNone()) continue;
                    out.add(data.optUnwrap());
                }
                case ExternalHost.Data externalHost -> {
                    var data = exportData(xx, loc, entry.type(), externalHost.data(), erb);
                    if (data.optIsNone()) continue;
                    out.add(data.optUnwrap());
                }
            }
        }
        if (!erb.errors().isEmpty()) return erb.failed();
        return EResult.ok(out);
    }

    private static Opt<ArtifactExternal> exportData(ExprContext xx, QExprId loc, Type type, Object host, Erb erb) {
        var art = erb.mustEr(Exporters.exportData(xx, loc, TypeForms.constForm(xx, type), host));
        var typeArt = erb.mustEr(Exporters.exportType(xx, loc, type));
        if (art.optIsNone() || typeArt.optIsNone()) return Opt.none();
        return Opt.some(new ArtifactExternal.ExportedData(art.optUnwrap(), typeArt.optUnwrap()));
    }

    public static EResult<TList<EvalContext.ExternalEntry>> importExternals(
            ExprContext xx, QExprId loc, TList<ArtifactExternal> entries) {
        var erb = new Erb(loc);
        var out = new TList<EvalContext.ExternalEntry>(entries.size());
        for (var entry : entries) {
            switch (entry) {
                case ArtifactExternal.StagedExpr artifactExternal -> {
                    var expr = erb.mustEr(ExprArtifacts.exprFromArtifact(xx, artifactExternal.expr()));
                    if (expr.optIsNone()) continue;
                    var cell = new StagedExprCell(expr.optUnwrap());
                    out.add(EvalContext.ExternalEntry.of(
                            xx, new BindingId(), new TypeExpr(), new External(new ExternalHost.Staged(cell))));
                }
                case ArtifactExternal.StageLift artifactExternal -> {
                    var sourceTypeOpt = erb.mustEr(ArtifactSupport.independentFinalizeImportTypeArtifact(
                            xx, loc, artifactExternal.sourceTypeArtifact()));
                    if (sourceTypeOpt.optIsNone()) continue;
                    var sourceType = sourceTypeOpt.optUnwrap();
                    var liftCell = new StageLiftCell(
                            loc, xx.vx, xx.importState, xx.scope, sourceType, xx.currentExceptionType, xx.target);
                    out.add(EvalContext.ExternalEntry.of(
                            xx, new BindingId(), sourceType, new External(new ExternalHost.Lift(liftCell))));
                }
                case ArtifactExternal.Lowered artifactExternal -> {
                    var imported = erb.mustEr(
                            ArtifactSupport.independentFinalizeImportArtifact(xx, loc, artifactExternal.artifact()));
                    if (imported.optIsNone()) continue;
                    var value = MustCast.mustCast(Value.class, imported.optUnwrap());
                    out.add(EvalContext.ExternalEntry.of(
                            xx,
                            new BindingId(),
                            new TypeExpr(),
                            new External(new ExternalHost.Staged(new StagedExprCell(value)))));
                }
                case ArtifactExternal.HostType artifactExternal -> {
                    var type = erb.mustEr(ArtifactSupport.independentFinalizeImportTypeArtifact(
                            xx, loc, artifactExternal.artifact()));
                    var entryType = erb.mustEr(ArtifactSupport.independentFinalizeImportTypeArtifact(
                            xx, loc, artifactExternal.entryType()));
                    if (type.optIsNone() || entryType.optIsNone()) continue;
                    out.add(EvalContext.ExternalEntry.of(
                            xx,
                            new BindingId(),
                            entryType.optUnwrap(),
                            new External(new ExternalHost.HostType(type.optUnwrap()))));
                }
                case ArtifactExternal.HostValue artifactExternal -> {
                    var imported = erb.mustEr(
                            ArtifactSupport.independentFinalizeImportArtifact(xx, loc, artifactExternal.artifact()));
                    var entryType = erb.mustEr(ArtifactSupport.independentFinalizeImportTypeArtifact(
                            xx, loc, artifactExternal.entryType()));
                    if (imported.optIsNone() || entryType.optIsNone()) continue;
                    var value = MustCast.mustCast(Value.class, imported.optUnwrap());
                    out.add(EvalContext.ExternalEntry.of(
                            xx,
                            new BindingId(),
                            entryType.optUnwrap(),
                            new External(new ExternalHost.HostValue(value))));
                }
                case ArtifactExternal.ExportedData artifactExternal -> {
                    var imported = erb.mustEr(
                            ArtifactSupport.independentFinalizeImportArtifact(xx, loc, artifactExternal.artifact()));
                    var type = erb.mustEr(
                            ArtifactSupport.independentFinalizeImportTypeArtifact(xx, loc, artifactExternal.type()));
                    if (imported.optIsNone() || type.optIsNone()) continue;
                    out.add(EvalContext.ExternalEntry.of(
                            xx,
                            new BindingId(),
                            type.optUnwrap(),
                            new External(new ExternalHost.Data(imported.optUnwrap()))));
                }
                case ArtifactExternal.UniqueRef artifactExternal -> {
                    out.add(EvalContext.ExternalEntry.of(
                            xx,
                            new BindingId(),
                            new TypeUniqueDynamic(),
                            new External(new ExternalHost.Id(artifactExternal.unique()))));
                }
                case ArtifactExternal.Loc artifactExternal -> {
                    out.add(EvalContext.ExternalEntry.of(
                            xx,
                            new BindingId(),
                            GenQExprId.dynamicType(),
                            new External(
                                    new ExternalHost.Loc(artifactExternal.loc().toQExprId()))));
                }
            }
        }
        if (!erb.errors().isEmpty()) return erb.failed();
        return EResult.ok(out);
    }
}
