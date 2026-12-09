package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.storage.cells.ISaveProvider;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.AbsoluteMiningInventory;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingInputInventory;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingInputTransactions;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import sonar.fluxnetworks.api.energy.BigNumber;

public final class DysonOreProcessingCellInput implements OreProcessingInputInventory {
    private final DysonStorageCellInventory inventory;

    DysonOreProcessingCellInput(DysonStorageCellInventory inventory) {
        this.inventory = inventory;
    }

    public static boolean supports(ItemStack stack) {
        return stack != null && !stack.isEmpty()
                && (stack.getItem() instanceof DysonBulkStorageCellItem
                || stack.getItem() instanceof DysonStorageCellItem);
    }

    public static OreProcessingInputInventory create(ItemStack stack, Runnable onChanged) {
        if (!supports(stack)) return null;
        boolean bulk = stack.getItem() instanceof DysonBulkStorageCellItem;
        ISaveProvider saveProvider = onChanged == null ? null : onChanged::run;
        return new DysonOreProcessingCellInput(new DysonStorageCellInventory(
                stack, saveProvider, DysonStorageCellInventory.Kind.ITEM, bulk));
    }

    @Override
    public List<AbsoluteMiningInventory.ExactEntry> itemEntries() {
        return inventory.exactEntries().stream()
                .map(entry -> new AbsoluteMiningInventory.ExactEntry(entry.id(), entry.amount()))
                .toList();
    }

    @Override
    public BigNumber getItemAmount(ResourceLocation id) {
        return inventory.getExactAmount(id);
    }

    @Override
    public BigNumber extractItemExact(ResourceLocation id, BigNumber maximum, boolean simulate) {
        return inventory.extractExactForDysonTransfer(id, maximum, simulate);
    }

    @Override
    public boolean restoreItems(Map<ResourceLocation, BigNumber> amounts) {
        return inventory.replaceExactAmounts(amounts);
    }

    @Override
    public UUID processingInputIdentity() {
        if (inventory.kind() != DysonStorageCellInventory.Kind.ITEM
                || inventory.isQuarantined() || inventory.isNetworkSummary()) return null;
        UUID identity = inventory.batchIdentity();
        return inventory.isQuarantined() || inventory.isNetworkSummary() ? null : identity;
    }

    @Override
    public OreProcessingInputTransactions.Receipt processingInputReceipt(UUID transactionId) {
        return inventory.processingInputReceipt(transactionId);
    }

    @Override
    public boolean retainProcessingInput(UUID transactionId, boolean protect) {
        return inventory.retainProcessingReceipt(transactionId, protect, false);
    }

    @Override
    public boolean applyProcessingInput(UUID transactionId, ResourceLocation input, BigNumber amount,
                                         OreProcessingInputTransactions.Action action) {
        return inventory.applyProcessingInput(transactionId, input, amount, action);
    }

    @Override
    public void beginBatch() {
        inventory.beginBatch();
    }

    @Override
    public void endBatch() {
        inventory.endBatch();
    }
}
