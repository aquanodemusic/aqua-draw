package android.util;

import java.util.*;
public class LruCache<K, V> {
    private final LinkedHashMap<K, V> m = new LinkedHashMap<>(0, .75f, true); private int max, size; public LruCache(int max) { this.max = max; }
    protected int sizeOf(K k, V v) { return 1; } protected V create(K k) { return null; } protected void entryRemoved(boolean evicted, K k, V was, V now) {}
    public final V get(K k) { synchronized (this) { V v = m.get(k); if (v != null) return v; } V v = create(k); if (v != null) put(k, v); return v; }
    public final V put(K k, V v) { V was; synchronized (this) { size += sizeOf(k, v); was = m.put(k, v); if (was != null) size -= sizeOf(k, was); } if (was != null) entryRemoved(false, k, was, v); trimToSize(max); return was; }
    public final V remove(K k) { V was; synchronized (this) { was = m.remove(k); if (was != null) size -= sizeOf(k, was); } if (was != null) entryRemoved(false, k, was, null); return was; }
    public void trimToSize(int n) { while (true) { K k; V v; synchronized (this) { if (size <= n || m.isEmpty()) return; var e = m.entrySet().iterator().next(); k = e.getKey(); v = e.getValue(); m.remove(k); size -= sizeOf(k, v); } entryRemoved(true, k, v, null); } }
    public final void evictAll() { trimToSize(-1); } public final synchronized int size() { return size; } public final synchronized int maxSize() { return max; }
}
