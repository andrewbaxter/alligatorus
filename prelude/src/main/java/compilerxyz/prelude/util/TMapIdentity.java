package compilerxyz.prelude.util;

import java.util.IdentityHashMap;

public final class TMapIdentity<K, V> {
    private final IdentityHashMap<K, V> backing = new IdentityHashMap<>();

    public Opt<V> getOpt(K key) {
        var v = backing.get(key);
        return v == null ? Opt.none() : Opt.some(v);
    }

    public int size() {
        return backing.size();
    }

    public boolean isEmpty() {
        return backing.isEmpty();
    }

    public void put(K key, V value) {
        backing.put(key, value);
    }

    public void remove(K key) {
        backing.remove(key);
    }
}
