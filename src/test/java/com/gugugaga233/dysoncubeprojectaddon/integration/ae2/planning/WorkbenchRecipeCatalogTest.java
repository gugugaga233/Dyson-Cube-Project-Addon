package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class WorkbenchRecipeCatalogTest {
    @Test
    void clearsCachedRecipeIndexAfterReload() {
        WorkbenchRecipeCatalog.RecipeIndexCache<Integer> cache =
                new WorkbenchRecipeCatalog.RecipeIndexCache<>();
        Object manager = new Object();
        AtomicInteger rebuilds = new AtomicInteger();

        assertEquals(1, cache.get(manager, 0, rebuilds::incrementAndGet));
        assertEquals(1, cache.get(manager, 0, rebuilds::incrementAndGet));
        cache.clear();
        assertEquals(2, cache.get(manager, 0, rebuilds::incrementAndGet));
    }
}
