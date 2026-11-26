package compilerxyz.main.eval.value.source;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.ImportOverrides;
import compilerxyz.main.eval.ImportRequest;
import compilerxyz.main.eval.ImportRun;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.gen.AspectField;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.TList;
import java.nio.file.Path;

public record AspectFieldBundle(TypeBundle type) implements AspectField {

    @Override
    public EResult<CodeValue> aspectFieldField(ExprContext xx, QExprId loc, CodeValue self, ConstKey key) {
        ConstKey.Str s;
        switch (key) {
            case ConstKey.Str str -> s = str;
            default -> {
                return EResult.err(loc, "bundle: field key must be a string");
            }
        }
        var reasons = new TList<String>();
        for (var name : new String[] {s.value(), s.value() + ".at", s.value() + ".atz"}) {
            var entry =
                    switch (type.base()) {
                        case SourceSpecAbsolute.Local sourceSpecAbsolute ->
                            new SourceSpecAbsolute.Local(
                                    Path.of(sourceSpecAbsolute.path(), name).toString());
                        case SourceSpecAbsolute.Remote sourceSpecAbsolute ->
                            new SourceSpecAbsolute.Remote(
                                    sourceSpecAbsolute.origin(),
                                    sourceSpecAbsolute.subpath().isEmpty()
                                            ? name
                                            : sourceSpecAbsolute.subpath() + "/" + name);
                        case SourceSpecAbsolute.Virtual sourceSpecAbsolute ->
                            throw new IllegalStateException("virtual bundle");
                    };
            var requestRes = ImportOverrides.apply(xx, loc, entry);
            ImportRequest request;
            switch (requestRes) {
                case EResult.Ok<ImportRequest> result -> request = result.value();
                case EResult.Failed<ImportRequest> result -> {
                    return result.failedReerr();
                }
            }
            var res = ImportRun.compileRequest(xx, loc, request);
            ImportRun.SpecOutcome outcome;
            switch (res) {
                case EResult.Ok<ImportRun.SpecOutcome> result -> outcome = result.value();
                case EResult.Failed<ImportRun.SpecOutcome> result -> {
                    return result.failedReerr();
                }
            }
            switch (outcome) {
                case ImportRun.SpecOutcome.Missing specOutcome -> {
                    reasons.add(specOutcome.reason());
                    continue;
                }
                case ImportRun.SpecOutcome.BundleOut specOutcome -> {}
                case ImportRun.SpecOutcome.ModuleOut specOutcome -> {}
            }
            return ImportRun.outcomeValue(xx, loc, outcome);
        }
        return EResult.err(loc, "bundle: no entry " + s.value() + ": " + String.join("; ", reasons));
    }
}
