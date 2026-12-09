package com.gugugaga233.dysoncubeprojectaddon.integration.jei;

import com.gugugaga233.dysoncubeprojectaddon.recipe.CompressionRecipe;
import com.gugugaga233.dysoncubeprojectaddon.DysonCubeProject;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RecipesUpdatedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Client-only helpers for the JEI plugin.
 *
 * <p>This class deliberately holds every {@code net.minecraft.client} reference used by the JEI
 * integration. {@code side = "CLIENT"} in {@code neoforge.mods.toml} only affects dependency
 * resolution; it does <em>not</em> stop the addon's classes from loading on a dedicated server.
 * Keeping the client references isolated here means {@link DCPJeiPlugin} itself can be loaded
 * without touching client-only classes.
 */
@Mod.EventBusSubscriber(modid = DysonCubeProject.MODID, value = Dist.CLIENT)
public final class JeiClientRecipes {
    private static RecipeManager manager;
    private static List<CompressionRecipe> recipes = List.of();

    private JeiClientRecipes() {
    }

    /** Returns the loaded compression recipes, or an empty list when no world is present. */
    static List<CompressionRecipe> compressionRecipes() {
        var connection = Minecraft.getInstance().getConnection();
        var current = connection == null ? null : connection.getRecipeManager();
        if (manager != current) {
            manager = current;
            recipes = List.copyOf(CompressionRecipeLookup.collect(current));
        }
        return recipes;
    }

    static List<DysonCellRecipeCategory.DisplayRecipe> dysonCellRecipes() {
        var level = Minecraft.getInstance().level;
        return level == null ? List.of()
                : DysonCellRecipeCategory.collect(level.getRecipeManager(), level.registryAccess());
    }

    @SubscribeEvent
    public static void recipesUpdated(RecipesUpdatedEvent event) {
        manager = null;
        recipes = List.of();
    }
}
