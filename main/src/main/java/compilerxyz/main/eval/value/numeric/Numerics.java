package compilerxyz.main.eval.value.numeric;

import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.JumpKey;
import compilerxyz.main.eval.NumericKind;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.TypeImmutable;
import compilerxyz.main.eval.dynamic.CodeDynamicReg;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaBytecodeReg;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JavaInternalName;
import compilerxyz.main.eval.dynamic.JavaMethodDescriptor;
import compilerxyz.main.eval.dynamic.JvmSort;
import compilerxyz.main.eval.value.ValueDynamicSource;
import compilerxyz.main.eval.value.bool.TypeBoolConst;
import compilerxyz.main.eval.value.bool.TypeBoolDynamic;
import compilerxyz.main.eval.value.byte_.TypeByteConst;
import compilerxyz.main.eval.value.byte_.TypeByteDynamic;
import compilerxyz.main.eval.value.double_.TypeDoubleConst;
import compilerxyz.main.eval.value.double_.TypeDoubleDynamic;
import compilerxyz.main.eval.value.float_.TypeFloatConst;
import compilerxyz.main.eval.value.float_.TypeFloatDynamic;
import compilerxyz.main.eval.value.int_.TypeIntConst;
import compilerxyz.main.eval.value.int_.TypeIntDynamic;
import compilerxyz.main.eval.value.long_.TypeLongConst;
import compilerxyz.main.eval.value.long_.TypeLongDynamic;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.eval.value.short_.TypeShortConst;
import compilerxyz.main.eval.value.short_.TypeShortDynamic;
import compilerxyz.main.eval.value.ubyte.TypeUbyteConst;
import compilerxyz.main.eval.value.ubyte.TypeUbyteDynamic;
import compilerxyz.main.eval.value.uint.TypeUintConst;
import compilerxyz.main.eval.value.uint.TypeUintDynamic;
import compilerxyz.main.eval.value.ulong.TypeUlongConst;
import compilerxyz.main.eval.value.ulong.TypeUlongDynamic;
import compilerxyz.main.eval.value.ushort.TypeUshortConst;
import compilerxyz.main.eval.value.ushort.TypeUshortDynamic;
import compilerxyz.main.gen.GenAspectInt;
import compilerxyz.main.gen.GenAspectNumericConst;
import compilerxyz.main.gen.GenAspectNumericDynamic;
import compilerxyz.main.gen.GenCodegenDescriptors;
import compilerxyz.main.gen.GenTrivialIdentityAspects;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.IMap;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import java.math.BigDecimal;
import java.math.BigInteger;
import org.objectweb.asm.Opcodes;

public final class Numerics {
    private Numerics() {}

    public enum Op {
        ADD,
        SUB,
        MUL,
        DIV,
        MOD,
        AND,
        OR,
        XOR,
        SHL,
        SHR,
        USHR,
        EQ,
        NE,
        LT,
        LE,
        GT,
        GE;

        boolean comparison() {
            return this == EQ || this == NE || this == LT || this == LE || this == GT || this == GE;
        }

        boolean ordered() {
            return this == LT || this == LE || this == GT || this == GE;
        }

        boolean shift() {
            return this == SHL || this == SHR || this == USHR;
        }

        String symbol() {
            return name().toLowerCase();
        }
    }

    public enum Unary {
        NEG,
        BITNOT
    }

    public static Type constType(NumericKind k) {
        return switch (k) {
            case BYTE -> new TypeByteConst();
            case SHORT -> new TypeShortConst();
            case INT -> new TypeIntConst();
            case LONG -> new TypeLongConst();
            case FLOAT -> new TypeFloatConst();
            case DOUBLE -> new TypeDoubleConst();
            case UBYTE -> new TypeUbyteConst();
            case USHORT -> new TypeUshortConst();
            case UINT -> new TypeUintConst();
            case ULONG -> new TypeUlongConst();
        };
    }

    public static Type dynamicType(NumericKind k) {
        return switch (k) {
            case BYTE -> new TypeByteDynamic();
            case SHORT -> new TypeShortDynamic();
            case INT -> new TypeIntDynamic();
            case LONG -> new TypeLongDynamic();
            case FLOAT -> new TypeFloatDynamic();
            case DOUBLE -> new TypeDoubleDynamic();
            case UBYTE -> new TypeUbyteDynamic();
            case USHORT -> new TypeUshortDynamic();
            case UINT -> new TypeUintDynamic();
            case ULONG -> new TypeUlongDynamic();
        };
    }

    public static Value constValue(NumericKind k, Number n) {
        Object boxed =
                switch (k) {
                    case BYTE, UBYTE -> (byte) n.longValue();
                    case SHORT, USHORT -> (short) n.longValue();
                    case INT, UINT -> (int) n.longValue();
                    case LONG, ULONG -> n.longValue();
                    case FLOAT -> n.floatValue();
                    case DOUBLE -> n.doubleValue();
                };
        return new ValueObjectConst(constType(k), boxed);
    }

    private record Operand(NumericKind kind, boolean isConst, Value value) {}

    private static Opt<Operand> classify(ExprContext xx, Value v) {
        var t = v.valueType();
        var constOpt = GenAspectNumericConst.getMaybe(xx, t);
        if (constOpt.optIsSome()) {
            return Opt.some(new Operand(constOpt.optUnwrap().aspectNumericConstKind(), true, v));
        }
        var dynOpt = GenAspectNumericDynamic.getMaybe(xx, t);
        if (dynOpt.optIsSome()) {
            return Opt.some(new Operand(dynOpt.optUnwrap().aspectNumericDynamicKind(xx), false, v));
        }
        if (GenAspectInt.getMaybe(xx, t).optIsSome()) {
            return Opt.some(new Operand(NumericKind.LONG, true, v));
        }
        return Opt.none();
    }

    private static Number constNumber(ExprContext xx, Value v) {
        var a = GenAspectNumericConst.getMaybe(xx, v.valueType());
        if (a.optIsSome()) {
            return a.optUnwrap().aspectNumericConstGet(v);
        }
        var i = GenAspectInt.getMaybe(xx, v.valueType());
        if (i.optIsSome()) {
            return i.optUnwrap().aspectIntGet(v);
        }
        throw new IllegalStateException("Numerics::constNumber: value is not a numeric constant");
    }

    private static EResult<Operand> constAdopt(ExprContext xx, QExprId loc, Op op, Operand c, NumericKind kind) {
        var n = constNumber(xx, c.value());
        if (!kind.integral()) {
            return EResult.ok(new Operand(kind, true, constValue(kind, constDouble(c.kind(), n))));
        }
        var exact = exactInteger(c.kind(), n, kind);
        if (exact.optIsNone()) {
            return EResult.err(
                    loc,
                    "Numerics::" + op.symbol() + ": constant " + n + " is not representable as "
                            + kind.name().toLowerCase());
        }
        return EResult.ok(
                new Operand(kind, true, constValue(kind, exact.optUnwrap().longValue())));
    }

    private static double constDouble(NumericKind from, Number n) {
        return switch (from) {
            case UBYTE, USHORT, UINT, ULONG -> new BigInteger(Long.toUnsignedString(ulongVal(from, n))).doubleValue();
            case BYTE, SHORT, INT, LONG, FLOAT, DOUBLE -> n.doubleValue();
        };
    }

    public static Opt<BigInteger> constInteger(NumericKind kind, Number n) {
        return switch (kind) {
            case BYTE, SHORT, INT, LONG -> Opt.some(BigInteger.valueOf(n.longValue()));
            case UBYTE, USHORT, UINT, ULONG -> Opt.some(new BigInteger(Long.toUnsignedString(ulongVal(kind, n))));
            case FLOAT, DOUBLE -> {
                var d = n.doubleValue();
                yield Double.isFinite(d) && d == Math.rint(d)
                        ? Opt.some(new BigDecimal(d).toBigIntegerExact())
                        : Opt.<BigInteger>none();
            }
        };
    }

    private static Opt<BigInteger> exactInteger(NumericKind from, Number n, NumericKind to) {
        var exact = constInteger(from, n);
        if (exact.optIsNone()) return exact;
        var w = to.intWidth();
        var min = to.unsigned()
                ? BigInteger.ZERO
                : BigInteger.ONE.shiftLeft(w - 1).negate();
        var max = (to.unsigned() ? BigInteger.ONE.shiftLeft(w) : BigInteger.ONE.shiftLeft(w - 1))
                .subtract(BigInteger.ONE);
        if (exact.optUnwrap().compareTo(min) < 0 || exact.optUnwrap().compareTo(max) > 0) return Opt.none();
        return exact;
    }

    private static Opt<Value> valueOf(CodeValue cv) {
        if (cv.value().optIsSome()) return cv.value();
        return Opt.none();
    }

    public static EResult<CodeValue> binary(ExprContext xx, QExprId loc, CodeValue base, CodeValue reference, Op op) {
        var bvOpt = valueOf(base);
        var rvOpt = valueOf(reference);
        if (bvOpt.optIsNone() || rvOpt.optIsNone()) {
            return EResult.err(loc, "Numerics::" + op.symbol() + ": operand has no compile-time value");
        }
        var bClassOpt = classify(xx, ((Opt.Some<Value>) bvOpt).value());
        var rClassOpt = classify(xx, ((Opt.Some<Value>) rvOpt).value());
        if (bClassOpt.optIsNone() || rClassOpt.optIsNone()) {
            var erb = new Erb(loc);
            if (bClassOpt.optIsNone()) erb.errPush("Numerics::" + op.symbol() + ": left operand is not numeric");
            if (rClassOpt.optIsNone()) erb.errPush("Numerics::" + op.symbol() + ": right operand is not numeric");
            return EResult.errs(erb.errors());
        }
        var b = ((Opt.Some<Operand>) bClassOpt).value();
        var r = ((Opt.Some<Operand>) rClassOpt).value();

        if (op.shift() && r.isConst()) {
            switch (constAdopt(xx, loc, op, r, NumericKind.INT)) {
                case EResult.Ok<Operand> ok -> r = ok.value();
                case EResult.Failed<Operand> f -> {
                    return f.failedReerr();
                }
            }
        } else if (!op.shift() && b.isConst() && !r.isConst()) {
            switch (constAdopt(xx, loc, op, b, r.kind())) {
                case EResult.Ok<Operand> ok -> b = ok.value();
                case EResult.Failed<Operand> f -> {
                    return f.failedReerr();
                }
            }
        } else if (!op.shift() && r.isConst() && !b.isConst()) {
            switch (constAdopt(xx, loc, op, r, b.kind())) {
                case EResult.Ok<Operand> ok -> r = ok.value();
                case EResult.Failed<Operand> f -> {
                    return f.failedReerr();
                }
            }
        }

        NumericKind kind;
        if (op.shift()) {
            if (!b.kind().integral() || !r.kind().integral()) {
                var erb = new Erb(loc);
                if (!b.kind().integral()) {
                    erb.errPush("Numerics::" + op.symbol() + ": shift requires an integral value");
                }
                if (!r.kind().integral()) erb.errPush("Numerics::" + op.symbol() + ": shift amount must be integral");
                return EResult.errs(erb.errors());
            }
            kind = b.isConst() && r.isConst() ? NumericKind.unaryPromote(b.kind()) : b.kind();
        } else if (b.isConst() && r.isConst()) {
            if (b.kind().unsigned() != r.kind().unsigned()) {
                return EResult.err(
                        loc, "Numerics::" + op.symbol() + ": cannot mix signed and unsigned operands; cast explicitly");
            }
            var bk = b.kind();
            var rk = r.kind();
            kind = bk.unsigned() || rk.unsigned()
                    ? (bk == NumericKind.ULONG || rk == NumericKind.ULONG ? NumericKind.ULONG : NumericKind.UINT)
                    : bk == NumericKind.DOUBLE || rk == NumericKind.DOUBLE
                            ? NumericKind.DOUBLE
                            : bk == NumericKind.FLOAT || rk == NumericKind.FLOAT
                                    ? NumericKind.FLOAT
                                    : bk == NumericKind.LONG || rk == NumericKind.LONG
                                            ? NumericKind.LONG
                                            : NumericKind.INT;
        } else {
            var bk = b.kind();
            var rk = r.kind();
            if (bk.integral() && rk.integral() && bk.unsigned() != rk.unsigned()) {
                return EResult.err(
                        loc,
                        "Numerics::" + op.symbol() + ": cannot mix signed and unsigned operands ("
                                + b.value().valueType().typeDesc() + ", "
                                + r.value().valueType().typeDesc()
                                + "); convert one with wrap");
            }
            if (lossless(rk, bk)) {
                kind = bk;
            } else if (lossless(bk, rk)) {
                kind = rk;
            } else {
                return EResult.err(
                        loc,
                        "Numerics::" + op.symbol() + ": "
                                + b.value().valueType().typeDesc() + " and "
                                + r.value().valueType().typeDesc()
                                + " have no lossless common type; convert one with wrap, to_float or trunc");
            }
        }
        if ((op == Op.AND || op == Op.OR || op == Op.XOR) && !kind.integral()) {
            return EResult.err(loc, "Numerics::" + op.symbol() + ": bitwise operator requires integral operands");
        }
        var compute = NumericKind.unaryPromote(kind);

        if (b.isConst() && r.isConst()) {
            var a = constNumber(xx, b.value());
            var c = constNumber(xx, r.value());
            Value result;
            if (op.comparison()) {
                boolean boolResult =
                        switch (compute) {
                            case INT, BYTE, SHORT ->
                                switch (op) {
                                    case EQ -> a.intValue() == c.intValue();
                                    case NE -> a.intValue() != c.intValue();
                                    case LT -> a.intValue() < c.intValue();
                                    case LE -> a.intValue() <= c.intValue();
                                    case GT -> a.intValue() > c.intValue();
                                    case GE -> a.intValue() >= c.intValue();
                                    default -> throw new IllegalStateException("not a comparison op: " + op);
                                };
                            case LONG ->
                                switch (op) {
                                    case EQ -> a.longValue() == c.longValue();
                                    case NE -> a.longValue() != c.longValue();
                                    case LT -> a.longValue() < c.longValue();
                                    case LE -> a.longValue() <= c.longValue();
                                    case GT -> a.longValue() > c.longValue();
                                    case GE -> a.longValue() >= c.longValue();
                                    default -> throw new IllegalStateException("not a comparison op: " + op);
                                };
                            case FLOAT ->
                                switch (op) {
                                    case EQ -> a.floatValue() == c.floatValue();
                                    case NE -> a.floatValue() != c.floatValue();
                                    case LT -> a.floatValue() < c.floatValue();
                                    case LE -> a.floatValue() <= c.floatValue();
                                    case GT -> a.floatValue() > c.floatValue();
                                    case GE -> a.floatValue() >= c.floatValue();
                                    default -> throw new IllegalStateException("not a comparison op: " + op);
                                };
                            case DOUBLE ->
                                switch (op) {
                                    case EQ -> a.doubleValue() == c.doubleValue();
                                    case NE -> a.doubleValue() != c.doubleValue();
                                    case LT -> a.doubleValue() < c.doubleValue();
                                    case LE -> a.doubleValue() <= c.doubleValue();
                                    case GT -> a.doubleValue() > c.doubleValue();
                                    case GE -> a.doubleValue() >= c.doubleValue();
                                    default -> throw new IllegalStateException("not a comparison op: " + op);
                                };
                            case UBYTE, USHORT, UINT -> {
                                int av = uintVal(b.kind(), a), cv2 = uintVal(r.kind(), c);
                                yield switch (op) {
                                    case EQ -> av == cv2;
                                    case NE -> av != cv2;
                                    case LT -> Integer.compareUnsigned(av, cv2) < 0;
                                    case LE -> Integer.compareUnsigned(av, cv2) <= 0;
                                    case GT -> Integer.compareUnsigned(av, cv2) > 0;
                                    case GE -> Integer.compareUnsigned(av, cv2) >= 0;
                                    default -> throw new IllegalStateException("not a comparison op: " + op);
                                };
                            }
                            case ULONG -> {
                                long av = ulongVal(b.kind(), a), cv2 = ulongVal(r.kind(), c);
                                yield switch (op) {
                                    case EQ -> av == cv2;
                                    case NE -> av != cv2;
                                    case LT -> Long.compareUnsigned(av, cv2) < 0;
                                    case LE -> Long.compareUnsigned(av, cv2) <= 0;
                                    case GT -> Long.compareUnsigned(av, cv2) > 0;
                                    case GE -> Long.compareUnsigned(av, cv2) >= 0;
                                    default -> throw new IllegalStateException("not a comparison op: " + op);
                                };
                            }
                        };
                result = new ValueObjectConst(new TypeBoolConst(), boolResult);
            } else {
                EResult<Value> foldedRes =
                        switch (compute) {
                            case INT, BYTE, SHORT -> {
                                var v =
                                        switch (op) {
                                            case ADD -> Opt.some(a.intValue() + c.intValue());
                                            case SUB -> Opt.some(a.intValue() - c.intValue());
                                            case MUL -> Opt.some(a.intValue() * c.intValue());
                                            case DIV ->
                                                c.intValue() == 0
                                                        ? Opt.<Integer>none()
                                                        : Opt.some(a.intValue() / c.intValue());
                                            case MOD ->
                                                c.intValue() == 0
                                                        ? Opt.<Integer>none()
                                                        : Opt.some(a.intValue() % c.intValue());
                                            case AND -> Opt.some(a.intValue() & c.intValue());
                                            case OR -> Opt.some(a.intValue() | c.intValue());
                                            case XOR -> Opt.some(a.intValue() ^ c.intValue());
                                            case SHL -> Opt.some(a.intValue() << c.intValue());
                                            case SHR -> Opt.some(a.intValue() >> c.intValue());
                                            case USHR -> Opt.some(a.intValue() >>> c.intValue());
                                            default -> throw new IllegalStateException("not an int fold op: " + op);
                                        };
                                yield v.optIsNone()
                                        ? divZero(loc, op)
                                        : EResult.ok(constValue(NumericKind.INT, ((Opt.Some<Integer>) v).value()));
                            }
                            case LONG -> {
                                var v =
                                        switch (op) {
                                            case ADD -> Opt.some(a.longValue() + c.longValue());
                                            case SUB -> Opt.some(a.longValue() - c.longValue());
                                            case MUL -> Opt.some(a.longValue() * c.longValue());
                                            case DIV ->
                                                c.longValue() == 0
                                                        ? Opt.<Long>none()
                                                        : Opt.some(a.longValue() / c.longValue());
                                            case MOD ->
                                                c.longValue() == 0
                                                        ? Opt.<Long>none()
                                                        : Opt.some(a.longValue() % c.longValue());
                                            case AND -> Opt.some(a.longValue() & c.longValue());
                                            case OR -> Opt.some(a.longValue() | c.longValue());
                                            case XOR -> Opt.some(a.longValue() ^ c.longValue());
                                            case SHL -> Opt.some(a.longValue() << c.longValue());
                                            case SHR -> Opt.some(a.longValue() >> c.longValue());
                                            case USHR -> Opt.some(a.longValue() >>> c.longValue());
                                            default -> throw new IllegalStateException("not a long fold op: " + op);
                                        };
                                yield v.optIsNone()
                                        ? divZero(loc, op)
                                        : EResult.ok(constValue(NumericKind.LONG, ((Opt.Some<Long>) v).value()));
                            }
                            case FLOAT ->
                                EResult.ok(constValue(
                                        NumericKind.FLOAT,
                                        switch (op) {
                                            case ADD -> a.floatValue() + c.floatValue();
                                            case SUB -> a.floatValue() - c.floatValue();
                                            case MUL -> a.floatValue() * c.floatValue();
                                            case DIV -> a.floatValue() / c.floatValue();
                                            case MOD -> a.floatValue() % c.floatValue();
                                            default -> throw new IllegalStateException("not a float fold op: " + op);
                                        }));
                            case DOUBLE ->
                                EResult.ok(constValue(
                                        NumericKind.DOUBLE,
                                        switch (op) {
                                            case ADD -> a.doubleValue() + c.doubleValue();
                                            case SUB -> a.doubleValue() - c.doubleValue();
                                            case MUL -> a.doubleValue() * c.doubleValue();
                                            case DIV -> a.doubleValue() / c.doubleValue();
                                            case MOD -> a.doubleValue() % c.doubleValue();
                                            default -> throw new IllegalStateException("not a double fold op: " + op);
                                        }));
                            case UBYTE, USHORT, UINT -> {
                                int av = uintVal(b.kind(), a), cv2 = uintVal(r.kind(), c);
                                var v =
                                        switch (op) {
                                            case ADD -> Opt.some(av + cv2);
                                            case SUB -> Opt.some(av - cv2);
                                            case MUL -> Opt.some(av * cv2);
                                            case DIV ->
                                                cv2 == 0
                                                        ? Opt.<Integer>none()
                                                        : Opt.some(Integer.divideUnsigned(av, cv2));
                                            case MOD ->
                                                cv2 == 0
                                                        ? Opt.<Integer>none()
                                                        : Opt.some(Integer.remainderUnsigned(av, cv2));
                                            case AND -> Opt.some(av & cv2);
                                            case OR -> Opt.some(av | cv2);
                                            case XOR -> Opt.some(av ^ cv2);
                                            case SHL -> Opt.some(av << cv2);
                                            case SHR, USHR -> Opt.some(av >>> cv2);
                                            default ->
                                                throw new IllegalStateException("not an unsigned-int fold op: " + op);
                                        };
                                yield v.optIsNone()
                                        ? divZero(loc, op)
                                        : EResult.ok(constValue(NumericKind.UINT, ((Opt.Some<Integer>) v).value()));
                            }
                            case ULONG -> {
                                long av = ulongVal(b.kind(), a), cv2 = ulongVal(r.kind(), c);
                                var v =
                                        switch (op) {
                                            case ADD -> Opt.some(av + cv2);
                                            case SUB -> Opt.some(av - cv2);
                                            case MUL -> Opt.some(av * cv2);
                                            case DIV ->
                                                cv2 == 0 ? Opt.<Long>none() : Opt.some(Long.divideUnsigned(av, cv2));
                                            case MOD ->
                                                cv2 == 0 ? Opt.<Long>none() : Opt.some(Long.remainderUnsigned(av, cv2));
                                            case AND -> Opt.some(av & cv2);
                                            case OR -> Opt.some(av | cv2);
                                            case XOR -> Opt.some(av ^ cv2);
                                            case SHL -> Opt.some(av << cv2);
                                            case SHR, USHR -> Opt.some(av >>> cv2);
                                            default ->
                                                throw new IllegalStateException("not an unsigned-long fold op: " + op);
                                        };
                                yield v.optIsNone()
                                        ? divZero(loc, op)
                                        : EResult.ok(constValue(NumericKind.ULONG, ((Opt.Some<Long>) v).value()));
                            }
                        };
                switch (foldedRes) {
                    case EResult.Ok<Value> ok -> result = ok.value();
                    case EResult.Failed<Value> f -> {
                        return f.failedReerr();
                    }
                }
            }
            return switch (Eval.codeConcat(xx, loc, base.code(), reference.code())) {
                case EResult.Ok<Code> ok -> EResult.ok(new CodeValue(ok.value(), EvalOutcome.ofValue(result)));
                case EResult.Failed<Code> f -> f.failedReerr();
            };
        }

        var jb = new JavaBytecodeBuilder(loc);
        var erb = new Erb(loc);
        var baseRegOpt = erb.mustEr(pushConverted(xx, loc, jb, base, b, compute));
        var refTarget = op.shift() ? NumericKind.INT : compute;
        var refRegOpt = erb.mustEr(pushConverted(xx, loc, jb, reference, r, refTarget));
        if (baseRegOpt.optIsNone() || refRegOpt.optIsNone()) return erb.failed();
        var baseReg = baseRegOpt.optUnwrap();
        if (op == Op.USHR && (kind == NumericKind.BYTE || kind == NumericKind.SHORT)) {
            baseReg = jb.op(
                    Opcodes.IAND,
                    JavaDataDescriptor.DESC_INT,
                    baseReg,
                    jb.constInt(kind == NumericKind.BYTE ? 0xFF : 0xFFFF));
        }
        var refReg = refRegOpt.optUnwrap();

        Type resultType;
        JavaBytecodeReg out;
        if (op.comparison()) {
            int branch;
            TList<JavaBytecodeReg> branchArgs;
            switch (compute) {
                case INT, BYTE, SHORT -> {
                    branch = intCmpBranch(op);
                    branchArgs = TList.of(baseReg, refReg);
                }
                case UINT -> {
                    if (op.ordered()) {
                        var c = staticCall(
                                jb, Integer.class, "compareUnsigned", "I", TList.of("I", "I"), baseReg, refReg);
                        branch = zeroCmpBranch(op);
                        branchArgs = TList.of(c);
                    } else {
                        branch = intCmpBranch(op);
                        branchArgs = TList.of(baseReg, refReg);
                    }
                }
                case LONG -> {
                    var c = jb.op(Opcodes.LCMP, JavaDataDescriptor.DESC_INT, baseReg, refReg);
                    branch = zeroCmpBranch(op);
                    branchArgs = TList.of(c);
                }
                case ULONG -> {
                    JavaBytecodeReg c;
                    if (op.ordered()) {
                        c = staticCall(jb, Long.class, "compareUnsigned", "I", TList.of("J", "J"), baseReg, refReg);
                    } else {
                        c = jb.op(Opcodes.LCMP, JavaDataDescriptor.DESC_INT, baseReg, refReg);
                    }
                    branch = zeroCmpBranch(op);
                    branchArgs = TList.of(c);
                }
                case FLOAT -> {
                    var c = jb.op(floatCmpOpcode(op, false), JavaDataDescriptor.DESC_INT, baseReg, refReg);
                    branch = zeroCmpBranch(op);
                    branchArgs = TList.of(c);
                }
                case DOUBLE -> {
                    var c = jb.op(floatCmpOpcode(op, true), JavaDataDescriptor.DESC_INT, baseReg, refReg);
                    branch = zeroCmpBranch(op);
                    branchArgs = TList.of(c);
                }
                case UBYTE, USHORT -> throw new IllegalStateException("compare kind not promoted: " + compute);
                default -> throw new IllegalStateException("unreachable");
            }
            var trueKey = new JumpKey();
            var endKey = new JumpKey();
            jb.branch(branch, trueKey, branchArgs.toArray(JavaBytecodeReg[]::new));
            jb.jump(endKey, jb.constInt(0));
            jb.land(trueKey);
            jb.jump(endKey, jb.constInt(1));
            resultType = new TypeBoolDynamic();
            out = new JavaBytecodeReg(JvmSort.descriptor(xx, resultType));
            jb.land(endKey, out);
        } else if (compute.unsigned() && (op == Op.DIV || op == Op.MOD)) {
            out = compute == NumericKind.UINT
                    ? staticCall(
                            jb,
                            Integer.class,
                            op == Op.DIV ? "divideUnsigned" : "remainderUnsigned",
                            "I",
                            TList.of("I", "I"),
                            baseReg,
                            refReg)
                    : staticCall(
                            jb,
                            Long.class,
                            op == Op.DIV ? "divideUnsigned" : "remainderUnsigned",
                            "J",
                            TList.of("J", "J"),
                            baseReg,
                            refReg);
            out = convert(jb, compute, kind, out);
            resultType = dynamicType(kind);
        } else {
            int opcode =
                    switch (compute) {
                        case INT, BYTE, SHORT ->
                            switch (op) {
                                case ADD -> Opcodes.IADD;
                                case SUB -> Opcodes.ISUB;
                                case MUL -> Opcodes.IMUL;
                                case DIV -> Opcodes.IDIV;
                                case MOD -> Opcodes.IREM;
                                case AND -> Opcodes.IAND;
                                case OR -> Opcodes.IOR;
                                case XOR -> Opcodes.IXOR;
                                case SHL -> Opcodes.ISHL;
                                case SHR -> Opcodes.ISHR;
                                case USHR -> Opcodes.IUSHR;
                                default -> throw new IllegalStateException("not an int arithmetic op: " + op);
                            };
                        case LONG ->
                            switch (op) {
                                case ADD -> Opcodes.LADD;
                                case SUB -> Opcodes.LSUB;
                                case MUL -> Opcodes.LMUL;
                                case DIV -> Opcodes.LDIV;
                                case MOD -> Opcodes.LREM;
                                case AND -> Opcodes.LAND;
                                case OR -> Opcodes.LOR;
                                case XOR -> Opcodes.LXOR;
                                case SHL -> Opcodes.LSHL;
                                case SHR -> Opcodes.LSHR;
                                case USHR -> Opcodes.LUSHR;
                                default -> throw new IllegalStateException("not a long arithmetic op: " + op);
                            };
                        case UINT ->
                            switch (op) {
                                case ADD -> Opcodes.IADD;
                                case SUB -> Opcodes.ISUB;
                                case MUL -> Opcodes.IMUL;
                                case AND -> Opcodes.IAND;
                                case OR -> Opcodes.IOR;
                                case XOR -> Opcodes.IXOR;
                                case SHL -> Opcodes.ISHL;
                                case SHR, USHR -> Opcodes.IUSHR;
                                default -> throw new IllegalStateException("not an unsigned-int arithmetic op: " + op);
                            };
                        case ULONG ->
                            switch (op) {
                                case ADD -> Opcodes.LADD;
                                case SUB -> Opcodes.LSUB;
                                case MUL -> Opcodes.LMUL;
                                case AND -> Opcodes.LAND;
                                case OR -> Opcodes.LOR;
                                case XOR -> Opcodes.LXOR;
                                case SHL -> Opcodes.LSHL;
                                case SHR, USHR -> Opcodes.LUSHR;
                                default -> throw new IllegalStateException("not an unsigned-long arithmetic op: " + op);
                            };
                        case FLOAT ->
                            switch (op) {
                                case ADD -> Opcodes.FADD;
                                case SUB -> Opcodes.FSUB;
                                case MUL -> Opcodes.FMUL;
                                case DIV -> Opcodes.FDIV;
                                case MOD -> Opcodes.FREM;
                                default -> throw new IllegalStateException("not a float arithmetic op: " + op);
                            };
                        case DOUBLE ->
                            switch (op) {
                                case ADD -> Opcodes.DADD;
                                case SUB -> Opcodes.DSUB;
                                case MUL -> Opcodes.DMUL;
                                case DIV -> Opcodes.DDIV;
                                case MOD -> Opcodes.DREM;
                                default -> throw new IllegalStateException("not a double arithmetic op: " + op);
                            };
                        case UBYTE, USHORT -> throw new IllegalStateException("compute kind not promoted: " + compute);
                    };
            out = convert(jb, compute, kind, jb.op(opcode, primDesc(compute), baseReg, refReg));
            resultType = dynamicType(kind);
        }
        return EResult.ok(DynUtil.regToValue(jb.code(), out, resultType));
    }

    public static EResult<CodeValue> unary(ExprContext xx, QExprId loc, CodeValue base, Unary op) {
        var bvOpt = valueOf(base);
        if (bvOpt.optIsNone()) {
            return EResult.err(loc, "Numerics::unary: operand has no compile-time value");
        }
        var bClassOpt = classify(xx, ((Opt.Some<Value>) bvOpt).value());
        if (bClassOpt.optIsNone()) {
            return EResult.err(loc, "Numerics::unary: operand is not numeric");
        }
        var b = ((Opt.Some<Operand>) bClassOpt).value();
        if (op == Unary.BITNOT && !b.kind().integral()) {
            return EResult.err(loc, "Numerics::bitnot: requires an integral value");
        }
        var compute = NumericKind.unaryPromote(b.kind());

        if (b.isConst()) {
            var n = constNumber(xx, b.value());
            Value result =
                    switch (compute) {
                        case INT, BYTE, SHORT ->
                            new ValueObjectConst(
                                    constType(NumericKind.INT), op == Unary.NEG ? -n.intValue() : ~n.intValue());
                        case LONG ->
                            new ValueObjectConst(
                                    constType(NumericKind.LONG), op == Unary.NEG ? -n.longValue() : ~n.longValue());
                        case FLOAT -> new ValueObjectConst(constType(NumericKind.FLOAT), -n.floatValue());
                        case DOUBLE -> new ValueObjectConst(constType(NumericKind.DOUBLE), -n.doubleValue());
                        case UBYTE, USHORT, UINT -> {
                            int uv = uintVal(b.kind(), n);
                            yield new ValueObjectConst(constType(NumericKind.UINT), op == Unary.NEG ? -uv : ~uv);
                        }
                        case ULONG -> {
                            long uv = ulongVal(b.kind(), n);
                            yield new ValueObjectConst(constType(NumericKind.ULONG), op == Unary.NEG ? -uv : ~uv);
                        }
                    };
            return EResult.ok(new CodeValue(base.code(), EvalOutcome.ofValue(result)));
        }

        var jb = new JavaBytecodeBuilder(loc);
        JavaBytecodeReg baseReg;
        switch (pushConverted(xx, loc, jb, base, b, compute)) {
            case EResult.Ok<JavaBytecodeReg> ok -> baseReg = ok.value();
            case EResult.Failed<JavaBytecodeReg> f -> {
                return f.failedReerr();
            }
        }
        JavaBytecodeReg out;
        if (op == Unary.NEG) {
            out = jb.op(
                    switch (compute) {
                        case INT, BYTE, SHORT, UINT, UBYTE, USHORT -> Opcodes.INEG;
                        case LONG, ULONG -> Opcodes.LNEG;
                        case FLOAT -> Opcodes.FNEG;
                        case DOUBLE -> Opcodes.DNEG;
                    },
                    primDesc(compute),
                    baseReg);
        } else if (compute.wide()) {
            var minusOne = jb.constLong(-1L);
            out = jb.op(Opcodes.LXOR, JavaDataDescriptor.DESC_LONG, baseReg, minusOne);
        } else {
            var minusOne = jb.op(Opcodes.ICONST_M1, JavaDataDescriptor.DESC_INT);
            out = jb.op(Opcodes.IXOR, JavaDataDescriptor.DESC_INT, baseReg, minusOne);
        }
        return EResult.ok(DynUtil.regToValue(jb.code(), convert(jb, compute, b.kind(), out), dynamicType(b.kind())));
    }

    public static IMap<ConstKey, TypeImmutable> methodFields(NumericKind kind, TypeImmutable toString) {
        var fields = new TMap<ConstKey, TypeImmutable>();
        fields.put(new ConstKey.Str("to_string"), toString);
        var conversions = kind.integral()
                ? TList.of(TypeNumericConvertDynamic.Conversion.WRAP, TypeNumericConvertDynamic.Conversion.TO_FLOAT)
                : TList.of(TypeNumericConvertDynamic.Conversion.TO_FLOAT, TypeNumericConvertDynamic.Conversion.TRUNC);
        for (var c : conversions) fields.put(new ConstKey.Str(c.langName), new TypeNumericConvertDynamic(kind, c));
        return IMap.from(fields);
    }

    private static Opt<NumericKind> dynamicKind(ExprContext xx, Type type) {
        var kind = GenAspectNumericDynamic.getMaybe(xx, type);
        if (kind.optIsNone()) return Opt.none();
        var k = kind.optUnwrap().aspectNumericDynamicKind(xx);
        var identity =
                switch (k) {
                    case BYTE -> GenTrivialIdentityAspects.TYPE_BYTE_DYNAMIC_IDENTITY;
                    case SHORT -> GenTrivialIdentityAspects.TYPE_SHORT_DYNAMIC_IDENTITY;
                    case INT -> GenTrivialIdentityAspects.TYPE_INT_DYNAMIC_IDENTITY;
                    case LONG -> GenTrivialIdentityAspects.TYPE_LONG_DYNAMIC_IDENTITY;
                    case FLOAT -> GenTrivialIdentityAspects.TYPE_FLOAT_DYNAMIC_IDENTITY;
                    case DOUBLE -> GenTrivialIdentityAspects.TYPE_DOUBLE_DYNAMIC_IDENTITY;
                    case UBYTE -> GenTrivialIdentityAspects.TYPE_UBYTE_DYNAMIC_IDENTITY;
                    case USHORT -> GenTrivialIdentityAspects.TYPE_USHORT_DYNAMIC_IDENTITY;
                    case UINT -> GenTrivialIdentityAspects.TYPE_UINT_DYNAMIC_IDENTITY;
                    case ULONG -> GenTrivialIdentityAspects.TYPE_ULONG_DYNAMIC_IDENTITY;
                };
        if (type.typeAspect(xx, identity).optIsNone()) return Opt.none();
        return Opt.some(k);
    }

    public static boolean isDynamicNumeric(ExprContext xx, Type type) {
        return dynamicKind(xx, type).optIsSome();
    }

    public static boolean castableTo(ExprContext xx, NumericKind from, Type dest) {
        var kind = dynamicKind(xx, dest);
        return kind.optIsSome() && lossless(from, kind.optUnwrap());
    }

    public static boolean castableFrom(ExprContext xx, NumericKind to, Type source) {
        if (GenAspectNumericConst.getMaybe(xx, source).optIsSome()) return true;
        var kind = dynamicKind(xx, source);
        return kind.optIsSome() && lossless(kind.optUnwrap(), to);
    }

    public static Opt<NumericKind> kindOf(ExprContext xx, Type type) {
        var cOpt = GenAspectNumericConst.getMaybe(xx, type);
        if (cOpt.optIsSome()) {
            return Opt.some(cOpt.optUnwrap().aspectNumericConstKind());
        }
        var dOpt = GenAspectNumericDynamic.getMaybe(xx, type);
        if (dOpt.optIsSome()) {
            return Opt.some(dOpt.optUnwrap().aspectNumericDynamicKind(xx));
        }
        return Opt.none();
    }

    private static Class<?> wrapperClass(NumericKind kind) {
        return switch (kind) {
            case BYTE, UBYTE -> Byte.class;
            case SHORT, USHORT -> Short.class;
            case INT, UINT -> Integer.class;
            case LONG, ULONG -> Long.class;
            case FLOAT -> Float.class;
            case DOUBLE -> Double.class;
        };
    }

    private static JavaDataDescriptor primDesc(NumericKind kind) {
        return switch (kind) {
            case BYTE, UBYTE -> JavaDataDescriptor.DESC_BYTE;
            case SHORT, USHORT -> JavaDataDescriptor.DESC_SHORT;
            case INT, UINT -> JavaDataDescriptor.DESC_INT;
            case LONG, ULONG -> JavaDataDescriptor.DESC_LONG;
            case FLOAT -> JavaDataDescriptor.DESC_FLOAT;
            case DOUBLE -> JavaDataDescriptor.DESC_DOUBLE;
        };
    }

    public static JavaBytecodeReg box(JavaBytecodeBuilder b, NumericKind kind, JavaBytecodeReg value) {
        var wrapper = JavaInternalName.fromClass(wrapperClass(kind));
        return b.invokeStatic(
                wrapper,
                "valueOf",
                JavaMethodDescriptor.fromParts(JavaDataDescriptor.fromInternalName(wrapper), TList.of(primDesc(kind))),
                value);
    }

    public static JavaBytecodeReg unbox(JavaBytecodeBuilder b, NumericKind kind, JavaBytecodeReg boxed) {
        var wrapper = JavaInternalName.fromClass(wrapperClass(kind));
        String name =
                switch (kind) {
                    case BYTE, UBYTE -> "byteValue";
                    case SHORT, USHORT -> "shortValue";
                    case INT, UINT -> "intValue";
                    case LONG, ULONG -> "longValue";
                    case FLOAT -> "floatValue";
                    case DOUBLE -> "doubleValue";
                };
        return b.invokeVirtual(wrapper, name, JavaMethodDescriptor.fromParts(primDesc(kind), TList.of()), boxed);
    }

    public static EResult<CodeValue> castTo(ExprContext xx, QExprId loc, CodeValue cv, NumericKind to, Type dest) {
        var vOpt = valueOf(cv);
        if (vOpt.optIsNone()) {
            return EResult.err(loc, "Numerics::cast: operand has no compile-time value");
        }
        var classOpt = classify(xx, ((Opt.Some<Value>) vOpt).value());
        if (classOpt.optIsNone()) {
            return EResult.err(loc, "Numerics::cast: operand is not numeric");
        }
        var src = ((Opt.Some<Operand>) classOpt).value();
        var jb = new JavaBytecodeBuilder(loc);
        if (src.isConst()) {
            var n = constNumber(xx, src.value());
            var carriedRes = jb.addCode(loc, cv.code());
            if (carriedRes.optIsSome()) return EResult.errs(carriedRes.optUnwrap());
            if (to.integral()) {
                var exact = exactInteger(src.kind(), n, to);
                if (exact.optIsNone()) {
                    return EResult.err(loc, "constant " + n + " is not representable as " + dest.typeDesc());
                }
                if (to.wide()) {
                    long value = exact.optUnwrap().longValue();
                    return EResult.ok(DynUtil.regToValueConst(jb.code(), cv.code(), jb.constLong(value), dest, value));
                }
                int value = exact.optUnwrap().intValue();
                return EResult.ok(DynUtil.regToValueConst(jb.code(), cv.code(), jb.constInt(value), dest, value));
            }
            var d = constDouble(src.kind(), n);
            if (to == NumericKind.FLOAT) {
                return EResult.ok(
                        DynUtil.regToValueConst(jb.code(), cv.code(), jb.constFloat((float) d), dest, (float) d));
            }
            return EResult.ok(DynUtil.regToValueConst(jb.code(), cv.code(), jb.constDouble(d), dest, d));
        }
        if (!lossless(src.kind(), to)) {
            throw new IllegalStateException("Numerics::castTo: lossy " + src.kind() + " -> " + to
                    + " unreachable (castableTo/castableFrom returned false)");
        }
        if (src.kind() == to) {
            switch (DynUtil.sourceOf(src.value())) {
                case Opt.Some<ValueDynamicSource> source -> {
                    return EResult.ok(DynUtil.dynamicCastWithSource(cv, source.value(), dest));
                }
                case Opt.None<ValueDynamicSource> none -> {}
            }
        }
        CodeDynamicReg consumed;
        switch (DynUtil.materialize(xx, loc, cv)) {
            case EResult.Ok<CodeDynamicReg> ok -> consumed = ok.value();
            case EResult.Failed<CodeDynamicReg> f -> {
                return f.failedReerr();
            }
        }
        return EResult.ok(DynUtil.regToValue(jb.code(), convert(jb, src.kind(), to, jb.reg(consumed)), dest));
    }

    private static boolean lossless(NumericKind from, NumericKind to) {
        return from == to
                || (from.integral() && to.integral()
                        ? (to.unsigned()
                                ? from.unsigned() && to.intWidth() >= from.intWidth()
                                : from.unsigned() ? to.intWidth() > from.intWidth() : to.intWidth() >= from.intWidth())
                        : from.integral()
                                ? from.intWidth() <= (to == NumericKind.DOUBLE ? 32 : 16)
                                : to == NumericKind.DOUBLE);
    }

    private static EResult<JavaBytecodeReg> pushConverted(
            ExprContext xx, QExprId loc, JavaBytecodeBuilder jb, CodeValue cv, Operand op, NumericKind target) {
        if (op.isConst()) {
            var n = constNumber(xx, op.value());
            var carriedRes = jb.addCode(loc, cv.code());
            if (carriedRes.optIsSome()) return EResult.errs(carriedRes.optUnwrap());
            var natural =
                    switch (op.kind()) {
                        case BYTE, SHORT, INT, UBYTE, USHORT, UINT -> jb.constInt((int) n.longValue());
                        case LONG, ULONG -> jb.constLong(n.longValue());
                        case FLOAT -> jb.constFloat(n.floatValue());
                        case DOUBLE -> jb.constDouble(n.doubleValue());
                    };
            return EResult.ok(convert(jb, op.kind(), target, natural));
        }
        return switch (DynUtil.materialize(xx, loc, cv)) {
            case EResult.Ok<CodeDynamicReg> ok -> EResult.ok(convert(jb, op.kind(), target, jb.reg(ok.value())));
            case EResult.Failed<CodeDynamicReg> f -> f.failedReerr();
        };
    }

    public static JavaBytecodeReg convert(JavaBytecodeBuilder jb, NumericKind from, NumericKind to, JavaBytecodeReg v) {
        if (from == to) return v;
        boolean fromInt = from.integral();
        boolean toInt = to.integral();
        if (fromInt && toInt) {
            int fw = from.intWidth();
            int tw = to.intWidth();
            if (fw == tw) return v;
            if (fw < tw) {
                if (from.unsigned()) {
                    return switch (from) {
                        case UBYTE ->
                            tw <= 32
                                    ? staticCall(jb, Byte.class, "toUnsignedInt", "I", TList.of("B"), v)
                                    : staticCall(jb, Byte.class, "toUnsignedLong", "J", TList.of("B"), v);
                        case USHORT ->
                            tw <= 32
                                    ? staticCall(jb, Short.class, "toUnsignedInt", "I", TList.of("S"), v)
                                    : staticCall(jb, Short.class, "toUnsignedLong", "J", TList.of("S"), v);
                        case UINT -> staticCall(jb, Integer.class, "toUnsignedLong", "J", TList.of("I"), v);
                        default -> throw new IllegalStateException("zeroExtend from non-unsigned kind " + from);
                    };
                }
                if (tw == 64) return jb.op(Opcodes.I2L, JavaDataDescriptor.DESC_LONG, v);
                return v;
            }
            var out = v;
            if (fw == 64) out = jb.op(Opcodes.L2I, JavaDataDescriptor.DESC_INT, out);
            if (tw == 8) out = jb.op(Opcodes.I2B, JavaDataDescriptor.DESC_BYTE, out);
            else if (tw == 16) out = jb.op(Opcodes.I2S, JavaDataDescriptor.DESC_SHORT, out);
            return out;
        }
        if (fromInt) {
            boolean toDouble = to == NumericKind.DOUBLE;
            var floatDesc = toDouble ? JavaDataDescriptor.DESC_DOUBLE : JavaDataDescriptor.DESC_FLOAT;
            if (from.unsigned()) {
                return switch (from) {
                    case UBYTE -> {
                        var i = staticCall(jb, Byte.class, "toUnsignedInt", "I", TList.of("B"), v);
                        yield jb.op(toDouble ? Opcodes.I2D : Opcodes.I2F, floatDesc, i);
                    }
                    case USHORT -> {
                        var i = staticCall(jb, Short.class, "toUnsignedInt", "I", TList.of("S"), v);
                        yield jb.op(toDouble ? Opcodes.I2D : Opcodes.I2F, floatDesc, i);
                    }
                    case UINT -> {
                        var l = staticCall(jb, Integer.class, "toUnsignedLong", "J", TList.of("I"), v);
                        yield jb.op(toDouble ? Opcodes.L2D : Opcodes.L2F, floatDesc, l);
                    }
                    case ULONG ->
                        jb.invokeStatic(
                                toDouble
                                        ? GenCodegenDescriptors.UNSIGNED_TO_DOUBLE
                                        : GenCodegenDescriptors.UNSIGNED_TO_FLOAT,
                                v);
                    default -> throw new IllegalStateException("intToFloat from " + from);
                };
            }
            if (from.intWidth() == 64) {
                return jb.op(toDouble ? Opcodes.L2D : Opcodes.L2F, floatDesc, v);
            }
            return jb.op(toDouble ? Opcodes.I2D : Opcodes.I2F, floatDesc, v);
        }
        if (toInt) {
            if (to == NumericKind.ULONG) {
                var d = from == NumericKind.FLOAT ? jb.op(Opcodes.F2D, JavaDataDescriptor.DESC_DOUBLE, v) : v;
                return jb.invokeStatic(GenCodegenDescriptors.UNSIGNED_FROM_DOUBLE, d);
            }
            boolean viaLong = to.intWidth() == 64 || to == NumericKind.UINT;
            var intDesc = viaLong ? JavaDataDescriptor.DESC_LONG : JavaDataDescriptor.DESC_INT;
            JavaBytecodeReg out;
            if (from == NumericKind.FLOAT) {
                out = jb.op(viaLong ? Opcodes.F2L : Opcodes.F2I, intDesc, v);
            } else {
                out = jb.op(viaLong ? Opcodes.D2L : Opcodes.D2I, intDesc, v);
            }
            if (to == NumericKind.UINT) out = jb.op(Opcodes.L2I, JavaDataDescriptor.DESC_INT, out);
            if (to.intWidth() == 8) out = jb.op(Opcodes.I2B, JavaDataDescriptor.DESC_BYTE, out);
            else if (to.intWidth() == 16) out = jb.op(Opcodes.I2S, JavaDataDescriptor.DESC_SHORT, out);
            return out;
        }
        return from == NumericKind.FLOAT
                ? jb.op(Opcodes.F2D, JavaDataDescriptor.DESC_DOUBLE, v)
                : jb.op(Opcodes.D2F, JavaDataDescriptor.DESC_FLOAT, v);
    }

    private static int intCmpBranch(Op op) {
        return switch (op) {
            case EQ -> Opcodes.IF_ICMPEQ;
            case NE -> Opcodes.IF_ICMPNE;
            case LT -> Opcodes.IF_ICMPLT;
            case LE -> Opcodes.IF_ICMPLE;
            case GT -> Opcodes.IF_ICMPGT;
            case GE -> Opcodes.IF_ICMPGE;
            default -> throw new IllegalStateException("not a comparison op: " + op);
        };
    }

    private static int zeroCmpBranch(Op op) {
        return switch (op) {
            case EQ -> Opcodes.IFEQ;
            case NE -> Opcodes.IFNE;
            case LT -> Opcodes.IFLT;
            case LE -> Opcodes.IFLE;
            case GT -> Opcodes.IFGT;
            case GE -> Opcodes.IFGE;
            default -> throw new IllegalStateException("not a comparison op: " + op);
        };
    }

    private static int floatCmpOpcode(Op op, boolean isDouble) {
        boolean g = op == Op.LT || op == Op.LE;
        if (isDouble) return g ? Opcodes.DCMPG : Opcodes.DCMPL;
        return g ? Opcodes.FCMPG : Opcodes.FCMPL;
    }

    private static JavaBytecodeReg staticCall(
            JavaBytecodeBuilder jb,
            Class<?> owner,
            String method,
            String retDesc,
            TList<String> argDescs,
            JavaBytecodeReg... args) {
        var params = new TList<JavaDataDescriptor>();
        for (var a : argDescs) params.add(JavaDataDescriptor.create(a));
        return jb.invokeStatic(
                JavaInternalName.fromClass(owner),
                method,
                JavaMethodDescriptor.fromParts(JavaDataDescriptor.create(retDesc), params),
                args);
    }

    private static int uintVal(NumericKind kind, Number n) {
        return switch (kind) {
            case UBYTE -> Byte.toUnsignedInt(n.byteValue());
            case USHORT -> Short.toUnsignedInt(n.shortValue());
            case UINT -> n.intValue();
            default -> throw new IllegalStateException("uintVal on " + kind);
        };
    }

    private static long ulongVal(NumericKind kind, Number n) {
        return switch (kind) {
            case UBYTE -> Byte.toUnsignedLong(n.byteValue());
            case USHORT -> Short.toUnsignedLong(n.shortValue());
            case UINT -> Integer.toUnsignedLong(n.intValue());
            case ULONG -> n.longValue();
            default -> throw new IllegalStateException("ulongVal on " + kind);
        };
    }

    private static EResult<Value> divZero(QExprId loc, Op op) {
        return EResult.err(loc, "Numerics::" + op.symbol() + ": division by zero");
    }
}
