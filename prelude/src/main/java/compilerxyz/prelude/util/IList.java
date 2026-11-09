package compilerxyz.prelude.util;

import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.annotations.Immutable;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

@Immutable
@BuiltinFull(uniqueId = 6414L)
public final class IList<T> implements Iterable<T> {
    private final List<T> backing;

    private IList(List<T> backing) {
        this.backing = backing;
    }

    @SafeVarargs
    public static <T> IList<T> of(T... elements) {
        return new IList<>(List.of(elements));
    }

    public static <T> IList<T> from(Iterable<? extends T> source) {
        var copy = new ArrayList<T>();
        for (var e : source) copy.add(e);
        return new IList<>(List.copyOf(copy));
    }

    public int size() {
        return backing.size();
    }

    public T get(int index) {
        return backing.get(index);
    }

    public boolean isEmpty() {
        return backing.isEmpty();
    }

    public boolean contains(T element) {
        return backing.contains(element);
    }

    @Override
    public Iterator<T> iterator() {
        return backing.iterator();
    }

    @Override
    public boolean equals(Object other) {
        if (!IList.class.isInstance(other)) return false;
        var o = MustCast.mustCast(IList.class, other);
        if (o.backing.size() != backing.size()) return false;
        for (int i = 0; i < backing.size(); i++) {
            if (!backing.get(i).equals(o.backing.get(i))) return false;
        }
        return true;
    }

    @Override
    public int hashCode() {
        int h = 1;
        for (var element : backing) h = 31 * h + element.hashCode();
        return h;
    }
}
