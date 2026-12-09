package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Supplier;

final class TimedGridSnapshotCache<K, V> {
    private final long lifetime;
    private final Map<K, Entry<V>> values = new WeakHashMap<>();

    TimedGridSnapshotCache(long lifetime) {
        this.lifetime = Math.max(1L, lifetime);
    }

    synchronized V get(K key, long now, Supplier<V> loader) {
        Entry<V> entry = values.get(key);
        if (entry != null && now >= entry.createdAt() && now - entry.createdAt() < lifetime) return entry.value();
        V value = loader.get();
        values.put(key, new Entry<>(now, value));
        return value;
    }

    synchronized void invalidate(K key) {
        values.remove(key);
    }

    private record Entry<V>(long createdAt, V value) {
    }
}
