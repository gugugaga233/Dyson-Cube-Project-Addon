package com.gugugaga233.dysoncubeprojectaddon.overhaul.block;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.BiologicalHubBlockEntity;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Block;

public final class BiologicalHubPersistence {
    private BiologicalHubPersistence() { }

    public static ItemStack portableStack(Block block, BiologicalHubBlockEntity hub,
                                          HolderLookup.Provider provider) {
        ItemStack stack = new ItemStack(block);
        stack.set(DataComponents.BLOCK_ENTITY_DATA, CustomData.of(hub.portableData(provider)));
        return stack;
    }
}
