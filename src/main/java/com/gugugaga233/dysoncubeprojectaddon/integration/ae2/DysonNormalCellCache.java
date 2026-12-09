package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.storage.cells.StorageCell;
import java.util.function.Function;
import net.minecraft.world.item.ItemStack;

final class DysonNormalCellCache {
    private ItemStack reference = ItemStack.EMPTY;
    private ItemStack snapshot = ItemStack.EMPTY;
    private StorageCell value;
    private boolean resolved;

    StorageCell get(ItemStack stack, Function<ItemStack, StorageCell> resolver) {
        if (stack == null || stack.isEmpty()) {
            clear();
            return null;
        }
        if (!resolved || DysonCellStackIdentity.changed(snapshot, reference, stack)) {
            value = resolver.apply(stack);
            reference = stack;
            snapshot = stack.copy();
            resolved = true;
        }
        return value;
    }

    void clear() {
        reference = ItemStack.EMPTY;
        snapshot = ItemStack.EMPTY;
        value = null;
        resolved = false;
    }
}
