package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.ids.AEComponents;
import appeng.api.stacks.AEKeyType;
import appeng.api.stacks.AEKeyTypes;
import appeng.api.stacks.AEKeyTypesInternal;
import com.mojang.serialization.Lifecycle;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.crafting.BlastingRecipe;
import net.minecraft.world.item.crafting.CookingBookCategory;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapedRecipePattern;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.registries.GameData;

final class DysonDedicatedPatternTestSupport {
    private static final ResourceLocation PATTERN_ID = ResourceLocation.fromNamespaceAndPath(
            "dysoncubeproject_addon", "dedicated_pattern_codec_test");

    private DysonDedicatedPatternTestSupport() {
    }

    static synchronized void bindDedicatedPatternItem() {
        if (BuiltInRegistries.ITEM.getOptional(PATTERN_ID).isPresent()) return;
        GameData.unfreezeData();
        try {
            Registry.register(BuiltInRegistries.ITEM, PATTERN_ID,
                    new DysonPatternItem(new Item.Properties()));
        } finally {
            BuiltInRegistries.REGISTRY.stream().filter(MappedRegistry.class::isInstance)
                    .map(registry -> (MappedRegistry<?>) registry).forEach(MappedRegistry::freeze);
        }
    }

    static Item dedicatedPatternItem() {
        return BuiltInRegistries.ITEM.getOptional(PATTERN_ID).orElseThrow();
    }

    static synchronized void bindBlankPatternItem() {
        var id = appeng.core.definitions.AEItems.BLANK_PATTERN.id();
        if (BuiltInRegistries.ITEM.getOptional(id).isPresent()) return;
        GameData.unfreezeData();
        try {
            Registry.register(BuiltInRegistries.ITEM, id, new Item(new Item.Properties()));
        } finally {
            BuiltInRegistries.REGISTRY.stream().filter(MappedRegistry.class::isInstance)
                    .map(registry -> (MappedRegistry<?>) registry).forEach(MappedRegistry::freeze);
        }
    }

    static synchronized void bindPersistenceComponents() {
        initializeKeyTypes();
        GameData.unfreezeData();
        try {
            bindComponent("encoded_crafting_pattern", AEComponents.ENCODED_CRAFTING_PATTERN);
            bindComponent("encoded_processing_pattern", AEComponents.ENCODED_PROCESSING_PATTERN);
        } finally {
            BuiltInRegistries.REGISTRY.stream().filter(MappedRegistry.class::isInstance)
                    .map(registry -> (MappedRegistry<?>) registry).forEach(MappedRegistry::freeze);
        }
    }

    private static void bindComponent(String path, DataComponentType<?> component) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("ae2", path);
        var existing = BuiltInRegistries.DATA_COMPONENT_TYPE.getOptional(id);
        if (existing.isEmpty()) {
            Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, id, component);
        } else if (existing.get() != component) {
            throw new IllegalStateException("Fixture component disagrees with AE2: " + id);
        }
    }

    private static void initializeKeyTypes() {
        try {
            AEKeyTypes.getAll();
        } catch (IllegalStateException notInitialized) {
            var registry = new MappedRegistry<AEKeyType>(AEKeyType.REGISTRY_KEY, Lifecycle.stable());
            AEKeyTypesInternal.setRegistry(registry);
            Registry.register(registry, AEKeyType.items().getId(), AEKeyType.items());
            Registry.register(registry, AEKeyType.fluids().getId(), AEKeyType.fluids());
            registry.freeze();
        }
    }

    static void bind(ItemStack stack, String kind, ResourceLocation recipeId) {
        CompoundTag binding = new CompoundTag();
        binding.putInt("version", 1);
        binding.putString("kind", kind);
        binding.putString("recipe", recipeId.toString());
        CompoundTag data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        data.put("DysonDedicatedPattern", binding);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
    }

    static RecipeHolder<CraftingRecipe> crafting(String path, Item input, Item output) {
        return new RecipeHolder<>(recipeId(path), new ShapedRecipe("",
                CraftingBookCategory.MISC,
                ShapedRecipePattern.of(Map.of('I', Ingredient.of(input)), "I"),
                new ItemStack(output)));
    }

    static RecipeHolder<SmeltingRecipe> smelting(String path, Item input, Item output) {
        return new RecipeHolder<>(recipeId(path), new SmeltingRecipe("",
                CookingBookCategory.MISC, Ingredient.of(input), new ItemStack(output), 0.7F, 200));
    }

    static RecipeHolder<BlastingRecipe> blasting(String path, Item input, Item output) {
        return new RecipeHolder<>(recipeId(path), new BlastingRecipe("",
                CookingBookCategory.MISC, Ingredient.of(input), new ItemStack(output), 0.7F, 100));
    }

    static ResourceLocation recipeId(String path) {
        return ResourceLocation.fromNamespaceAndPath("dyson_dedicated_pattern_test", path);
    }

    static void replaceManager(DysonWorkbenchPatternTestSupport.RecipeLevel level,
                               RecipeManager manager) throws ReflectiveOperationException {
        var field = level.getClass().getDeclaredField("recipes");
        field.setAccessible(true);
        field.set(level, manager);
    }

    static final class CountingRecipeManager extends RecipeManager {
        int byKeyCalls;
        int enumerationCalls;

        CountingRecipeManager() {
            super(RegistryAccess.EMPTY);
        }

        @Override
        public Optional<RecipeHolder<?>> byKey(ResourceLocation id) {
            byKeyCalls++;
            return super.byKey(id);
        }

        @Override
        public <Input extends RecipeInput, RecipeValue extends Recipe<Input>>
                Optional<RecipeHolder<RecipeValue>> getRecipeFor(
                        RecipeType<RecipeValue> type, Input input, Level level) {
            enumerationCalls++;
            return super.getRecipeFor(type, input, level);
        }

        @Override
        public <Input extends RecipeInput, RecipeValue extends Recipe<Input>>
                Optional<RecipeHolder<RecipeValue>> getRecipeFor(RecipeType<RecipeValue> type,
                        Input input, Level level, ResourceLocation lastRecipe) {
            enumerationCalls++;
            return super.getRecipeFor(type, input, level, lastRecipe);
        }

        @Override
        public <Input extends RecipeInput, RecipeValue extends Recipe<Input>>
                Optional<RecipeHolder<RecipeValue>> getRecipeFor(RecipeType<RecipeValue> type,
                        Input input, Level level, RecipeHolder<RecipeValue> lastRecipe) {
            enumerationCalls++;
            return super.getRecipeFor(type, input, level, lastRecipe);
        }

        @Override
        public <Input extends RecipeInput, RecipeValue extends Recipe<Input>>
                List<RecipeHolder<RecipeValue>> getAllRecipesFor(RecipeType<RecipeValue> type) {
            enumerationCalls++;
            return super.getAllRecipesFor(type);
        }

        @Override
        public <Input extends RecipeInput, RecipeValue extends Recipe<Input>>
                List<RecipeHolder<RecipeValue>> getRecipesFor(
                        RecipeType<RecipeValue> type, Input input, Level level) {
            enumerationCalls++;
            return super.getRecipesFor(type, input, level);
        }

        @Override
        public Collection<RecipeHolder<?>> getRecipes() {
            enumerationCalls++;
            return super.getRecipes();
        }

        @Override
        public Collection<RecipeHolder<?>> getOrderedRecipes() {
            enumerationCalls++;
            return super.getOrderedRecipes();
        }

        @Override
        public Stream<ResourceLocation> getRecipeIds() {
            enumerationCalls++;
            return super.getRecipeIds();
        }
    }
}
