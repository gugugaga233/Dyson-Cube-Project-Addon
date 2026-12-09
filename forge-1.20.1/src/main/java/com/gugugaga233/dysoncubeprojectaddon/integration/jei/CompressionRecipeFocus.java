package com.gugugaga233.dysoncubeprojectaddon.integration.jei;

import com.gugugaga233.dysoncubeprojectaddon.DCPAttachments;
import com.gugugaga233.dysoncubeprojectaddon.item.CompressedItem;
import com.gugugaga233.dysoncubeprojectaddon.recipe.CompressionRecipe;
import java.math.BigInteger;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.world.item.ItemStack;

final class CompressionRecipeFocus {
    private CompressionRecipeFocus() {
    }

    static boolean matches(CompressionRecipe recipe, ItemStack stack, RecipeIngredientRole role) {
        if (stack.isEmpty()) return false;
        if (role == RecipeIngredientRole.INPUT) {
            return stack.is(recipe.baseOnly() ? recipe.baseItem() : recipe.item());
        }
        if (role != RecipeIngredientRole.OUTPUT || !stack.is(recipe.item())) return false;
        boolean firstLevel = CompressedItem.getLevel(stack).equals(BigInteger.ONE);
        return recipe.baseOnly() ? firstLevel && !stack.isDamaged()
                && ItemStack.isSameItemSameTags(stack, recipe.getResultItem(null))
                : !firstLevel;
    }

    static ItemStack input(CompressionRecipe recipe, ItemStack stack, RecipeIngredientRole role) {
        if (recipe.baseOnly()) return new ItemStack(recipe.baseItem());
        if (!matches(recipe, stack, role)) return CompressedItem.withLevel(recipe.item(), BigInteger.ONE);
        ItemStack input = stack.copyWithCount(1);
        if (role == RecipeIngredientRole.OUTPUT) {
            DCPAttachments.COMPRESSION_LEVEL.set(input, CompressedItem.getLevel(stack).subtract(BigInteger.ONE));
        }
        return input;
    }

    static ItemStack output(CompressionRecipe recipe, ItemStack input) {
        if (recipe.baseOnly()) return recipe.getResultItem(null);
        ItemStack output = input.copyWithCount(1);
        DCPAttachments.COMPRESSION_LEVEL.set(output, CompressedItem.getLevel(input).add(BigInteger.ONE));
        return output;
    }
}
