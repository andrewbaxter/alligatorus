package compilerxyz.main.langhelp.tools;

import compilerxyz.main.safejson.JsonValue;
import compilerxyz.main.safejson.JsonValueArray;
import compilerxyz.main.safejson.JsonValueNull;
import compilerxyz.main.safejson.JsonValueNumberInt;
import compilerxyz.main.safejson.JsonValueObject;
import compilerxyz.main.safejson.JsonValueString;
import compilerxyz.main.safejson.JsonValues;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;
import compilerxyz.prelude.util.TSet;
import java.nio.file.Path;
import java.util.function.UnaryOperator;

public final class ToolLinks {
    private ToolLinks() {}

    public static final String KEY_COMMENT = "comment";
    public static final String KEY_CODE = "code";
    public static final String KEY_MODULE = "module";
    public static final String KEY_ELEMENT = "element";
    public static final String KEY_SOME = "some";
    public static final String KEY_NONE = "none";
    public static final String PATH_ANNOTATIONS_ATTACHED =
            ".variant." + ToolModule.KEY_ANNOTATION_ATTACHED + ".annotations";
    public static final String PATH_ANNOTATION_STANDALONE = ".variant." + ToolModule.KEY_ANNOTATION_STANDALONE;

    public record LinkTarget(Path module, long element) {}

    public record LinkMove(Path before, Path after, UnaryOperator<LinkTarget> retarget) {}

    public static JsonValue annotationRetarget(JsonValue annotation, LinkMove move) {
        return switch (annotation) {
            case JsonValueObject json -> {
                var comment = json.get(KEY_COMMENT);
                if (json.len() != 1 || comment.optIsNone()) yield annotation;
                var out = new TOrderedMap<String, JsonValue>();
                out.put(KEY_COMMENT, commentRetarget(comment.optUnwrap(), move));
                yield new JsonValueObject(out);
            }
            default -> annotation;
        };
    }

    private static JsonValue commentRetarget(JsonValue value, LinkMove move) {
        return switch (value) {
            case JsonValueObject json -> {
                var code = json.get(KEY_CODE);
                if (json.len() == 1 && code.optIsSome()) {
                    switch (code.optUnwrap()) {
                        case JsonValueObject codeObject -> {
                            var module =
                                    (JsonValueObject) codeObject.get(KEY_MODULE).optUnwrap();
                            var element = ((JsonValueNumberInt)
                                            codeObject.get(KEY_ELEMENT).optUnwrap())
                                    .value();
                            var some = module.get(KEY_SOME);
                            var file = some.optIsNone()
                                    ? move.before()
                                    : parentOf(move.before())
                                            .resolve(((JsonValueString) some.optUnwrap()).value())
                                            .toAbsolutePath()
                                            .normalize();
                            var linked = new LinkTarget(file, element);
                            var retargeted = move.retarget().apply(linked);
                            if (retargeted.equals(linked) && move.before().equals(move.after())) yield value;
                            var moduleOut = new TOrderedMap<String, JsonValue>();
                            if (retargeted.module().equals(move.after())) {
                                moduleOut.put(KEY_NONE, new JsonValueNull());
                            } else {
                                moduleOut.put(
                                        KEY_SOME,
                                        new JsonValueString(parentOf(move.after())
                                                .relativize(retargeted.module())
                                                .toString()));
                            }
                            var codeOut = new TOrderedMap<String, JsonValue>();
                            codeOut.put(KEY_MODULE, new JsonValueObject(moduleOut));
                            codeOut.put(KEY_ELEMENT, new JsonValueNumberInt(retargeted.element()));
                            var target = new TOrderedMap<String, JsonValue>();
                            target.put(KEY_CODE, new JsonValueObject(codeOut));
                            yield new JsonValueObject(target);
                        }
                        default -> {}
                    }
                }
                var out = new TOrderedMap<String, JsonValue>();
                for (var key : json.keys())
                    out.put(key, commentRetarget(json.get(key).optUnwrap(), move));
                yield new JsonValueObject(out);
            }
            case JsonValueArray json -> {
                var out = new TList<JsonValue>(json.len());
                for (var element : json.elements()) out.add(commentRetarget(element, move));
                yield new JsonValueArray(out);
            }
            default -> value;
        };
    }

    private static Path parentOf(Path file) {
        var parent = file.getParent();
        return parent == null ? Path.of("") : parent;
    }

    public static void moduleRetarget(
            SourceSpecAbsolute spec,
            TList<SourceExpr> roots,
            TSet<Long> skipped,
            LinkMove move,
            TList<ToolEdit> edits) {
        for (var root : roots) exprRetarget(spec, root, skipped, move, edits);
    }

    private static void exprRetarget(
            SourceSpecAbsolute spec, SourceExpr expr, TSet<Long> skipped, LinkMove move, TList<ToolEdit> edits) {
        if (skipped.contains(expr.id().value())) return;
        switch (expr.variant()) {
            case SourceExpr.AnnotationAttached variant -> {
                var annotations = new TList<JsonValue>(variant.annotations().size());
                for (var annotation : variant.annotations()) annotations.add(annotationRetarget(annotation, move));
                var before = new JsonValueArray(variant.annotations());
                var after = new JsonValueArray(annotations);
                if (!JsonValues.equal(before, after)) {
                    edits.add(new ToolEdit(spec, Opt.some(expr.id().value()), PATH_ANNOTATIONS_ATTACHED, after));
                }
            }
            case SourceExpr.AnnotationStandalone variant -> {
                var after = annotationRetarget(variant.annotation(), move);
                if (!JsonValues.equal(variant.annotation(), after)) {
                    edits.add(new ToolEdit(spec, Opt.some(expr.id().value()), PATH_ANNOTATION_STANDALONE, after));
                }
            }
            default -> {}
        }
        for (var child : ToolModule.children(expr)) exprRetarget(spec, child, skipped, move, edits);
    }
}
