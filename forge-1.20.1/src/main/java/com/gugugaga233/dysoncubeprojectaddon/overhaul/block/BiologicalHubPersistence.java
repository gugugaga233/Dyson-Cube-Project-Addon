package com.gugugaga233.dysoncubeprojectaddon.overhaul.block;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.BiologicalHubBlockEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;

public final class BiologicalHubPersistence {
    private BiologicalHubPersistence() { }

    public static ItemStack portableStack(Block block, BiologicalHubBlockEntity hub) {
        ItemStack stack = new ItemStack(block);
        BlockItem.setBlockEntityData(stack, hub.getType(), hub.portableData());
        return stack;
    }
}
