package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import java.util.List;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import sonar.fluxnetworks.api.energy.BigNumber;

/**
 * Bulk-transfer view used by the Dyson IO port. ME drives use the regular
 * {@link DysonStorageCellInventory} view of the same stack so AE2 can mount it.
 */
public final class DysonBulkStorageCellInventory implements DysonCellStorage {
    private final DysonStorageCellInventory delegate;

    public DysonBulkStorageCellInventory(ItemStack stack, DysonStorageCellInventory.Kind kind) {
        this.delegate = new DysonStorageCellInventory(stack, null, kind, true);
    }

    DysonBulkStorageCellInventory(ItemStack stack, DysonStorageCellInventory.Kind kind,
                                   DataComponentType<CompoundTag> contentsType) {
        this.delegate = new DysonStorageCellInventory(stack, null, kind, true, contentsType);
    }

    @Override
    public void rebindStack(ItemStack stack, boolean contentsChanged) {
        delegate.rebindStack(stack, contentsChanged);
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
    public BigNumber insertExact(ResourceLocation id, BigNumber amount, boolean simulate) {
        return delegate.insertExact(id, amount, simulate);
    }

    @Override
    public BigNumber extractExact(ResourceLocation id, BigNumber maximum, boolean simulate) {
        return delegate.extractExact(id, maximum, simulate);
    }

    @Override
    public BigNumber extractExactForDysonTransfer(ResourceLocation id, BigNumber maximum,
                                                  boolean simulate) {
        return delegate.extractExactForDysonTransfer(id, maximum, simulate);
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

    public boolean isQuarantined() {
        return delegate.isQuarantined();
    }

    public boolean isNetworkSummary() {
        return delegate.isNetworkSummary();
    }

    public Component getDescription() {
        return Component.translatable(kind() == DysonStorageCellInventory.Kind.ITEM
                ? "item.dysoncubeproject_addon.dyson_storage_cell"
                : "item.dysoncubeproject_addon.dyson_fluid_storage_cell");
    }
}
