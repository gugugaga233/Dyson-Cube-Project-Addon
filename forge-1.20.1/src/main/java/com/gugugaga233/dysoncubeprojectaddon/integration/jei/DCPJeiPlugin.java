package com.gugugaga233.dysoncubeprojectaddon.integration.jei;

import com.gugugaga233.dysoncubeprojectaddon.DysonCubeProject;
import com.gugugaga233.dysoncubeprojectaddon.recipe.CompressionRecipe;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IAdvancedRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;

/**
 * JEI plugin exposing the compression recipes in their own category.
 *
 * <p>This class is only ever instantiated by JEI (through the {@link JeiPlugin} annotation), so the
 * addon loads and runs normally when JEI is not installed. It intentionally contains no
 * {@code net.minecraft.client} references — those live in {@link JeiClientRecipes} so that loading
 * this class on a dedicated server cannot fail.
 */
@JeiPlugin
public final class DCPJeiPlugin implements IModPlugin {

    public static final RecipeType<CompressionRecipe> COMPRESSION =
            RecipeType.create(DysonCubeProject.MODID, "compression", CompressionRecipe.class);
    static final RecipeType<DysonCellRecipeCategory.DisplayRecipe> DYSON_CELLS =
            RecipeType.create(DysonCubeProject.MODID, "dyson_cells", DysonCellRecipeCategory.DisplayRecipe.class);

    @Override
    public ResourceLocation getPluginUid() {
        return new ResourceLocation(DysonCubeProject.MODID, "jei_plugin");
    }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        IGuiHelper guiHelper = registration.getJeiHelpers().getGuiHelper();
        registration.addRecipeCategories(new CompressionRecipeCategory(guiHelper, COMPRESSION));
        if (DysonCubeProject.isAE2IntegrationEnabled()) {
            registration.addRecipeCategories(new DysonCellRecipeCategory(guiHelper));
        }
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        if (DysonCubeProject.isAE2IntegrationEnabled()) {
            registration.addRecipes(DYSON_CELLS, JeiClientRecipes.dysonCellRecipes());
        }
    }

    @Override
    public void registerAdvanced(IAdvancedRegistration registration) {
        registration.addRecipeManagerPlugin(new CompressionRecipeManagerPlugin(JeiClientRecipes::compressionRecipes));
    }

    @Override
    public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
        // Compression recipes are crafting-table shaped, so the crafting table is the catalyst.
        registration.addRecipeCatalyst(Items.CRAFTING_TABLE.getDefaultInstance(), COMPRESSION);
        if (DysonCubeProject.isAE2IntegrationEnabled()) {
            registration.addRecipeCatalyst(Items.CRAFTING_TABLE.getDefaultInstance(), DYSON_CELLS);
        }
    }

}
