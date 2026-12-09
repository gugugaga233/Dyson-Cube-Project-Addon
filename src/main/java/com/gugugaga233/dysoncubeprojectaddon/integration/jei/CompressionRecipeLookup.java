package com.gugugaga233.dysoncubeprojectaddon.integration.jei;

import com.gugugaga233.dysoncubeprojectaddon.recipe.CompressionRecipe;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.item.crafting.RecipeHolder;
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
    @SuppressWarnings("unchecked")
    public static List<RecipeHolder<CompressionRecipe>> collect(RecipeManager recipeManager) {
        List<RecipeHolder<CompressionRecipe>> found = new ArrayList<>();
        if (recipeManager == null) {
            return found;
        }
        for (RecipeHolder<?> holder : recipeManager.getRecipes()) {
            if (holder.value() instanceof CompressionRecipe) {
                // Reuse the manager's own holder so JEI sees the real recipe identity rather than
                // an equivalent rebuilt copy.
                found.add((RecipeHolder<CompressionRecipe>) holder);
            }
        }
        return found;
    }
}
