package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;
import java.util.function.Supplier;

final class TimedGridSnapshotCache<K, V> {
    private final long lifetimeTicks;
    private final Map<K, Entry<V>> entries = new WeakHashMap<>();

    TimedGridSnapshotCache(long lifetimeTicks) {
        if (lifetimeTicks <= 0) throw new IllegalArgumentException("lifetimeTicks must be positive");
        this.lifetimeTicks = lifetimeTicks;
    }

    synchronized V get(K key, long gameTime, Supplier<V> loader) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(loader, "loader");
        Entry<V> current = entries.get(key);
        if (current != null && gameTime >= current.gameTime()
                && gameTime - current.gameTime() < lifetimeTicks) {
            return current.value();
        }

        V value = Objects.requireNonNull(loader.get(), "snapshot");
        entries.put(key, new Entry<>(gameTime, value));
        return value;
    }

    synchronized void invalidate(K key) {
        if (key != null) entries.remove(key);
    }

    private record Entry<V>(long gameTime, V value) {
    }
}
