package compilerxyz.main.eval.builtin;

import com.google.gson.stream.JsonWriter;
import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.ArtifactBody;
import compilerxyz.main.artifact.ArtifactBodyExporter;
import compilerxyz.main.artifact.ArtifactExporter;
import compilerxyz.main.artifact.ArtifactIdSource;
import compilerxyz.main.eval.BindingId;
import compilerxyz.main.eval.BindingSlot;
import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstEval;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.DefinitionSet;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.EvalContext;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.EvalRes;
import compilerxyz.main.eval.Expr;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.ImportRequest;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.ReferenceKind;
import compilerxyz.main.eval.Scope;
import compilerxyz.main.eval.ScopeLevel;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.eval.binding.BindingSetterConsumed;
import compilerxyz.main.eval.dynamic.DynPanic;
import compilerxyz.main.eval.dynamic.DynRuntime;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.TargetDynamic;
import compilerxyz.main.eval.expr.ExprMatchBranch;
import compilerxyz.main.eval.expr.ExprRecordEntry;
import compilerxyz.main.eval.expr.StagedExprCell;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.eval.value.ValueDynamic;
import compilerxyz.main.eval.value.ValueDynamicSource;
import compilerxyz.main.eval.value.binding.BindingDynamicBinding;
import compilerxyz.main.eval.value.composite.TypeCompositeDynamic;
import compilerxyz.main.eval.value.empty.ValueEmpty;
import compilerxyz.main.eval.value.lower_empty.LowerEmpty;
import compilerxyz.main.eval.value.object.ArtifactExporterObjectConstPayload;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.eval.value.record.Record;
import compilerxyz.main.eval.value.record.RecordField;
import compilerxyz.main.gen.AspectBind;
import compilerxyz.main.gen.AspectUnion;
import compilerxyz.main.gen.Binding;
import compilerxyz.main.gen.BindingSetter;
import compilerxyz.main.gen.DefinitionSetBuilder;
import compilerxyz.main.gen.GenAspectDynamic;
import compilerxyz.main.gen.GenAspectNumericConst;
import compilerxyz.main.gen.GenLowerEmpty;
import compilerxyz.main.gen.ListStoreByte;
import compilerxyz.main.gen.ListStoreInt;
import compilerxyz.main.gen.OptionStoreDouble;
import compilerxyz.main.gen.OptionStoreLong;
import compilerxyz.main.gen.Target;
import compilerxyz.main.gen.Value;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.main.safejson.JsonValueArray;
import compilerxyz.main.safejson.JsonValueBoolean;
import compilerxyz.main.safejson.JsonValueNull;
import compilerxyz.main.safejson.JsonValueNumberFloat;
import compilerxyz.main.safejson.JsonValueNumberInt;
import compilerxyz.main.safejson.JsonValueObject;
import compilerxyz.main.safejson.JsonValueString;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.annotations.BuiltinCallSite;
import compilerxyz.prelude.annotations.BuiltinEvalContext;
import compilerxyz.prelude.annotations.BuiltinPath;
import compilerxyz.prelude.util.IOrderedMap;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.ProcessSpawn;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;
import compilerxyz.prelude.util.TSet;
import java.io.IOException;
import java.io.StringWriter;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.ArrayList;
import java.util.EnumSet;

public final class BuiltinBodies {
    private BuiltinBodies() {}

    @BuiltinPath(value = "eval.value_dynamic", scopeId = 5040L)
    @BuiltinEvalContext
    public static ValueDynamic valueDynamic(EvalContext vx, ValueDynamicSource source, Type type) {
        if (GenAspectDynamic.getMaybe(DefinitionSetBuilder.builderContext(vx), type)
                .optIsNone()) {
            throw new DynPanic("eval.value_dynamic: type " + type.typeDesc()
                    + " has no runtime form; a register is typed by a dynamic type");
        }
        return new ValueDynamic(source, type);
    }

    @BuiltinPath(value = "eval.value_from_source", scopeId = 5139L)
    public static Value valueFromSource(ExprContext xx, ValueDynamicSource source, Type type) {
        if (GenAspectDynamic.getMaybe(xx, type).optIsNone()) {
            throw new DynPanic("eval.value_from_source: type " + type.typeDesc()
                    + " has no runtime form; a register is typed by a dynamic type");
        }
        return DynUtil.valueFromSource(xx, type, source);
    }

    @BuiltinPath(value = "eval.value_source_of", scopeId = 5140L)
    public static Opt<ValueDynamicSource> valueSourceOf(ExprContext xx, Value value) {
        return DynUtil.sourceOf(xx, value);
    }

    @BuiltinPath(value = "eval.exporter_object_const", scopeId = 5041L)
    public static ArtifactExporter exporterObjectConst(Type payloadType) {
        return new ArtifactExporterObjectConstPayload(payloadType);
    }

    @BuiltinPath(value = "log", scopeId = 5001L)
    @BuiltinEvalContext
    public static void log(EvalContext vx, String message) {
        vx.log(message);
    }

    @BuiltinPath(value = "define", scopeId = 5002L)
    @BuiltinEvalContext
    @BuiltinCallSite
    public static DefinitionSetBuilder define(EvalContext vx, QExprId site) {
        if (vx.ix.definitionSetOpen.optIsSome() && !vx.ix.definitionSetOpen.optUnwrap().finished) {
            throw new DynPanic("Cannot open a definition set while another one is open: finish that one first");
        }
        var set = new DefinitionSet(vx.ix.defSetIdNext(site));
        vx.ix.definitionSetOpen = Opt.some(set);
        return new DefinitionSetBuilder(set);
    }

    @BuiltinPath(value = "types.record", scopeId = 5042L)
    public static Type record(TOrderedMap<ConstKey, Type> fields) {
        var out = new TOrderedMap<ConstKey, RecordField>();
        for (var entry : fields.entrySet()) {
            out.put(entry.getKey(), new RecordField.Dynamic(entry.getValue()));
        }
        return new Record(IOrderedMap.from(out));
    }

    @BuiltinPath(value = "eval.record_value", scopeId = 5082L)
    @BuiltinEvalContext
    public static EResult<Value> recordValue(
            EvalContext vx, QExprId loc, TOrderedMap<ConstKey, EResult<CodeValue>> fields) {
        var xx = DefinitionSetBuilder.builderContext(vx);
        var erb = new Erb(loc);
        for (var entry : fields.entrySet()) {
            var valueOpt = TypeCompositeDynamic.partValue(entry.getValue());
            if (valueOpt.optIsSome() && TypeCompositeDynamic.register(xx, valueOpt.optUnwrap())) {
                erb.errPush("record_value: field " + entry.getKey().constKeyToCanonical()
                        + " holds a runtime value of type "
                        + valueOpt.optUnwrap().valueType().typeDesc()
                        + "; a record of runtime values is made by the target's record");
            }
        }
        if (!erb.errors().isEmpty()) return erb.failed();
        return EResult.ok(TypeCompositeDynamic.hostValue(fields));
    }

    @BuiltinPath(value = "eval.constkey_int", scopeId = 5084L)
    public static ConstKey constkeyInt(long index) {
        return ConstKey.ofIndex(index);
    }

    @BuiltinPath(value = "eval.constkeys_canonical", scopeId = 5085L)
    public static TList<ConstKey> constkeysCanonical(TList<ConstKey> keys) {
        var out = new TList<ConstKey>(keys.size());
        out.addAll(keys);
        out.sort(ConstKey.CANONICAL_ORDER);
        return out;
    }

    @BuiltinPath(value = "eval.constkey_canonical", scopeId = 5086L)
    public static String constkeyCanonical(ConstKey key) {
        return key.constKeyToCanonical();
    }

    @BuiltinPath(value = "types.tuple", scopeId = 5043L)
    public static Type tuple(TList<Type> elements) {
        var out = new TList<RecordField>(elements.size());
        for (var element : elements) {
            out.add(new RecordField.Dynamic(element));
        }
        return Record.positional(out);
    }

    @BuiltinPath(value = "eval.scope", scopeId = 5006L)
    public static Scope scope(EvalContext vx, TOrderedMap<ConstKey, Binding> entries) {
        var scope = new Scope(vx);
        scope.pushAll(entries);
        return scope;
    }

    @BuiltinPath(value = "eval.scope_nested", scopeId = 5127L)
    public static Scope scopeNested(ExprContext xx, TOrderedMap<ConstKey, Binding> entries) {
        var scope = new Scope(xx.vx, xx.scope.body);
        scope.pushAll(entries);
        return scope;
    }

    @BuiltinPath(value = "eval.scope_body", scopeId = 5126L)
    public static Unique scopeBody(ExprContext xx) {
        return xx.scope.body;
    }

    @BuiltinPath(value = "eval.scope_bindings", scopeId = 5135L)
    public static TList<Binding> scopeBindings(ExprContext xx) {
        var out = new TList<Binding>();
        for (int i = 0; i < xx.scope.levelCount(); i++) {
            switch (xx.scope.levelAt(i)) {
                case ScopeLevel.Entry scopeLevel -> out.add(scopeLevel.binding);
                case ScopeLevel.Temp scopeLevel -> {}
                case ScopeLevel.Place scopeLevel -> {}
                case ScopeLevel.Labeled scopeLevel -> {}
                case ScopeLevel.Catch scopeLevel -> {}
                case ScopeLevel.Finally scopeLevel -> {}
            }
        }
        return out;
    }

    @BuiltinPath(value = "eval.scope_temp_types", scopeId = 5136L)
    public static TList<Type> scopeTempTypes(ExprContext xx) {
        var out = new TList<Type>();
        for (int i = 0; i < xx.scope.levelCount(); i++) {
            switch (xx.scope.levelAt(i)) {
                case ScopeLevel.Temp scopeLevel -> out.add(scopeLevel.value.valueType());
                case ScopeLevel.Place scopeLevel -> out.add(scopeLevel.value.valueType());
                case ScopeLevel.Entry scopeLevel -> {}
                case ScopeLevel.Labeled scopeLevel -> {}
                case ScopeLevel.Catch scopeLevel -> {}
                case ScopeLevel.Finally scopeLevel -> {}
            }
        }
        return out;
    }

    @BuiltinPath(value = "eval.eval_context", scopeId = 5009L)
    @BuiltinEvalContext
    public static EvalContext evalContext(EvalContext vx) {
        return EvalContext.evalContextSibling(vx);
    }

    @BuiltinPath(value = "eval.const_origin", scopeId = 5141L)
    public static Opt<QExprId> constOrigin(ExprContext xx, Value value) {
        return DynUtil.literalOrigin(xx, new CodeValue(Code.none(xx.vx.ix.rootLoc()), EvalOutcome.ofValue(value)));
    }

    @BuiltinPath(value = "eval.fresh_unique", scopeId = 5016L)
    @BuiltinEvalContext
    @BuiltinCallSite
    public static Unique freshUnique(EvalContext vx, QExprId site) {
        return DynRuntime.freshUnique(vx, site);
    }

    @BuiltinPath(value = "eval.str_to_json", scopeId = 5003L)
    public static String strToJson(String s) {
        try {
            var stringWriter = new StringWriter();
            var writer = new JsonWriter(stringWriter);
            writer.value(s);
            writer.close();
            return stringWriter.toString();
        } catch (IOException e) {
            throw new AssertionError("In-memory IO failed", e);
        }
    }

    @BuiltinPath(value = "source.same", scopeId = 5079L)
    public static boolean sourceSame(SourceSpecAbsolute a, SourceSpecAbsolute b) {
        return a.sourceSpecAbsoluteSpecKey().equals(b.sourceSpecAbsoluteSpecKey());
    }

    @BuiltinPath(value = "source.request", scopeId = 5081L)
    public static ImportRequest sourceRequest(SourceSpecAbsolute spec, TOrderedMap<String, String> headers) {
        return new ImportRequest(spec, headers);
    }

    @BuiltinPath(value = "source.subpath", scopeId = 5080L)
    public static SourceSpecAbsolute sourceSubpath(SourceSpecAbsolute spec, String subpath) {
        return switch (spec) {
            case SourceSpecAbsolute.Remote sourceSpecAbsolute ->
                new SourceSpecAbsolute.Remote(sourceSpecAbsolute.origin(), subpath);
            case SourceSpecAbsolute.Local sourceSpecAbsolute ->
                throw new DynPanic("source.subpath: only remote specs have a subpath; got a local spec");
            case SourceSpecAbsolute.Virtual sourceSpecAbsolute ->
                throw new DynPanic("source.subpath: only remote specs have a subpath; got a virtual spec");
        };
    }

    @BuiltinPath(value = "exec", scopeId = 5047L)
    @BuiltinEvalContext
    public static ExecRun exec(
            EvalContext vx,
            String command,
            TList<String> args,
            TOrderedMap<String, String> env,
            TOrderedMap<String, byte[]> files,
            TList<String> executables,
            Opt<ListStoreInt> successCodes,
            Opt<ExecNixpkgs> nixpkgs) {
        int[] success;
        if (successCodes.optIsSome()) {
            var store = successCodes.optUnwrap();
            success = new int[store.size()];
            for (int i = 0; i < success.length; i++) success[i] = store.get(i);
        } else {
            success = new int[] {0};
        }
        Path root;
        try {
            root = Files.createTempDirectory("allig-exec");
        } catch (IOException e) {
            throw new DynPanic("exec: cannot create sandbox directory: " + e.getMessage());
        }
        vx.ix.execSandboxes.register(root);
        var fs = root.resolve("fs");
        var stdoutFile = root.resolve("stdout");
        var stderrFile = root.resolve("stderr");
        try {
            Files.createDirectory(fs);
            var written = new TSet<Path>();
            for (var entry : files.entrySet()) {
                var rel = Path.of(entry.getKey());
                if (rel.isAbsolute()) throw new DynPanic("exec: path must be relative: " + entry.getKey());
                var target = fs.resolve(rel).normalize();
                if (!target.startsWith(fs) || target.equals(fs)) {
                    throw new DynPanic("exec: path escapes the sandbox directory: " + entry.getKey());
                }
                var parent = target.getParent();
                if (parent != null) Files.createDirectories(parent);
                Files.write(target, entry.getValue());
                written.add(target);
            }
            for (var key : executables) {
                var target = fs.resolve(Path.of(key)).normalize();
                if (!written.contains(target)) {
                    throw new DynPanic("exec: executable is not among the files: " + key);
                }
                Files.setPosixFilePermissions(
                        target,
                        EnumSet.of(
                                PosixFilePermission.OWNER_READ,
                                PosixFilePermission.OWNER_WRITE,
                                PosixFilePermission.OWNER_EXECUTE));
            }
        } catch (IOException e) {
            throw new DynPanic("exec: cannot populate sandbox directory: " + e.getMessage());
        }
        var argv = new ArrayList<String>(args.size() + 1);
        if (nixpkgs.optIsSome() && !command.contains("/")) {
            var pinnedPath = vx.ix.execNix.execNixPath(nixpkgs.optUnwrap());
            Opt<String> found = Opt.none();
            for (var dir : pinnedPath.split(":")) {
                var candidate = Path.of(dir, command);
                if (Files.isExecutable(candidate) && !Files.isDirectory(candidate)) {
                    found = Opt.some(candidate.toString());
                    break;
                }
            }
            if (found.optIsNone()) {
                throw new DynPanic("exec: " + command + " is not provided by the pinned packages "
                        + nixpkgs.optUnwrap().packages());
            }
            argv.add(found.optUnwrap());
        } else {
            argv.add(command);
        }
        for (var arg : args) argv.add(arg);
        var pb = new ProcessBuilder(argv)
                .directory(fs.toFile())
                .redirectInput(ProcessBuilder.Redirect.from(Path.of("/dev/null").toFile()))
                .redirectOutput(stdoutFile.toFile())
                .redirectError(stderrFile.toFile());
        if (nixpkgs.optIsSome()) pb.environment().put("PATH", vx.ix.execNix.execNixPath(nixpkgs.optUnwrap()));
        for (var entry : env.entrySet()) pb.environment().put(entry.getKey(), entry.getValue());
        Process process;
        try {
            process = ProcessSpawn.spawnStart(pb);
        } catch (IOException e) {
            throw new DynPanic("exec: cannot start " + command + ": " + e.getMessage());
        }
        return new ExecRun(fs, stdoutFile, stderrFile, process, command, success);
    }

    @BuiltinPath(value = "exec_nixpkgs", scopeId = 5142L)
    public static ExecNixpkgs execNixpkgs(String url, String sha256, TList<String> packages) {
        return new ExecNixpkgs(url, sha256, packages);
    }

    @BuiltinPath(value = "app", scopeId = 5048L)
    public static App app(Opt<String> executor, byte[] bytes) {
        return new App(executor, bytes);
    }

    @BuiltinPath(value = "dir", scopeId = 5052L)
    public static Dir dir(TOrderedMap<String, byte[]> files) {
        return new Dir(files);
    }

    @BuiltinPath(value = "dir_html", scopeId = 5143L)
    public static DirHtml dirHtml(TOrderedMap<String, byte[]> files) {
        return new DirHtml(files);
    }

    @BuiltinPath(value = "eval.str_utf8", scopeId = 5044L)
    public static byte[] strUtf8(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    @BuiltinPath(value = "eval.bytes_from_list", scopeId = 5137L)
    public static byte[] bytesFromList(ListStoreByte bytes) {
        var out = new byte[bytes.size()];
        for (int i = 0; i < out.length; i++) out[i] = bytes.get(i);
        return out;
    }

    @BuiltinPath(value = "eval.bytes_to_list", scopeId = 5138L)
    public static ListStoreByte bytesToList(byte[] bytes) {
        var out = new ListStoreByte();
        for (var b : bytes) out.add(b);
        return out;
    }

    @BuiltinPath(value = "eval.str_to_long", scopeId = 5090L)
    public static OptionStoreLong strToLong(String s) {
        try {
            return OptionStoreLong.some(Long.parseLong(s));
        } catch (NumberFormatException e) {
            return OptionStoreLong.none();
        }
    }

    @BuiltinPath(value = "eval.str_to_ulong", scopeId = 5091L)
    public static OptionStoreLong strToUlong(String s) {
        try {
            return OptionStoreLong.some(Long.parseUnsignedLong(s));
        } catch (NumberFormatException e) {
            return OptionStoreLong.none();
        }
    }

    @BuiltinPath(value = "eval.str_to_double", scopeId = 5092L)
    public static OptionStoreDouble strToDouble(String s) {
        if (s.isEmpty() || !(Character.isDigit(s.charAt(0)) || s.charAt(0) == '-')) return OptionStoreDouble.none();
        for (int i = 0; i < s.length(); i++) {
            var c = s.charAt(i);
            if (!(Character.isDigit(c) || c == '-' || c == '+' || c == '.' || c == 'e' || c == 'E')) {
                return OptionStoreDouble.none();
            }
        }
        try {
            return OptionStoreDouble.some(Double.parseDouble(s));
        } catch (NumberFormatException e) {
            return OptionStoreDouble.none();
        }
    }

    @BuiltinPath(value = "eval.double_to_bits", scopeId = 5093L)
    public static long doubleToBits(double value) {
        return Double.doubleToRawLongBits(value);
    }

    @BuiltinPath(value = "eval.double_from_bits", scopeId = 5094L)
    public static double doubleFromBits(long bits) {
        return Double.longBitsToDouble(bits);
    }

    @BuiltinPath(value = "eval.float_to_bits", scopeId = 5095L)
    public static int floatToBits(float value) {
        return Float.floatToRawIntBits(value);
    }

    @BuiltinPath(value = "eval.float_from_bits", scopeId = 5096L)
    public static float floatFromBits(int bits) {
        return Float.intBitsToFloat(bits);
    }

    @BuiltinPath(value = "eval.str_from_utf8", scopeId = 5050L)
    public static Opt<String> strFromUtf8(ListStoreByte bytes) {
        var raw = new byte[bytes.size()];
        for (int i = 0; i < raw.length; i++) raw[i] = bytes.get(i);
        try {
            return Opt.some(StandardCharsets.UTF_8
                    .newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(raw))
                    .toString());
        } catch (CharacterCodingException e) {
            return Opt.none();
        }
    }

    @BuiltinPath(value = "eval.constkey_str", scopeId = 5004L)
    public static Opt<String> constkeyStr(ConstKey key) {
        return switch (key) {
            case ConstKey.Str s -> Opt.some(s.value());
            default -> Opt.none();
        };
    }

    @BuiltinPath(value = "eval.constkey_extract", scopeId = 5089L)
    public static Opt<ConstKey> constkeyExtract(ExprContext xx, QExprId loc, Value value) {
        return switch (Eval.extractConstKey(xx, loc, value)) {
            case EResult.Ok<ConstKey> result -> Opt.some(result.value());
            case EResult.Failed<ConstKey> result -> Opt.none();
        };
    }

    @BuiltinPath(value = "eval.code_value", scopeId = 5005L)
    public static CodeValue codevalue(Code code, Value value) {
        return new CodeValue(code, EvalOutcome.ofValue(value));
    }

    @BuiltinPath(value = "eval.const_eval", scopeId = 5008L)
    public static EResult<CodeValue> constEval(ExprContext xx, QExprId loc, StagedExprCell staged) {
        var exprAst = MustCast.mustCast(Expr.class, staged.value());
        var sited =
                new ExprContext(xx.scope, xx.target, xx.vx, xx.compileConfig, xx.currentExceptionType, Opt.some(loc));
        return constEvalResult(ConstEval.constEvalAt(sited, exprAst.loc().withSite(sited.site), exprAst));
    }

    public static EResult<CodeValue> constEvalResult(EResult<EvalRes> evalResult) {
        return switch (evalResult) {
            case EResult.Ok<EvalRes> result -> EResult.ok(result.value().cv());
            case EResult.Mixed<EvalRes> result -> EResult.mixed(result.value().cv(), result.errors());
            case EResult.Errs<EvalRes> result -> result.failedReerr();
        };
    }

    @BuiltinPath(value = "eval.expr_context", scopeId = 5017L)
    public static ExprContext exprContext(Scope scope, Target target, EvalContext vx, Opt<Type> exceptionType) {
        return new ExprContext(scope, target, vx, vx.ix.compileConfig, exceptionType, Opt.none());
    }

    @BuiltinPath(value = "eval.target_dynamic", scopeId = 5081L)
    public static Target targetDynamic() {
        return new TargetDynamic(Opt.none());
    }

    @BuiltinPath(value = "eval.code_none", scopeId = 5018L)
    public static Code codeNone(QExprId loc) {
        return Code.none(loc);
    }

    @BuiltinPath(value = "eval.const_numeric_to_str", scopeId = 5031L)
    public static String constNumericToStr(ExprContext xx, Value value) {
        var aspOpt = GenAspectNumericConst.getMaybe(xx, value.valueType());
        if (aspOpt.optIsNone()) {
            throw new DynPanic("const_numeric_to_str: value type "
                    + value.valueType().typeDesc() + " has no const numeric aspect");
        }
        var asp = aspOpt.optUnwrap();
        var n = asp.aspectNumericConstGet(value);
        return switch (asp.aspectNumericConstKind()) {
            case UBYTE -> Integer.toString(Byte.toUnsignedInt(n.byteValue()));
            case USHORT -> Integer.toString(Short.toUnsignedInt(n.shortValue()));
            case UINT -> Integer.toUnsignedString(n.intValue());
            case ULONG -> Long.toUnsignedString(n.longValue());
            case BYTE, SHORT, INT, LONG, FLOAT, DOUBLE -> n.toString();
        };
    }

    @BuiltinPath(value = "eval.binding_setter_consumed", scopeId = 5032L)
    public static BindingSetter bindingSetterConsumed() {
        return new BindingSetterConsumed();
    }

    @BuiltinPath(value = "eval.value_object_const", scopeId = 5038L)
    public static ValueObjectConst valueObjectConst(Type type, Object data) {
        return new ValueObjectConst(type, data);
    }

    @BuiltinPath(value = "eval.value_empty", scopeId = 5060L)
    public static Value valueEmpty(Type type) {
        return new ValueEmpty(type);
    }

    @BuiltinPath(value = "eval.binding_dynamic", scopeId = 5045L)
    public static Binding bindingDynamic(BindingId dynamicKey, Type type) {
        return new BindingDynamicBinding(dynamicKey, type);
    }

    @BuiltinPath(value = "eval.lower_empty", scopeId = 5080L)
    @BuiltinEvalContext
    public static Value lowerEmpty(EvalContext vx, Type type) {
        var xx = DefinitionSetBuilder.builderContext(vx);
        return new ValueObjectConst(TypeForms.constForm(xx, GenLowerEmpty.dynamicType()), new LowerEmpty(type));
    }

    @BuiltinPath(value = "eval.exit_value", scopeId = 5053L)
    public static Target.ExitValue exitValue(boolean carries, CodeValue cv) {
        return new Target.ExitValue(carries, cv);
    }

    @BuiltinPath(value = "eval.type_merge_default", scopeId = 5134L)
    public static EResult<Type> typeMergeDefault(ExprContext xx, QExprId loc, Type self, TList<Type> others) {
        return Type.typeMergeDefault(xx, loc, self, others);
    }

    @BuiltinPath(value = "eval.reference_kind_ref", scopeId = 5129L)
    public static ReferenceKind referenceKindRef() {
        return new ReferenceKind.Ref();
    }

    @BuiltinPath(value = "eval.reference_kind_mut", scopeId = 5130L)
    public static ReferenceKind referenceKindMut() {
        return new ReferenceKind.Mut();
    }

    @BuiltinPath(value = "eval.initial_bind_result", scopeId = 5099L)
    public static Target.InitialBindResult initialBindResult(Binding binding, BindingSlot slot) {
        return new Target.InitialBindResult(binding, slot);
    }

    @BuiltinPath(value = "eval.json_null", scopeId = 5065L)
    public static JsonValue jsonNull() {
        return new JsonValueNull();
    }

    @BuiltinPath(value = "eval.json_bool", scopeId = 5066L)
    public static JsonValue jsonBool(boolean value) {
        return new JsonValueBoolean(value);
    }

    @BuiltinPath(value = "eval.json_int", scopeId = 5067L)
    public static JsonValue jsonInt(long value) {
        return new JsonValueNumberInt(value);
    }

    @BuiltinPath(value = "eval.json_float", scopeId = 5068L)
    public static JsonValue jsonFloat(double value) {
        return new JsonValueNumberFloat(value);
    }

    @BuiltinPath(value = "eval.json_string", scopeId = 5069L)
    public static JsonValue jsonString(String value) {
        return new JsonValueString(value);
    }

    @BuiltinPath(value = "eval.json_array", scopeId = 5070L)
    public static JsonValue jsonArray(TList<JsonValue> elements) {
        return new JsonValueArray(elements);
    }

    @BuiltinPath(value = "eval.json_object", scopeId = 5071L)
    public static JsonValue jsonObject(TOrderedMap<String, JsonValue> entries) {
        return new JsonValueObject(entries);
    }

    @BuiltinPath(value = "eval.artifact_ref", scopeId = 5072L)
    public static Artifact artifactRef(ArtifactIdSource id) {
        return new Artifact.Ref(id);
    }

    @BuiltinPath(value = "eval.artifact_inline", scopeId = 5073L)
    public static Artifact artifactInline(ArtifactBody body) {
        return new Artifact.Inline(body);
    }

    @BuiltinPath(value = "eval.artifact_body", scopeId = 5074L)
    public static ArtifactBody artifactBody(JsonValue data, ArtifactBodyExporter exporter) {
        return new ArtifactBody(data, exporter);
    }

    @BuiltinPath(value = "eval.artifact_body_exporter_body", scopeId = 5075L)
    public static ArtifactBodyExporter artifactBodyExporterBody(ArtifactBody inner) {
        return new ArtifactBodyExporter.Body(inner);
    }

    @BuiltinPath(value = "eval.artifact_body_exporter_root", scopeId = 5076L)
    public static ArtifactBodyExporter artifactBodyExporterRoot() {
        return new ArtifactBodyExporter.Root();
    }

    @BuiltinPath(value = "eval.artifact_body_exporter_source_ref", scopeId = 5077L)
    public static ArtifactBodyExporter artifactBodyExporterSourceRef(ArtifactIdSource id) {
        return new ArtifactBodyExporter.SourceRef(id);
    }

    @BuiltinPath(value = "eval.aspect_union_variant", scopeId = 5054L)
    public static AspectUnion.Variant aspectUnionVariant(ConstKey key, Type type) {
        return new AspectUnion.Variant(key, type);
    }

    @BuiltinPath(value = "eval.bind_result", scopeId = 5015L)
    public static AspectBind.BindResult bindResult(Code code, Binding binding) {
        return new AspectBind.BindResult(code, binding);
    }

    @BuiltinPath(value = "eval.drop_value", scopeId = 5020L)
    public static EResult<Opt<CodeValue>> dropValue(ExprContext xx, QExprId loc, CodeValue cv) {
        return Eval.dropValue(xx, loc, cv);
    }

    @BuiltinPath(value = "eval.cast_value", scopeId = 5033L)
    public static EResult<CodeValue> castValue(ExprContext xx, QExprId loc, Type type, CodeValue cv) {
        return Eval.typecheckConvert(xx, loc, type, cv);
    }

    @BuiltinPath(value = "eval.code_value_no_value", scopeId = 5034L)
    public static CodeValue codevalueNoValue(Code code) {
        return new CodeValue(code, EvalOutcome.NO_VALUE);
    }

    @BuiltinPath(value = "eval.code_value_control_ended", scopeId = 5035L)
    public static CodeValue codevalueControlEnded(Code code) {
        return new CodeValue(code, EvalOutcome.CONTROL_ENDED);
    }

    @BuiltinPath(value = "eval.const_numeric_to_double", scopeId = 5036L)
    public static double constNumericToDouble(ExprContext xx, Value value) {
        var aspOpt = GenAspectNumericConst.getMaybe(xx, value.valueType());
        if (aspOpt.optIsNone()) {
            throw new DynPanic("const_numeric_to_double: value type "
                    + value.valueType().typeDesc() + " has no const numeric aspect");
        }
        var asp = aspOpt.optUnwrap();
        var n = asp.aspectNumericConstGet(value);
        return switch (asp.aspectNumericConstKind()) {
            case UBYTE -> Byte.toUnsignedInt(n.byteValue());
            case USHORT -> Short.toUnsignedInt(n.shortValue());
            case UINT -> Integer.toUnsignedLong(n.intValue());
            case ULONG -> new BigInteger(Long.toUnsignedString(n.longValue())).doubleValue();
            case BYTE, SHORT, INT, LONG, FLOAT, DOUBLE -> n.doubleValue();
        };
    }

    @BuiltinPath(value = "eval.expr_loc", scopeId = 5037L)
    public static QExprId exprLoc(StagedExprCell staged) {
        var exprAst = MustCast.mustCast(Expr.class, staged.value());
        return exprAst.loc();
    }

    private static Expr exprOf(StagedExprCell staged) {
        return MustCast.mustCast(Expr.class, staged.value());
    }

    private static TList<Expr> exprsOf(TList<StagedExprCell> staged) {
        var out = new TList<Expr>(staged.size());
        for (var cell : staged) out.add(exprOf(cell));
        return out;
    }

    @BuiltinPath(value = "eval.expr_record_entry", scopeId = 5055L)
    public static ExprRecordEntry exprRecordEntry(StagedExprCell key, StagedExprCell value) {
        return new ExprRecordEntry(key, value);
    }

    @BuiltinPath(value = "eval.expr_record", scopeId = 5056L)
    public static StagedExprCell exprRecord(QExprId loc, TList<ExprRecordEntry> entries) {
        var out = new TList<Expr.RecordEntry>(entries.size());
        for (var entry : entries) {
            out.add(new Expr.RecordEntry(exprOf(entry.key()), exprOf(entry.value())));
        }
        return new StagedExprCell(new Expr(loc, new Expr.Record(out)));
    }

    @BuiltinPath(value = "eval.expr_tuple", scopeId = 5057L)
    public static StagedExprCell exprTuple(QExprId loc, TList<StagedExprCell> elements) {
        return new StagedExprCell(new Expr(loc, new Expr.Tuple(exprsOf(elements))));
    }

    @BuiltinPath(value = "eval.expr_seq", scopeId = 5058L)
    public static StagedExprCell exprSeq(QExprId loc, TList<StagedExprCell> exprs, boolean returnStop) {
        return new StagedExprCell(new Expr(loc, new Expr.Seq(exprsOf(exprs), returnStop)));
    }

    @BuiltinPath(value = "eval.expr_match_branch", scopeId = 5097L)
    public static ExprMatchBranch exprMatchBranch(StagedExprCell condition, StagedExprCell body) {
        return new ExprMatchBranch(condition, body);
    }

    @BuiltinPath(value = "eval.expr_match", scopeId = 5098L)
    public static StagedExprCell exprMatch(
            QExprId loc,
            StagedExprCell base,
            StagedExprCell elementKey,
            TList<ExprMatchBranch> cases,
            Opt<StagedExprCell> fallback) {
        var out = new TList<Expr.MatchBranch>(cases.size());
        for (var c : cases) out.add(new Expr.MatchBranch(exprOf(c.condition()), exprOf(c.body())));
        Opt<Expr> fb = fallback.optIsSome() ? Opt.some(exprOf(fallback.optUnwrap())) : Opt.none();
        return new StagedExprCell(new Expr(loc, new Expr.Match(exprOf(base), out, exprOf(elementKey), fb)));
    }
}
