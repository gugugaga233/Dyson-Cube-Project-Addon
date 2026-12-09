package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.recipe;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

final class RecipeGrid {
    private RecipeGrid() { }

    static int ingredientCount(CraftingContainer input) {
        int count = 0;
        for (int slot = 0; slot < input.getContainerSize(); slot++) {
            if (!input.getItem(slot).isEmpty()) count++;
        }
        return count;
    }

    static List<ItemStack> items(CraftingContainer input) {
        List<ItemStack> stacks = new ArrayList<>(input.getContainerSize());
        for (int slot = 0; slot < input.getContainerSize(); slot++) {
            stacks.add(input.getItem(slot));
        }
        return stacks;
    }

    static ItemStack copyWithItem(ItemStack source, Item output) {
        ItemStack result = new ItemStack(output);
        if (source.getTag() != null) result.setTag(source.getTag().copy());
        return result;
    }
}
