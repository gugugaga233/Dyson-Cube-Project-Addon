package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import sonar.fluxnetworks.api.energy.BigNumber;

/** Shared exact-number storage contract used by the Dyson IO port. */
interface DysonCellStorage {
    void rebindStack(ItemStack stack, boolean contentsChanged);

    DysonStorageCellInventory.Kind kind();

    List<DysonStorageCellInventory.ExactEntry> exactEntries();

    BigNumber insertExact(ResourceLocation id, BigNumber amount, boolean simulate);

    BigNumber extractExact(ResourceLocation id, BigNumber maximum, boolean simulate);

    default BigNumber extractExactForDysonTransfer(ResourceLocation id, BigNumber maximum,
                                                   boolean simulate) {
        return extractExact(id, maximum, simulate);
    }

    void beginBatch();

    void endBatch();

    boolean isBulk();
}
