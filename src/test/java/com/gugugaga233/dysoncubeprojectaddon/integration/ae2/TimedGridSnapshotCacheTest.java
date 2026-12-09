package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class TimedGridSnapshotCacheTest {
    @Test
    void cachesEmptyScansUntilExpiryInsteadOfRescanningImmediately() {
        TimedGridSnapshotCache<Object, List<String>> cache = new TimedGridSnapshotCache<>(10);
        Object owner = new Object();
        AtomicInteger scans = new AtomicInteger();
        List<String> empty = List.of();

        assertSame(empty, cache.get(owner, 100, () -> {
            scans.incrementAndGet();
            return empty;
        }));
        assertSame(empty, cache.get(owner, 109, () -> {
            scans.incrementAndGet();
            return List.of("unexpected");
        }));
        assertEquals(1, scans.get());

        assertEquals(List.of("refreshed"), cache.get(owner, 110, () -> {
            scans.incrementAndGet();
            return List.of("refreshed");
        }));
        assertEquals(2, scans.get());
    }

    @Test
    void invalidationForcesTheNextScan() {
        TimedGridSnapshotCache<Object, List<String>> cache = new TimedGridSnapshotCache<>(10);
        Object owner = new Object();
        AtomicInteger scans = new AtomicInteger();

        cache.get(owner, 100, () -> {
            scans.incrementAndGet();
            return List.of("old");
        });
        cache.invalidate(owner);

        assertEquals(List.of("new"), cache.get(owner, 101, () -> {
            scans.incrementAndGet();
            return List.of("new");
        }));
        assertEquals(2, scans.get());
    }
}
