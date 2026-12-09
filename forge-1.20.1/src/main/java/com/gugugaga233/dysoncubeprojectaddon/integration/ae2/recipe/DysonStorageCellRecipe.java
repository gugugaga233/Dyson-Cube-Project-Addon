package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.recipe;

import appeng.core.definitions.AEItems;
import com.gugugaga233.dysoncubeprojectaddon.DCPContent;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.AE2Integration;
import com.gugugaga233.dysoncubeprojectaddon.item.CompressedItem;
import java.math.BigInteger;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.NonNullList;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import com.google.gson.JsonObject;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

public final class DysonStorageCellRecipe extends CustomRecipe {
    private static final BigInteger REQUIRED_LEVEL = BigInteger.valueOf(20);

    public DysonStorageCellRecipe(ResourceLocation id, CraftingBookCategory category) {
        super(id, category);
    }

    @Override
    public boolean matches(CraftingContainer input, Level level) {
        if (input.getWidth() < 3 || input.getHeight() < 3 || RecipeGrid.ingredientCount(input) != 9) return false;
        for (int y = 0; y < 3; y++) {
            for (int x = 0; x < 3; x++) {
                ItemStack stack = input.getItem(x + y * input.getWidth());
                if (x == 1 && y == 1) {
                    if (!AEItems.CELL_COMPONENT_256K.isSameAs(stack)) return false;
                } else if (!stack.is(DCPContent.Items.COMPRESSED_GOLD_BLOCK.get())
                        || !REQUIRED_LEVEL.equals(CompressedItem.getLevel(stack))) {
                    return false;
                }
            }
        }
        return true;
    }

    @Override
    public ItemStack assemble(CraftingContainer input, RegistryAccess registries) {
        return new ItemStack(AE2Integration.DYSON_STORAGE_CELL.get());
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width >= 3 && height >= 3;
    }

    @Override
    public ItemStack getResultItem(RegistryAccess registries) {
        return new ItemStack(AE2Integration.DYSON_STORAGE_CELL.get());
    }

    @Override
    public NonNullList<Ingredient> getIngredients() {
        NonNullList<Ingredient> result = NonNullList.withSize(9, Ingredient.EMPTY);
        ItemStack gold = CompressedItem.withLevel(
                DCPContent.Items.COMPRESSED_GOLD_BLOCK.get(), REQUIRED_LEVEL);
        for (int slot = 0; slot < 9; slot++) {
            result.set(slot, slot == 4
                    ? Ingredient.of(AEItems.CELL_COMPONENT_256K)
                    : Ingredient.of(gold.copy()));
        }
        return result;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return AE2Integration.DYSON_STORAGE_CELL_RECIPE_SERIALIZER.get();
    }

    public static final class Serializer implements RecipeSerializer<DysonStorageCellRecipe> {
        @Override
        public DysonStorageCellRecipe fromJson(ResourceLocation id, JsonObject json) {
            return new DysonStorageCellRecipe(id, CraftingBookCategory.MISC);
        }

        @Override
        public DysonStorageCellRecipe fromNetwork(ResourceLocation id, FriendlyByteBuf buffer) {
            return new DysonStorageCellRecipe(id, CraftingBookCategory.MISC);
        }

        @Override
        public void toNetwork(FriendlyByteBuf buffer, DysonStorageCellRecipe recipe) {
            // All behavior is defined by this serializer's stable recipe type.
        }
    }
}
