package com.gugugaga233.dysoncubeprojectaddon.integration.jei;

import com.gugugaga233.dysoncubeprojectaddon.DysonCubeProject;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeManager;

final class DysonCellRecipeCategory implements IRecipeCategory<DysonCellRecipeCategory.DisplayRecipe> {
    private static final int SLOT_SIZE = 18;
    private static final int GRID_SIDE = 3;
    private static final int GRID_SLOTS = GRID_SIDE * GRID_SIDE;
    private static final int ORIGIN = 1;
    private static final int OUTPUT_X = ORIGIN + GRID_SIDE * SLOT_SIZE + 4;
    private static final ResourceLocation STORAGE_CELL =
            new ResourceLocation(DysonCubeProject.MODID, "dyson_storage_cell");
    private static final Set<ResourceLocation> CELL_OUTPUTS = Set.of(
            STORAGE_CELL,
            new ResourceLocation(DysonCubeProject.MODID, "dyson_fluid_storage_cell"),
            new ResourceLocation(DysonCubeProject.MODID, "dyson_exact_storage_cell"),
            new ResourceLocation(DysonCubeProject.MODID, "dyson_exact_fluid_storage_cell"));

    private final IDrawable background;
    private final IDrawable slotBackground;
    private final IDrawable icon;

    DysonCellRecipeCategory(IGuiHelper guiHelper) {
        background = guiHelper.createBlankDrawable(OUTPUT_X + SLOT_SIZE + 1, GRID_SIDE * SLOT_SIZE + 2);
        slotBackground = guiHelper.getSlotDrawable();
        icon = guiHelper.createDrawableItemStack(BuiltInRegistries.ITEM.get(STORAGE_CELL).getDefaultInstance());
    }

    static List<DisplayRecipe> collect(RecipeManager manager, RegistryAccess registries) {
        var recipes = new ArrayList<DisplayRecipe>();
        for (var entry : manager.getRecipes()) {
            if (!(entry instanceof CraftingRecipe recipe) || !recipe.isSpecial()) continue;
            var output = recipe.getResultItem(registries);
            if (output.isEmpty() || !CELL_OUTPUTS.contains(BuiltInRegistries.ITEM.getKey(output.getItem()))) continue;
            var ingredients = recipe.getIngredients();
            if (ingredients.size() != GRID_SLOTS) continue;
            var inputs = ingredients.stream()
                    .map(ingredient -> Arrays.stream(ingredient.getItems()).map(ItemStack::copy).toList())
                    .toList();
            recipes.add(new DisplayRecipe(recipe.getId(), inputs, output.copy()));
        }
        return List.copyOf(recipes);
    }

    @Override
    public RecipeType<DisplayRecipe> getRecipeType() {
        return DCPJeiPlugin.DYSON_CELLS;
    }

    @Override
    public Component getTitle() {
        return Component.translatable("jei.dysoncubeproject.category.dyson_cells");
    }

    @Override
    public IDrawable getBackground() {
        return background;
    }

    @Override
    public IDrawable getIcon() {
        return icon;
    }

    @Override
    public ResourceLocation getRegistryName(DisplayRecipe recipe) {
        return recipe.id();
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, DisplayRecipe recipe, IFocusGroup focuses) {
        for (int index = 0; index < GRID_SLOTS; index++) {
            builder.addSlot(RecipeIngredientRole.INPUT,
                            ORIGIN + index % GRID_SIDE * SLOT_SIZE, ORIGIN + index / GRID_SIDE * SLOT_SIZE)
                    .setBackground(slotBackground, -1, -1)
                    .addItemStacks(recipe.inputs().get(index));
        }
        builder.addSlot(RecipeIngredientRole.OUTPUT, OUTPUT_X, ORIGIN + SLOT_SIZE)
                .setBackground(slotBackground, -1, -1)
                .addItemStack(recipe.output());
    }

    record DisplayRecipe(ResourceLocation id, List<List<ItemStack>> inputs, ItemStack output) {
    }
}
