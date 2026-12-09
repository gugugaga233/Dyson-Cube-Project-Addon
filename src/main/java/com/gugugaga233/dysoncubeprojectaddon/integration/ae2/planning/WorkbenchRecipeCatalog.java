package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning;

import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonStorageCellRules;

import appeng.api.stacks.AEItemKey;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;

/** Builds a deterministic, side-effect-free subset of loaded workbench recipes. */
public final class WorkbenchRecipeCatalog {
    private static final int MAX_ALTERNATIVE_INPUTS = 64;
    private static final AtomicLong RELOAD_REVISION = new AtomicLong();
    private static final RecipeIndexCache<Map<AEItemKey, List<Definition>>> CACHE = new RecipeIndexCache<>();

    private WorkbenchRecipeCatalog() {
    }

    public static Function<AEItemKey, List<WorkbenchRecipe<AEItemKey>>> loader(
            ServerLevel level, Map<AEItemKey, CraftingQuantity> available) {
        if (level == null) return ignored -> List.of();
        RecipeManager manager = level.getRecipeManager();
        Map<AEItemKey, List<Definition>> definitions =
                CACHE.get(manager, RELOAD_REVISION.get(), () -> build(level, manager));
        Map<AEItemKey, CraftingQuantity> inventory = Map.copyOf(available);
        return output -> {
            List<Definition> choices = definitions.get(output);
            if (choices == null || choices.isEmpty()) return List.of();
            List<WorkbenchRecipe<AEItemKey>> recipes = new ArrayList<>(choices.size());
            for (Definition definition : choices) {
                Map<AEItemKey, CraftingQuantity> inputs = RecipeIngredientAllocator.allocate(
                        definition.ingredients(), inventory);
                recipes.add(new WorkbenchRecipe<>(definition.id(), output,
                        definition.outputAmount(), inputs, true));
            }
            return List.copyOf(recipes);
        };
    }

    private static Map<AEItemKey, List<Definition>> build(
            ServerLevel level, RecipeManager manager) {
        RegistryAccess registries = level.registryAccess();
        Map<AEItemKey, List<Definition>> result = new LinkedHashMap<>();
        for (RecipeHolder<CraftingRecipe> holder : manager.getAllRecipesFor(RecipeType.CRAFTING)) {
            CraftingRecipe recipe = holder.value();
            if (!isSupportedRecipe(recipe, registries)) continue;
            ItemStack output = recipe.getResultItem(registries);
            AEItemKey outputKey = AEItemKey.of(output);
            List<List<AEItemKey>> ingredients = new ArrayList<>();
            for (var ingredient : recipe.getIngredients()) {
                if (ingredient.isEmpty()) continue;
                List<AEItemKey> choices = new ArrayList<>();
                for (ItemStack stack : ingredient.getItems()) {
                    if (stack.isEmpty() || stack.hasCraftingRemainingItem()) continue;
                    AEItemKey inputKey = AEItemKey.of(stack);
                    if (inputKey != null && !DysonStorageCellRules.hasCustomComponents(inputKey)) choices.add(inputKey);
                }
                if (choices.isEmpty() || choices.size() > MAX_ALTERNATIVE_INPUTS) {
                    ingredients.clear();
                    break;
                }
                ingredients.add(List.copyOf(choices));
            }
            if (ingredients.isEmpty()) continue;
            ResourceLocation id = holder.id();
            result.computeIfAbsent(outputKey, ignored -> new ArrayList<>()).add(new Definition(
                    id.toString(), CraftingQuantity.of(output.getCount()), List.copyOf(ingredients)));
        }
        result.replaceAll((key, recipes) -> List.copyOf(recipes));
        return Map.copyOf(result);
    }

    public static void invalidateCache() {
        RELOAD_REVISION.incrementAndGet();
        CACHE.clear();
    }

    public static boolean isSupportedRecipe(CraftingRecipe recipe, RegistryAccess registries) {
        if (!hasStaticResult(recipe, registries)) return false;
        boolean hasInput = false;
        for (var ingredient : recipe.getIngredients()) {
            if (ingredient.isEmpty()) continue;
            hasInput = true;
            int count = ingredient.getItems().length;
            if (count == 0 || count > MAX_ALTERNATIVE_INPUTS) return false;
            for (ItemStack stack : ingredient.getItems()) {
                if (!stack.isEmpty() && (stack.hasCraftingRemainingItem() || stack.isDamageableItem())) return false;
            }
        }
        return hasInput;
    }

    public static boolean hasStaticResult(CraftingRecipe recipe, RegistryAccess registries) {
        if (recipe == null || recipe.isSpecial()) return false;
        ItemStack output = recipe.getResultItem(registries);
        return !output.isEmpty() && output.getCount() > 0 && !output.isDamageableItem()
                && !DysonStorageCellRules.hasCustomComponents(AEItemKey.of(output));
    }

    private record Definition(String id, CraftingQuantity outputAmount,
                              List<List<AEItemKey>> ingredients) {
    }

    static final class RecipeIndexCache<T> {
        private Object source;
        private long revision = Long.MIN_VALUE;
        private T snapshot;

        synchronized T get(Object source, long revision, Supplier<T> builder) {
            if (snapshot != null && this.source == source && this.revision == revision) return snapshot;
            T rebuilt = java.util.Objects.requireNonNull(builder.get(), "snapshot");
            this.source = source;
            this.revision = revision;
            snapshot = rebuilt;
            return rebuilt;
        }

        synchronized void clear() {
            source = null;
            revision = Long.MIN_VALUE;
            snapshot = null;
        }
    }
}
