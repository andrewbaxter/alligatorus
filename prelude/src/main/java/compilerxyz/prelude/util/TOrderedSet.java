package compilerxyz.prelude.util;

import java.util.Iterator;
import java.util.LinkedHashSet;

public final class TOrderedSet<T> implements Iterable<T> {
    private final LinkedHashSet<T> backing;

    public TOrderedSet() {
        this.backing = new LinkedHashSet<>();
    }

    public TOrderedSet(int initialCapacity) {
        this.backing = new LinkedHashSet<>(initialCapacity);
    }

    @Override
    public Iterator<T> iterator() {
        return backing.iterator();
    }

    public boolean add(T element) {
        return backing.add(element);
    }

    @Override
    public String toString() {
        return backing.toString();
    }
}
