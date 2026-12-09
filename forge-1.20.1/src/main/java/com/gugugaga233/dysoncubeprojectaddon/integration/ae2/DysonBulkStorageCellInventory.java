package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * Bulk-transfer view used by the Dyson IO port. ME drives use the regular
 * {@link DysonStorageCellInventory} view of the same stack so AE2 can mount it.
 */
public final class DysonBulkStorageCellInventory implements DysonCellStorage {
    private final DysonStorageCellInventory delegate;

    public DysonBulkStorageCellInventory(ItemStack stack, DysonStorageCellInventory.Kind kind) {
        this.delegate = new DysonStorageCellInventory(stack, null, kind);
    }

    @Override
    public DysonStorageCellInventory.Kind kind() {
        return delegate.kind();
    }

    @Override
    public List<DysonStorageCellInventory.ExactEntry> exactEntries() {
        return delegate.exactEntries();
    }

    @Override
    public DysonStorageAmount insertExact(ResourceLocation id, DysonStorageAmount amount, boolean simulate) {
        return delegate.insertExact(id, amount, simulate);
    }

    @Override
    public DysonStorageAmount extractExact(ResourceLocation id, DysonStorageAmount maximum, boolean simulate) {
        return delegate.extractExact(id, maximum, simulate);
    }

    @Override
    public void beginBatch() {
        delegate.beginBatch();
    }

    @Override
    public void endBatch() {
        delegate.endBatch();
    }

    @Override
    public boolean isBulk() {
        return true;
    }

    public int getStoredTypeCount() {
        return delegate.getStoredTypeCount();
    }

    public String getTotalDisplay() {
        return delegate.getTotalDisplay();
    }

    public Component getDescription() {
        return Component.translatable(kind() == DysonStorageCellInventory.Kind.ITEM
                ? "item.dysoncubeproject_addon.dyson_storage_cell"
                : "item.dysoncubeproject_addon.dyson_fluid_storage_cell");
    }
}
