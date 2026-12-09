package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.AbsoluteMiningInventory;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingCellInput;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.BigNumber;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

final class DysonOreProcessingCellInput implements OreProcessingCellInput {
    private final ItemStack stack;
    private final DysonStorageCellInventory inventory;

    private DysonOreProcessingCellInput(ItemStack stack) {
        this.stack = stack;
        this.inventory = new DysonStorageCellInventory(stack, null);
    }

    static OreProcessingCellInput open(ItemStack stack) {
        return stack.getItem() instanceof DysonBulkStorageCellItem
                || stack.getItem() instanceof DysonStorageCellItem
                ? new DysonOreProcessingCellInput(stack) : null;
    }

    @Override
    public List<AbsoluteMiningInventory.ExactEntry> entries() {
        return inventory.exactEntries().stream().map(entry ->
                new AbsoluteMiningInventory.ExactEntry(entry.id(), entry.amount().displayNumber())).toList();
    }

    @Override
    public BigNumber quoteDebit(ResourceLocation id, BigNumber maximum) {
        BigNumber debit = inventory.extractExact(id, DysonStorageAmount.fromLedger(maximum), true).exactNumber();
        return debit == null ? BigNumber.valueOf(0L) : debit;
    }

    @Override
    public ItemStack prepareDebit(Map<ResourceLocation, BigNumber> amounts) {
        ItemStack staged = stack.copy();
        DysonStorageCellInventory candidate = new DysonStorageCellInventory(staged, null);
        candidate.beginBatch();
        for (var entry : amounts.entrySet()) {
            DysonStorageAmount requested = DysonStorageAmount.fromLedger(entry.getValue());
            if (requested.isZero()
                    || candidate.extractExact(entry.getKey(), requested, false).compareTo(requested) != 0) {
                return ItemStack.EMPTY;
            }
        }
        candidate.endBatch();
        return staged;
    }
}
