package compilerxyz.main.eval.value.source;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.ImportOverrides;
import compilerxyz.main.eval.ImportRun;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.gen.AspectField;
import compilerxyz.main.syntax.SourceSpecAbsolute;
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
        EResult<ImportRun.SpecOutcome> res = EResult.err(loc, "bundle: no entry " + s.value());
        for (var name : new String[] {s.value(), s.value() + ".at", s.value() + ".atz"}) {
            var entry =
                    switch (type.base()) {
                        case SourceSpecAbsolute.Local l ->
                            new SourceSpecAbsolute.Local(Path.of(l.path(), name).toString());
                        case SourceSpecAbsolute.Remote r ->
                            new SourceSpecAbsolute.Remote(
                                    r.origin(), r.subpath().isEmpty() ? name : r.subpath() + "/" + name);
                        case SourceSpecAbsolute.Virtual v -> throw new IllegalStateException("virtual bundle");
                    };
            var requestRes = ImportOverrides.apply(xx, loc, entry);
            res = requestRes.hasErrors()
                    ? requestRes.reerr()
                    : ImportRun.compileRequest(xx, loc, requestRes.requireValue("bundle entry request"));
            if (!res.hasErrors()) break;
        }
        if (res.hasErrors()) return res.reerr();
        return ImportRun.outcomeValue(xx, loc, res.requireValue("bundle entry"));
    }
}
