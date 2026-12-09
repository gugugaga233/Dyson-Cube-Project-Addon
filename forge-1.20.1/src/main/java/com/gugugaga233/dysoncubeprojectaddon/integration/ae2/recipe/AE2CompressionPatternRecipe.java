package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.recipe;

import appeng.core.definitions.AEItems;
import com.gugugaga233.dysoncubeprojectaddon.DCPAttachments;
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

public final class AE2CompressionPatternRecipe extends CustomRecipe {
    public AE2CompressionPatternRecipe(ResourceLocation id, CraftingBookCategory category) {
        super(id, category);
    }

    @Override
    public boolean matches(CraftingContainer input, Level level) {
        if (RecipeGrid.ingredientCount(input) != 2) {
            return false;
        }

        boolean blankPattern = false;
        boolean compressedItem = false;
        for (ItemStack stack : RecipeGrid.items(input)) {
            if (stack.isEmpty()) {
                continue;
            }
            if (AEItems.BLANK_PATTERN.isSameAs(stack) && !blankPattern) {
                blankPattern = true;
            } else if (stack.getItem() instanceof CompressedItem && !compressedItem) {
                compressedItem = true;
            } else {
                return false;
            }
        }
        return blankPattern && compressedItem;
    }

    @Override
    public ItemStack assemble(CraftingContainer input, RegistryAccess registries) {
        for (ItemStack stack : RecipeGrid.items(input)) {
            if (stack.getItem() instanceof CompressedItem) {
                return createPattern(stack);
            }
        }
        return ItemStack.EMPTY;
    }

    @Override
    public NonNullList<Ingredient> getIngredients() {
        ItemStack example = CompressedItem.withLevel(DCPContent.Items.COMPRESSED_SAIL.get(), BigInteger.ONE);
        NonNullList<Ingredient> ingredients = NonNullList.create();
        ingredients.add(Ingredient.of(AEItems.BLANK_PATTERN.stack()));
        ingredients.add(Ingredient.of(example));
        return ingredients;
    }

    @Override
    public ItemStack getResultItem(RegistryAccess registries) {
        return createPattern(CompressedItem.withLevel(DCPContent.Items.COMPRESSED_SAIL.get(), BigInteger.ONE));
    }

    @Override
    public NonNullList<ItemStack> getRemainingItems(CraftingContainer input) {
        NonNullList<ItemStack> remaining = NonNullList.withSize(input.getContainerSize(), ItemStack.EMPTY);
        for (int slot = 0; slot < input.getContainerSize(); slot++) {
            ItemStack stack = input.getItem(slot);
            if (stack.getItem() instanceof CompressedItem) {
                remaining.set(slot, stack.copyWithCount(1));
            }
        }
        return remaining;
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 2;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return AE2Integration.PATTERN_RECIPE_SERIALIZER.get();
    }

    private static ItemStack createPattern(ItemStack target) {
        ItemStack pattern = new ItemStack(AE2Integration.COMPRESSION_PATTERN.get());
        DCPAttachments.AE2_COMPRESSION_TARGET.set(pattern, target.copyWithCount(1));
        return pattern;
    }

    public static final class Serializer implements RecipeSerializer<AE2CompressionPatternRecipe> {
        @Override
        public AE2CompressionPatternRecipe fromJson(ResourceLocation id, JsonObject json) {
            return new AE2CompressionPatternRecipe(id, CraftingBookCategory.MISC);
        }

        @Override
        public AE2CompressionPatternRecipe fromNetwork(ResourceLocation id, FriendlyByteBuf buffer) {
            return new AE2CompressionPatternRecipe(id, CraftingBookCategory.MISC);
        }

        @Override
        public void toNetwork(FriendlyByteBuf buffer, AE2CompressionPatternRecipe recipe) {
            // All behavior is defined by this serializer's stable recipe type.
        }
    }
}

