package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class MiningHubLookupCacheTest {
    @Test
    void cachesPositiveAndNegativeLookupsForFiveTicks() {
        MiningHubLookupCache<String> cache = new MiningHubLookupCache<>();
        AtomicInteger lookups = new AtomicInteger();

        assertEquals("hub", cache.get(100, null, ignored -> {
            lookups.incrementAndGet();
            return "hub";
        }));
        assertEquals("hub", cache.get(104, null, ignored -> {
            lookups.incrementAndGet();
            return "other";
        }));
        assertEquals(1, lookups.get());

        assertEquals("refreshed", cache.get(105, null, ignored -> {
            lookups.incrementAndGet();
            return "refreshed";
        }));
        assertEquals(2, lookups.get());

        cache.invalidate();
        assertNull(cache.get(106, null, ignored -> {
            lookups.incrementAndGet();
            return null;
        }));
        assertNull(cache.get(109, null, ignored -> {
            lookups.incrementAndGet();
            return "hub";
        }));
        assertEquals("hub", cache.get(111, null, ignored -> {
            lookups.incrementAndGet();
            return "hub";
        }));
        assertEquals(4, lookups.get());
    }

    @Test
    void refreshesWhenOwnerChangesOrCacheExpires() {
        MiningHubLookupCache<String> cache = new MiningHubLookupCache<>();
        UUID firstOwner = UUID.randomUUID();
        UUID secondOwner = UUID.randomUUID();
        AtomicInteger lookups = new AtomicInteger();

        String first = cache.get(200, firstOwner, ignored -> "first");
        String second = cache.get(201, secondOwner, ignored -> {
            lookups.incrementAndGet();
            return "second";
        });
        String expired = cache.get(207, secondOwner, ignored -> {
            lookups.incrementAndGet();
            return "refreshed";
        });

        assertEquals("first", first);
        assertEquals("second", second);
        assertEquals("refreshed", expired);
        assertEquals(2, lookups.get());
    }

    @Test
    void invalidationForcesTheNextLookup() {
        MiningHubLookupCache<Object> cache = new MiningHubLookupCache<>();
        Object first = new Object();
        Object second = new Object();

        assertSame(first, cache.get(0, null, ignored -> first));
        cache.invalidate();
        assertSame(second, cache.get(1, null, ignored -> second));
    }
}
