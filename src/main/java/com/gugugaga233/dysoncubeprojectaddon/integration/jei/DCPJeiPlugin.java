package com.gugugaga233.dysoncubeprojectaddon.integration.jei;

import com.gugugaga233.dysoncubeprojectaddon.DysonCubeProject;
import com.gugugaga233.dysoncubeprojectaddon.recipe.CompressionRecipe;
import java.util.List;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.registration.IRecipeTransferRegistration;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeHolder;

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

    public static final RecipeType<RecipeHolder<CompressionRecipe>> COMPRESSION =
            RecipeType.createRecipeHolderType(
                    ResourceLocation.fromNamespaceAndPath(DysonCubeProject.MODID, "compression"));
    public static final RecipeType<DysonCellJeiRecipe> DYSON_CELLS = RecipeType.create(
            DysonCubeProject.MODID,
            "dyson_cells",
            DysonCellJeiRecipe.class);

    @Override
    public ResourceLocation getPluginUid() {
        return ResourceLocation.fromNamespaceAndPath(DysonCubeProject.MODID, "jei_plugin");
    }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        IGuiHelper guiHelper = registration.getJeiHelpers().getGuiHelper();
        registration.addRecipeCategories(new CompressionRecipeCategory(guiHelper, COMPRESSION));
        if (DysonCubeProject.isAE2IntegrationEnabled()) {
            registration.addRecipeCategories(new DysonCellRecipeCategory(guiHelper, DYSON_CELLS));
        }
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        registration.addRecipes(COMPRESSION, compressionRecipes());
        if (DysonCubeProject.isAE2IntegrationEnabled()) {
            registration.addRecipes(DYSON_CELLS, JeiClientRecipes.dysonCellRecipes());
        }
    }

    @Override
    public void registerRecipeTransferHandlers(IRecipeTransferRegistration registration) {
        if (DysonCubeProject.isAE2IntegrationEnabled()) {
            DysonPatternJeiTransfer.register(registration, COMPRESSION);
        }
    }

    @Override
    public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
        // Compression recipes are crafting-table shaped, so the crafting table is the catalyst.
        registration.addRecipeCatalyst(Items.CRAFTING_TABLE.getDefaultInstance(), COMPRESSION);
        if (DysonCubeProject.isAE2IntegrationEnabled()) {
            registration.addRecipeCatalyst(Items.CRAFTING_TABLE.getDefaultInstance(), DYSON_CELLS);
        }
    }

    private static List<RecipeHolder<CompressionRecipe>> compressionRecipes() {
        return JeiClientRecipes.compressionRecipes();
    }
}
