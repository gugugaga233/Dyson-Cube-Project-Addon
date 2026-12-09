package com.gugugaga233.dysoncubeprojectaddon.integration.jei;

import com.gugugaga233.dysoncubeprojectaddon.recipe.CompressionRecipe;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeHolder;

/**
 * Client-only helpers for the JEI plugin.
 *
 * <p>This class deliberately holds every {@code net.minecraft.client} reference used by the JEI
 * integration. {@code side = "CLIENT"} in {@code neoforge.mods.toml} only affects dependency
 * resolution; it does <em>not</em> stop the addon's classes from loading on a dedicated server.
 * Keeping the client references isolated here means {@link DCPJeiPlugin} itself can be loaded
 * without touching client-only classes.
 */
final class JeiClientRecipes {
    private static final Set<ResourceLocation> DYSON_CELL_OUTPUTS = Set.of(
            ResourceLocation.fromNamespaceAndPath("dysoncubeproject_addon", "dyson_storage_cell"),
            ResourceLocation.fromNamespaceAndPath("dysoncubeproject_addon", "dyson_fluid_storage_cell"),
            ResourceLocation.fromNamespaceAndPath("dysoncubeproject_addon", "dyson_exact_storage_cell"),
            ResourceLocation.fromNamespaceAndPath("dysoncubeproject_addon", "dyson_exact_fluid_storage_cell"));

    private JeiClientRecipes() {
    }

    /** Returns the loaded compression recipes, or an empty list when no world is present. */
    static List<RecipeHolder<CompressionRecipe>> compressionRecipes() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) {
            return List.of();
        }
        return CompressionRecipeLookup.collect(minecraft.level.getRecipeManager());
    }

    /** Returns AE2 cell recipes with their exact component-bearing inputs for the JEI category. */
    static List<DysonCellJeiRecipe> dysonCellRecipes() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) return List.of();

        List<DysonCellJeiRecipe> recipes = new ArrayList<>();
        for (RecipeHolder<?> holder : minecraft.level.getRecipeManager().getRecipes()) {
            if (!(holder.value() instanceof CraftingRecipe recipe)) continue;
            ItemStack output = recipe.getResultItem(minecraft.level.registryAccess());
            if (output.isEmpty() || !DYSON_CELL_OUTPUTS.contains(BuiltInRegistries.ITEM.getKey(output.getItem()))) {
                continue;
            }

            List<List<ItemStack>> inputs = recipe.getIngredients().stream()
                    .map(ingredient -> Arrays.stream(ingredient.getItems())
                            .map(ItemStack::copy)
                            .toList())
                    .toList();
            if (inputs.size() == 9) recipes.add(new DysonCellJeiRecipe(inputs, output));
        }
        return recipes;
    }
}
