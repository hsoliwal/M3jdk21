package demo;

import java.util.Map;

/** A bounded cache. */
public final class Cache<K, V> implements AutoCloseable {
    private final int capacity;
    private final Map<K, V> map;

    /** Creates a cache. */
    public Cache(int capacity, Map<K, V> map) { this.capacity = capacity; this.map = map; }

    /** @return the value */
    public V get(K key) { return map.get(key); }

    @Override
    public void close() { map.clear(); }
}
