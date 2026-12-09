package com.gugugaga233.dysoncubeprojectaddon.integration.jei;

import com.gugugaga233.dysoncubeprojectaddon.DysonCubeProject;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.IRecipeSlotBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.category.AbstractRecipeCategory;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public final class DysonCellRecipeCategory extends AbstractRecipeCategory<DysonCellJeiRecipe> {
    private static final int SLOT_SIZE = 18;
    private static final int GRID_ORIGIN_X = 1;
    private static final int GRID_ORIGIN_Y = 1;
    private static final int GRID_WIDTH = 3 * SLOT_SIZE;
    private static final int ARROW_GAP = 4;
    private static final int WIDTH = GRID_ORIGIN_X + GRID_WIDTH + ARROW_GAP + SLOT_SIZE + 1;
    private static final int HEIGHT = GRID_ORIGIN_Y + 3 * SLOT_SIZE + 1;

    private final IDrawable slotBackground;

    public DysonCellRecipeCategory(IGuiHelper guiHelper,
                                   mezz.jei.api.recipe.RecipeType<DysonCellJeiRecipe> recipeType) {
        super(recipeType,
                Component.translatable("jei.dysoncubeproject.category.dyson_cells"),
                guiHelper.createDrawableItemStack(new ItemStack(storageCellIcon())),
                WIDTH,
                HEIGHT);
        this.slotBackground = guiHelper.getSlotDrawable();
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, DysonCellJeiRecipe recipe, IFocusGroup focuses) {
        for (int index = 0; index < 9; index++) {
            IRecipeSlotBuilder slot = builder.addSlot(RecipeIngredientRole.INPUT,
                    GRID_ORIGIN_X + index % 3 * SLOT_SIZE,
                    GRID_ORIGIN_Y + index / 3 * SLOT_SIZE);
            slot.setBackground(slotBackground, -1, -1);
            List<ItemStack> stacks = recipe.inputs().get(index);
            if (!stacks.isEmpty()) slot.addItemStacks(stacks);
        }

        IRecipeSlotBuilder output = builder.addSlot(RecipeIngredientRole.OUTPUT,
                GRID_ORIGIN_X + GRID_WIDTH + ARROW_GAP,
                GRID_ORIGIN_Y + SLOT_SIZE);
        output.setBackground(slotBackground, -1, -1);
        output.addItemStack(recipe.output());
    }

    private static Item storageCellIcon() {
        Item item = BuiltInRegistries.ITEM.get(
                ResourceLocation.fromNamespaceAndPath(DysonCubeProject.MODID, "dyson_storage_cell"));
        return item == Items.AIR ? Items.CRAFTING_TABLE : item;
    }
}
