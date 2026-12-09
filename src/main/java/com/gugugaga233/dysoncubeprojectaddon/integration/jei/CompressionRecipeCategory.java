package com.gugugaga233.dysoncubeprojectaddon.integration.jei;

import com.gugugaga233.dysoncubeprojectaddon.DCPContent;
import com.gugugaga233.dysoncubeprojectaddon.item.CompressedItem;
import com.gugugaga233.dysoncubeprojectaddon.recipe.CompressionRecipe;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.IRecipeSlotBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.category.AbstractRecipeCategory;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;

/**
 * JEI category for {@link CompressionRecipe}.
 *
 * <p>The real inputs are 3x3 stacks of a compressed item carrying a specific
 * {@code compression_level} data component, which a plain {@code Ingredient} cannot describe.
 * The layout therefore renders the exact 3x3 grid of tagged stacks, which also lets JEI's focus
 * system match a hovered compressed item to both the recipe that produces it and the one that
 * consumes it.
 */
public final class CompressionRecipeCategory extends AbstractRecipeCategory<RecipeHolder<CompressionRecipe>> {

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

    public CompressionRecipeCategory(IGuiHelper guiHelper,
                                     mezz.jei.api.recipe.RecipeType<RecipeHolder<CompressionRecipe>> recipeType) {
        super(recipeType,
                Component.translatable("jei.dysoncubeproject.category.compression"),
                guiHelper.createDrawableItemStack(new ItemStack(DCPContent.Items.COMPRESSED_IRON_BLOCK.get())),
                WIDTH,
                HEIGHT);
        this.slotBackground = guiHelper.getSlotDrawable();
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, RecipeHolder<CompressionRecipe> holder, IFocusGroup focuses) {
        CompressionRecipe recipe = holder.value();
        List<ItemStack> inputs = inputStacks(recipe);

        // Input grid (3x3), matching the crafting shape the recipe actually matches.
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 3; column++) {
                IRecipeSlotBuilder slot = builder.addSlot(RecipeIngredientRole.INPUT,
                        GRID_ORIGIN_X + column * SLOT_SIZE,
                        GRID_ORIGIN_Y + row * SLOT_SIZE);
                slot.setBackground(slotBackground, -1, -1);
                slot.addItemStacks(inputs);
            }
        }

        // Output: the compressed result.
        IRecipeSlotBuilder output = builder.addSlot(RecipeIngredientRole.OUTPUT,
                GRID_ORIGIN_X + GRID_WIDTH + ARROW_GAP,
                GRID_ORIGIN_Y + SLOT_SIZE);
        output.setBackground(slotBackground, -1, -1);
        output.addItemStack(recipe.getResultItem(null));
    }

    /**
     * Builds the candidate input stacks for one recipe.
     *
     * <p>JEI cycles through every stack in a slot, so the level-up recipes cannot enumerate all
     * levels. Level 1 (the base material) plus level 2 are shown, which conveys "9 identical items
     * in, one level higher out".
     */
    private static List<ItemStack> inputStacks(CompressionRecipe recipe) {
        List<ItemStack> stacks = new ArrayList<>(2);
        if (recipe.baseOnly()) {
            Item base = recipe.baseItem();
            if (base != null) {
                stacks.add(new ItemStack(base));
            }
        } else {
            Item item = recipe.item();
            stacks.add(CompressedItem.withLevel(item, BigInteger.ONE));
            stacks.add(CompressedItem.withLevel(item, BigInteger.TWO));
        }
        if (stacks.isEmpty()) {
            stacks.add(ItemStack.EMPTY);
        }
        return stacks;
    }
}
