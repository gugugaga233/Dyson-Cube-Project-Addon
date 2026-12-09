package com.gugugaga233.dysoncubeprojectaddon.integration.jei;

import com.gugugaga233.dysoncubeprojectaddon.DCPContent;
import com.gugugaga233.dysoncubeprojectaddon.recipe.CompressionRecipe;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.IRecipeSlotBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * JEI category for {@link CompressionRecipe}.
 *
 * <p>The real inputs are 3x3 stacks of a compressed item carrying a specific
 * {@code compression_level} data component, which a plain {@code Ingredient} cannot describe.
 * The layout therefore renders the exact 3x3 grid of tagged stacks, which also lets JEI's focus
 * system match a hovered compressed item to both the recipe that produces it and the one that
 * consumes it.
 */
public final class CompressionRecipeCategory implements IRecipeCategory<CompressionRecipe> {

    private static final int SLOT_SIZE = 18;
    private static final int GRID_ORIGIN_X = 1;
    private static final int GRID_ORIGIN_Y = 1;
    private static final int GRID_WIDTH = 3 * SLOT_SIZE;
    private static final int GRID_HEIGHT = 3 * SLOT_SIZE;
    /** Gap between the input grid and the output slot. */
    private static final int ARROW_GAP = 4;
    private static final int WIDTH = GRID_ORIGIN_X + GRID_WIDTH + ARROW_GAP + SLOT_SIZE + 1;
    private static final int HEIGHT = GRID_ORIGIN_Y + GRID_HEIGHT + 1;

    private final IDrawable slotBackground;
    private final IDrawable background;
    private final IDrawable icon;
    private final mezz.jei.api.recipe.RecipeType<CompressionRecipe> recipeType;

    public CompressionRecipeCategory(IGuiHelper guiHelper,
                                     mezz.jei.api.recipe.RecipeType<CompressionRecipe> recipeType) {
        this.recipeType = recipeType;
        this.background = guiHelper.createBlankDrawable(WIDTH, HEIGHT);
        this.icon = guiHelper.createDrawableItemStack(new ItemStack(DCPContent.Items.COMPRESSED_IRON_BLOCK.get()));
        this.slotBackground = guiHelper.getSlotDrawable();
    }

    @Override
    public mezz.jei.api.recipe.RecipeType<CompressionRecipe> getRecipeType() { return recipeType; }

    @Override
    public Component getTitle() { return Component.translatable("jei.dysoncubeproject.category.compression"); }

    @Override
    public IDrawable getBackground() { return background; }

    @Override
    public IDrawable getIcon() { return icon; }

    @Override
    public net.minecraft.resources.ResourceLocation getRegistryName(CompressionRecipe recipe) {
        return recipe.getId();
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, CompressionRecipe recipe, IFocusGroup focuses) {
        var focus = focuses.getItemStackFocuses(RecipeIngredientRole.OUTPUT)
                .filter(entry -> CompressionRecipeFocus.matches(recipe, entry.getTypedValue().getIngredient(),
                        entry.getRole()))
                .findFirst().or(() -> focuses.getItemStackFocuses(RecipeIngredientRole.INPUT)
                        .filter(entry -> CompressionRecipeFocus.matches(recipe, entry.getTypedValue().getIngredient(),
                                entry.getRole())).findFirst());
        ItemStack input = focus.map(entry -> CompressionRecipeFocus.input(
                recipe, entry.getTypedValue().getIngredient(), entry.getRole()))
                .orElseGet(() -> CompressionRecipeFocus.input(recipe, ItemStack.EMPTY, RecipeIngredientRole.INPUT));

        // Input grid (3x3), matching the crafting shape the recipe actually matches.
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 3; column++) {
                IRecipeSlotBuilder slot = builder.addSlot(RecipeIngredientRole.INPUT,
                        GRID_ORIGIN_X + column * SLOT_SIZE,
                        GRID_ORIGIN_Y + row * SLOT_SIZE);
                slot.setBackground(slotBackground, -1, -1);
                slot.addItemStack(input);
            }
        }

        // Output: the compressed result.
        IRecipeSlotBuilder output = builder.addSlot(RecipeIngredientRole.OUTPUT,
                GRID_ORIGIN_X + GRID_WIDTH + ARROW_GAP,
                GRID_ORIGIN_Y + SLOT_SIZE);
        output.setBackground(slotBackground, -1, -1);
        output.addItemStack(CompressionRecipeFocus.output(recipe, input));
    }

}
