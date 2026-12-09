package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import net.minecraft.world.item.ItemStack;

final class DysonCellStackIdentity {
    private DysonCellStackIdentity() {
    }

    static boolean same(ItemStack cached, ItemStack current) {
        return cached != null && !cached.isEmpty() && !current.isEmpty()
                && ItemStack.isSameItemSameComponents(cached, current);
    }

    static boolean changed(ItemStack cachedSnapshot, ItemStack cachedReference, ItemStack current) {
        return cachedReference != current || !same(cachedSnapshot, current);
    }
}
