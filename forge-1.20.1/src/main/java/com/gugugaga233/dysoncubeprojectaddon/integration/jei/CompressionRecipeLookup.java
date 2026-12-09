package com.gugugaga233.dysoncubeprojectaddon.integration.jei;

import com.gugugaga233.dysoncubeprojectaddon.recipe.CompressionRecipe;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeManager;

/**
 * Finds the loaded {@link CompressionRecipe}s for JEI.
 *
 * <p>{@code CompressionRecipe} extends {@code CustomRecipe} and has no dedicated {@code RecipeType},
 * so the recipes are discovered by filtering every loaded recipe by its value type. This mirrors how
 * the vanilla recipe manager stores them.
 */
public final class CompressionRecipeLookup {

    private CompressionRecipeLookup() {
    }

    /** Returns every loaded compression recipe, preserving recipe-manager order. */
    public static List<CompressionRecipe> collect(RecipeManager recipeManager) {
        List<CompressionRecipe> found = new ArrayList<>();
        if (recipeManager == null) {
            return found;
        }
        for (Recipe<?> recipe : recipeManager.getRecipes()) {
            if (recipe instanceof CompressionRecipe compression
                    && compression.item() instanceof com.gugugaga233.dysoncubeprojectaddon.item.CompressedItem
                    && (!compression.baseOnly() || compression.baseItem() != null)) {
                // Keep the manager's exact instance and resource identity.
                found.add(compression);
            }
        }
        return found;
    }
}
