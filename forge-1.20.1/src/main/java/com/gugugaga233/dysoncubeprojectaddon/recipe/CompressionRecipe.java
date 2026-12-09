package com.gugugaga233.dysoncubeprojectaddon.recipe;

import com.gugugaga233.dysoncubeprojectaddon.item.CompressedItem;
import java.math.BigInteger;
import java.util.Optional;
import net.minecraft.core.NonNullList;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

public final class CompressionRecipe extends CustomRecipe {
    private static final int INPUT_COUNT = 9;

    private final Item item;
    private final Item baseItem;
    private final boolean baseOnly;

    private final ResourceLocation id;

    public CompressionRecipe(ResourceLocation id, CraftingBookCategory category, Item item) {
        this(id, category, item, Optional.empty(), false);
    }

    /** Compatibility constructor used by data-generation/tests from the 1.21 source tree. */
    public CompressionRecipe(CraftingBookCategory category, Item item) {
        this(new ResourceLocation("dysoncubeproject", "compression"), category, item,
                Optional.empty(), false);
    }

    /** Compatibility constructor used by data-generation/tests from the 1.21 source tree. */
    public CompressionRecipe(CraftingBookCategory category, Item item, Optional<Item> baseItem,
                              boolean baseOnly) {
        this(new ResourceLocation("dysoncubeproject", "compression"), category, item,
                baseItem, baseOnly);
    }

    public CompressionRecipe(ResourceLocation id, CraftingBookCategory category, Item item, Optional<Item> baseItem,
                             boolean baseOnly) {
        super(id, category);
        this.id = id;
        this.item = item;
        this.baseItem = baseItem == null ? null : baseItem.orElse(null);
        this.baseOnly = baseOnly;
    }

    public Item item() {
        return item;
    }

    public Item baseItem() {
        return baseItem;
    }

    public boolean baseOnly() {
        return baseOnly;
    }

    @Override
    public boolean matches(CraftingContainer input, Level level) {
        if (input.getContainerSize() != INPUT_COUNT || !(item instanceof CompressedItem)) {
            return false;
        }

        if (baseOnly) {
            if (baseItem == null) {
                return false;
            }
            for (int index = 0; index < input.getContainerSize(); index++) {
                ItemStack stack = input.getItem(index);
                if (stack.isEmpty() || !stack.is(baseItem)) {
                    return false;
                }
            }
            return true;
        }

        BigInteger compressionLevel = null;
        for (int index = 0; index < input.getContainerSize(); index++) {
            ItemStack stack = input.getItem(index);
            if (stack.isEmpty()) {
                continue;
            }
            if (!stack.is(item)) {
                return false;
            }
            BigInteger stackLevel = CompressedItem.getLevel(stack);
            if (compressionLevel == null) {
                compressionLevel = stackLevel;
            } else if (!compressionLevel.equals(stackLevel)) {
                return false;
            }
        }
        return compressionLevel != null;
    }

    @Override
    public ItemStack assemble(CraftingContainer input, RegistryAccess registries) {
        if (baseOnly) {
            return CompressedItem.withLevel(item, BigInteger.ONE);
        }

        for (int index = 0; index < input.getContainerSize(); index++) {
            ItemStack stack = input.getItem(index);
            if (!stack.isEmpty()) {
                ItemStack result = stack.copy();
                result.setCount(1);
                com.gugugaga233.dysoncubeprojectaddon.DCPAttachments.COMPRESSION_LEVEL.set(
                        result, CompressedItem.getLevel(stack).add(BigInteger.ONE));
                return result;
            }
        }
        return ItemStack.EMPTY;
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width * height >= INPUT_COUNT;
    }

    @Override
    public ItemStack getResultItem(RegistryAccess registries) {
        return CompressedItem.withLevel(item, baseOnly ? BigInteger.ONE : BigInteger.TWO);
    }

    @Override
    public NonNullList<Ingredient> getIngredients() {
        // Defensive: a malformed datapack recipe could set base_only without base_item, in which
        // case a raw `new ItemStack(baseItem)` would throw for any third-party caller.
        if (baseOnly && baseItem == null) {
            return NonNullList.withSize(INPUT_COUNT, Ingredient.EMPTY);
        }
        ItemStack example = baseOnly
                ? new ItemStack(baseItem)
                : CompressedItem.withLevel(item, BigInteger.ONE);
        NonNullList<Ingredient> ingredients = NonNullList.withSize(INPUT_COUNT, Ingredient.EMPTY);
        for (int index = 0; index < INPUT_COUNT; index++) {
            ingredients.set(index, Ingredient.of(example.copy()));
        }
        return ingredients;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return ModRecipeSerializers.COMPRESSION_RECIPE.get();
    }

    @Override
    public ResourceLocation getId() {
        return id;
    }
}
