package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.BigNumber;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

public interface OreProcessingCellInput {
    List<AbsoluteMiningInventory.ExactEntry> entries();

    BigNumber quoteDebit(ResourceLocation id, BigNumber maximum);

    ItemStack prepareDebit(Map<ResourceLocation, BigNumber> amounts);
}
