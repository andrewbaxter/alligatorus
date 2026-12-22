package compilerxyz.main.eval;

import compilerxyz.main.eval.value.constkey.TypeConstkeyDynamic;
import compilerxyz.prelude.annotations.CodegenDescriptor;
import compilerxyz.prelude.util.IList;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;
import java.math.BigInteger;
import java.util.Comparator;

public sealed interface ConstKey {
    @CodegenDescriptor
    static ConstKey newDynamicStr(String value) {
        return new Str(value);
    }

    @CodegenDescriptor
    static ConstKey newDynamicInt(String decimal) {
        return new Int(new BigInteger(decimal));
    }

    @CodegenDescriptor
    static ConstKey newDynamicBool(boolean value) {
        return new Bool(value);
    }

    @CodegenDescriptor
    static ConstKey newDynamicUniq(Unique value) {
        return new Uniq(value);
    }

    @CodegenDescriptor
    static ConstKey newDynamicRecord(Object[] pairs) {
        var entries = new TOrderedMap<ConstKey, ConstKey>();
        for (int i = 0; i < pairs.length; i += 2) {
            entries.put(MustCast.mustCast(ConstKey.class, pairs[i]), MustCast.mustCast(ConstKey.class, pairs[i + 1]));
        }
        return record(entries);
    }

    record Str(String value) implements ConstKey {
        @Override
        public String constKeyToCanonical() {
            return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
        }

        @Override
        public int constKeyRank() {
            return 2;
        }
    }

    record Int(BigInteger value) implements ConstKey {
        @Override
        public String constKeyToCanonical() {
            return value.toString();
        }

        @Override
        public int constKeyRank() {
            return 1;
        }
    }

    record Bool(boolean value) implements ConstKey {
        @Override
        public String constKeyToCanonical() {
            return value ? "true" : "false";
        }

        @Override
        public int constKeyRank() {
            return 0;
        }
    }

    record Uniq(Unique value) implements ConstKey {
        @Override
        public String constKeyToCanonical() {
            return switch (value) {
                case Unique.Builtin unique -> "uniq(builtin " + unique.id() + ")";
                case Unique.Source unique -> "uniq(" + unique.creation().creationIdMangle() + ")";
            };
        }

        @Override
        public int constKeyRank() {
            return 3;
        }
    }

    record RecordEntry(ConstKey key, ConstKey value) {}

    record Record(IList<RecordEntry> entries) implements ConstKey {
        @Override
        public String constKeyToCanonical() {
            var parts = new TList<String>(entries.size());
            for (var e : entries) {
                parts.add(e.key().constKeyToCanonical() + ": " + e.value().constKeyToCanonical());
            }
            return "{" + String.join(", ", parts) + "}";
        }

        @Override
        public int constKeyRank() {
            return 4;
        }
    }

    Comparator<ConstKey> CANONICAL_ORDER = new Comparator<>() {
        @Override
        public int compare(ConstKey a, ConstKey b) {
            if (a.constKeyRank() != b.constKeyRank()) return Integer.compare(a.constKeyRank(), b.constKeyRank());
            return switch (a) {
                case Str constKey ->
                    constKey.value().compareTo(MustCast.mustCast(Str.class, b).value());
                case Int constKey ->
                    constKey.value().compareTo(MustCast.mustCast(Int.class, b).value());
                case Bool constKey ->
                    Boolean.compare(
                            constKey.value(), MustCast.mustCast(Bool.class, b).value());
                case Uniq constKey ->
                    compareUnique(
                            constKey.value(), MustCast.mustCast(Uniq.class, b).value());
                case Record constKey -> compareRecord(constKey, MustCast.mustCast(Record.class, b));
            };
        }
    };

    private static int compareUnique(Unique a, Unique b) {
        return switch (a) {
            case Unique.Builtin unique ->
                switch (b) {
                    case Unique.Builtin uniqueVariant -> Long.compare(unique.id(), uniqueVariant.id());
                    case Unique.Source uniqueVariant -> -1;
                };
            case Unique.Source unique ->
                switch (b) {
                    case Unique.Builtin uniqueVariant -> 1;
                    case Unique.Source uniqueVariant -> {
                        var creationA = unique.creation();
                        var creationB = uniqueVariant.creation();
                        int c = Long.compare(
                                creationA.compileId().compileConfig().value(),
                                creationB.compileId().compileConfig().value());
                        if (c != 0) yield c;
                        c = Long.compare(
                                creationA.compileId().source().value(),
                                creationB.compileId().source().value());
                        if (c != 0) yield c;
                        c = CreationId.locCompare(creationA.loc(), creationB.loc());
                        if (c != 0) yield c;
                        yield Long.compare(creationA.ordinal(), creationB.ordinal());
                    }
                };
        };
    }

    private static int compareRecord(Record a, Record b) {
        var ae = a.entries();
        var be = b.entries();
        int n = Math.min(ae.size(), be.size());
        for (int i = 0; i < n; i++) {
            int c = CANONICAL_ORDER.compare(ae.get(i).key(), be.get(i).key());
            if (c != 0) return c;
            c = CANONICAL_ORDER.compare(ae.get(i).value(), be.get(i).value());
            if (c != 0) return c;
        }
        return Integer.compare(ae.size(), be.size());
    }

    String constKeyToCanonical();

    int constKeyRank();

    static boolean allInts(Iterable<ConstKey> keys) {
        for (var key : keys) {
            switch (key) {
                case Int i -> {}
                default -> {
                    return false;
                }
            }
        }
        return true;
    }

    static ConstKey shiftInt(ConstKey key, int by) {
        return switch (key) {
            case Int i -> new Int(i.value().add(BigInteger.valueOf(by)));
            default ->
                throw new IllegalStateException("ConstKey::shiftInt: not an integer key " + key.constKeyToCanonical());
        };
    }

    static Int ofIndex(long index) {
        return new Int(BigInteger.valueOf(index));
    }

    static <V> TOrderedMap<ConstKey, V> indexed(TList<V> elements) {
        var out = new TOrderedMap<ConstKey, V>();
        for (int i = 0; i < elements.size(); i++) out.put(ofIndex(i), elements.get(i));
        return out;
    }

    static Record record(TOrderedMap<ConstKey, ConstKey> entries) {
        var sorted = new TList<RecordEntry>(entries.size());
        for (var e : entries.entrySet()) sorted.add(new RecordEntry(e.getKey(), e.getValue()));
        sorted.sort((x, y) -> CANONICAL_ORDER.compare(x.key(), y.key()));
        return new Record(IList.from(sorted));
    }

    static Type dynamicType() {
        return new TypeConstkeyDynamic();
    }
}
