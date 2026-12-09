package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import sonar.fluxnetworks.api.energy.BigNumber;

public interface OreProcessingInputInventory {
    List<AbsoluteMiningInventory.ExactEntry> itemEntries();

    BigNumber getItemAmount(ResourceLocation id);

    BigNumber extractItemExact(ResourceLocation id, BigNumber maximum, boolean simulate);

    boolean restoreItems(Map<ResourceLocation, BigNumber> amounts);

    default UUID processingInputIdentity() {
        return null;
    }

    default OreProcessingInputTransactions.Receipt processingInputReceipt(UUID transactionId) {
        return null;
    }

    default boolean retainProcessingInput(UUID transactionId, boolean protect) {
        return false;
    }

    default boolean applyProcessingInput(UUID transactionId, ResourceLocation input, BigNumber amount,
                                         OreProcessingInputTransactions.Action action) {
        return false;
    }

    default void beginBatch() {
    }

    default void endBatch() {
    }
}
