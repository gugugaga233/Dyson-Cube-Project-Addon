package com.gugugaga233.dysoncubeprojectaddon.integration.jei;

import java.util.List;
import net.minecraft.world.item.ItemStack;

record DysonCellJeiRecipe(List<List<ItemStack>> inputs, ItemStack output) {
    DysonCellJeiRecipe {
        inputs = inputs.stream()
                .map(stacks -> stacks.stream().map(ItemStack::copy).toList())
                .toList();
        output = output.copy();
    }
}
