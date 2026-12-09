package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import appeng.api.storage.cells.StorageCell;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;

class DysonNormalCellCacheTest {
    @Test
    void reusesAResolvedViewUntilTheStackChanges() {
        DysonNormalCellCache cache = new DysonNormalCellCache();
        AtomicInteger resolves = new AtomicInteger();
        StorageCell first = null;

        ItemStack stack = new ItemStack(Items.DIAMOND);
        StorageCell resolved = cache.get(stack, ignored -> {
            resolves.incrementAndGet();
            return first;
        });
        assertEquals(1, resolves.get());
        assertSame(resolved, cache.get(stack, ignored -> {
            resolves.incrementAndGet();
            return null;
        }));
        assertEquals(1, resolves.get());
    }

    @Test
    void resolvesAgainWhenAStackObjectOrItsComponentsChange() {
        DysonNormalCellCache cache = new DysonNormalCellCache();
        AtomicInteger resolves = new AtomicInteger();
        ItemStack first = new ItemStack(Items.DIAMOND);
        ItemStack second = first.copy();

        cache.get(first, ignored -> {
            resolves.incrementAndGet();
            return null;
        });
        cache.get(second, ignored -> {
            resolves.incrementAndGet();
            return null;
        });
        assertEquals(2, resolves.get());

        second.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,
                net.minecraft.network.chat.Component.literal("changed"));
        cache.get(second, ignored -> {
            resolves.incrementAndGet();
            return null;
        });
        assertEquals(3, resolves.get());
    }
}
