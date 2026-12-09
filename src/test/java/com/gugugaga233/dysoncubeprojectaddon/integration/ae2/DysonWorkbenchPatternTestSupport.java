package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.crafting.IPatternDetails;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.stacks.AEItemKey;
import appeng.crafting.pattern.AEProcessingPattern;
import appeng.core.definitions.AEItems;
import appeng.crafting.pattern.AECraftingPattern;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapedRecipePattern;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.registries.GameData;

final class DysonWorkbenchPatternTestSupport {
    private DysonWorkbenchPatternTestSupport() {
    }

    static RecipeLevel level() throws ReflectiveOperationException {
        bindCraftingPatternItem();
        DysonCpuSessionTestSupport.bindMissingContentItem();
        Class<?> unsafeType = Class.forName("sun.misc.Unsafe");
        Field singleton = unsafeType.getDeclaredField("theUnsafe");
        singleton.setAccessible(true);
        RecipeLevel level = (RecipeLevel) unsafeType.getMethod("allocateInstance", Class.class)
                .invoke(singleton.get(null), RecipeLevel.class);
        level.recipes = new RecipeManager(RegistryAccess.EMPTY);
        level.loaded = new ArrayList<>();
        return level;
    }

    static synchronized void bindCraftingPatternItem() {
        var definition = AEItems.CRAFTING_PATTERN;
        if (BuiltInRegistries.ITEM.getOptional(definition.id()).isEmpty()) {
            GameData.unfreezeData();
            try {
                Registry.register(BuiltInRegistries.ITEM, definition.id(),
                        PatternDetailsHelper.encodedPatternItemBuilder(AECraftingPattern::new).build());
            } finally {
                BuiltInRegistries.REGISTRY.stream().filter(MappedRegistry.class::isInstance)
                        .map(registry -> (MappedRegistry<?>) registry).forEach(MappedRegistry::freeze);
            }
        }
        definition.asItem();
    }

    static synchronized void bindProcessingPatternItem() {
        var definition = AEItems.PROCESSING_PATTERN;
        if (BuiltInRegistries.ITEM.getOptional(definition.id()).isEmpty()) {
            GameData.unfreezeData();
            try {
                Registry.register(BuiltInRegistries.ITEM, definition.id(),
                        PatternDetailsHelper.encodedPatternItemBuilder(AEProcessingPattern::new).build());
            } finally {
                BuiltInRegistries.REGISTRY.stream().filter(MappedRegistry.class::isInstance)
                        .map(registry -> (MappedRegistry<?>) registry).forEach(MappedRegistry::freeze);
            }
        }
        definition.asItem();
    }

    static RecipeHolder<CraftingRecipe> shaped(String id, ItemStack output,
                                               Map<Character, Ingredient> ingredients, String... rows) {
        return new RecipeHolder<>(ResourceLocation.fromNamespaceAndPath("dyson_workbench_test", id),
                new ShapedRecipe("", CraftingBookCategory.MISC,
                        ShapedRecipePattern.of(ingredients, rows), output));
    }

    static ItemStack[] grid(ItemStack... inputs) {
        ItemStack[] result = new ItemStack[9];
        Arrays.fill(result, ItemStack.EMPTY);
        for (int index = 0; index < inputs.length; index++) result[index] = inputs[index];
        return result;
    }

    static IPatternDetails encode(RecipeLevel level, RecipeHolder<CraftingRecipe> recipe,
                                   boolean substitutes, ItemStack[] grid) {
        level.add(recipe);
        ItemStack output = recipe.value().assemble(
                CraftingInput.ofPositioned(3, 3, Arrays.asList(grid)).input(), level.registryAccess());
        ItemStack encoded = PatternDetailsHelper.encodeCraftingPattern(recipe, grid, output, substitutes, false);
        IPatternDetails decoded = PatternDetailsHelper.decodePattern(encoded, level);
        if (!(decoded instanceof AECraftingPattern) || !AEItemKey.of(encoded).equals(decoded.getDefinition())) {
            try {
                new AECraftingPattern(AEItemKey.of(encoded), level);
            } catch (RuntimeException exception) {
                throw new AssertionError("AE2 rejected the encoded crafting pattern directly", exception);
            }
            throw new AssertionError("AE2 did not decode its encoded crafting pattern");
        }
        return decoded;
    }

    static final class RecipeLevel extends ServerLevel {
        private RecipeManager recipes;
        private List<RecipeHolder<?>> loaded;

        private RecipeLevel() {
            super(null, null, null, null, Level.OVERWORLD, null, null, false, 0, List.of(), false, null);
            throw new AssertionError("recipe fixture must not start a game world");
        }

        void add(RecipeHolder<?> recipe) {
            loaded.removeIf(existing -> existing.id().equals(recipe.id()));
            loaded.add(recipe);
            recipes.replaceRecipes(loaded);
        }

        void remove(ResourceLocation recipeId) {
            loaded.removeIf(existing -> existing.id().equals(recipeId));
            recipes.replaceRecipes(loaded);
        }

        @Override
        public RecipeManager getRecipeManager() {
            return recipes;
        }

        @Override
        public RegistryAccess registryAccess() {
            return RegistryAccess.EMPTY;
        }
    }
}
