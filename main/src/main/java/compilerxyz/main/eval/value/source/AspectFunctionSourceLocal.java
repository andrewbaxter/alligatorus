package compilerxyz.main.eval.value.source;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.gen.AspectFunction;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Opt;
import java.nio.file.Path;
import java.util.ArrayList;

public final class AspectFunctionSourceLocal implements AspectFunction {
    public static final AspectFunctionSourceLocal INSTANCE = new AspectFunctionSourceLocal();

    private AspectFunctionSourceLocal() {}

    public static SourceSpecAbsolute.Local localRelative(SourceSpecAbsolute.Local base, Path path) {
        if (path.isAbsolute())
            return new SourceSpecAbsolute.Local(path.normalize().toString());
        var dir = Path.of(base.path()).getParent();
        var baseDir = dir == null ? Path.of("") : dir;
        return new SourceSpecAbsolute.Local(baseDir.resolve(path).normalize().toString());
    }

    @Override
    public EResult<CodeValue> aspectFunctionCall(ExprContext xx, QExprId loc, CodeValue self, CodeValue argument) {
        var erb = new Erb(loc);
        var argOpt = erb.mustEr(SourceSpecs.argValue(loc, argument, "source.local"));
        if (argOpt.optIsNone()) return erb.failed();
        var relOpt = erb.mustEr(SourceSpecs.constString(xx, loc, argOpt.optUnwrap(), "source.local"));
        if (relOpt.optIsNone()) return erb.failed();
        var rel = relOpt.optUnwrap();
        var path = Path.of(rel);
        SourceSpecAbsolute abs;
        if (path.isAbsolute()) {
            abs = new SourceSpecAbsolute.Local(path.normalize().toString());
        } else {
            switch (xx.vx.ix.currentSpec) {
                case SourceSpecAbsolute.Virtual sourceSpecAbsolute -> {
                    return EResult.err(loc, "source.local: relative path is not allowed from a virtual module");
                }
                case SourceSpecAbsolute.Local sourceSpecAbsolute -> abs = localRelative(sourceSpecAbsolute, path);
                case SourceSpecAbsolute.Remote sourceSpecAbsolute -> {
                    if (sourceSpecAbsolute.subpath().isEmpty()) {
                        return EResult.err(
                                loc,
                                "source.local: relative path is only allowed from a bundle, not a single remote file");
                    }
                    var subpath = sourceSpecAbsolute.subpath();
                    var slashIdx = subpath.lastIndexOf('/');
                    var baseDir = slashIdx < 0 ? "" : subpath.substring(0, slashIdx);
                    var segs = new ArrayList<String>();
                    if (!baseDir.isEmpty()) {
                        for (var s : baseDir.split("/")) {
                            if (!s.isEmpty() && !s.equals(".")) segs.add(s);
                        }
                    }
                    for (var s : rel.split("/")) {
                        if (s.isEmpty() || s.equals(".")) continue;
                        if (s.equals("..")) {
                            if (segs.isEmpty()) {
                                return EResult.err(loc, "source.local: path escapes bundle root: " + rel);
                            }
                            segs.remove(segs.size() - 1);
                        } else {
                            segs.add(s);
                        }
                    }
                    abs = new SourceSpecAbsolute.Remote(sourceSpecAbsolute.origin(), String.join("/", segs));
                }
            }
        }
        var concatOpt = erb.mustEr(Eval.codeConcat(xx, loc, self.code(), argument.code()));
        if (concatOpt.optIsNone()) return erb.failed();
        return EResult.ok(new CodeValue(concatOpt.optUnwrap(), EvalOutcome.ofValue(SourceSpecs.spec(abs))));
    }

    @Override
    public Opt<Type> aspectFunctionExceptionType(ExprContext xx, QExprId loc, CodeValue self) {
        return Opt.none();
    }
}
