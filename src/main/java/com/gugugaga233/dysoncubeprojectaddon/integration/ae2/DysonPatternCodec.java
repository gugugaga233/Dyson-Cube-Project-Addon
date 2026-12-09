package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.crafting.IPatternDetails;
import appeng.api.ids.AEComponents;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.crafting.pattern.AECraftingPattern;
import appeng.crafting.pattern.AEProcessingPattern;
import appeng.crafting.pattern.EncodedCraftingPattern;
import appeng.core.definitions.AEItems;
import java.lang.ref.WeakReference;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.BlastingRecipe;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraft.world.level.Level;

public final class DysonPatternCodec {
    private static final String BINDING = "DysonDedicatedPattern";
    private static final int CACHE_LIMIT = 1024;
    private static final Map<AEItemKey, Cached> CACHE = new LinkedHashMap<>(16, 0.75F, true);

    private DysonPatternCodec() {
    }

    public static boolean isDedicated(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.getItem() instanceof DysonPatternItem;
    }

    public static Binding binding(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        var tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        if (!tag.contains(BINDING, net.minecraft.nbt.Tag.TAG_COMPOUND)) return null;
        var binding = tag.getCompound(BINDING);
        if (binding.getInt("version") != 1) return null;
        String savedId = binding.getString("recipe");
        ResourceLocation recipeId = savedId.isBlank() ? null : ResourceLocation.tryParse(savedId);
        String kind = binding.getString("kind");
        return recipeId != null && !recipeId.getPath().isBlank() && (kind.equals("crafting")
                || kind.equals("smelting") || kind.equals("blasting"))
                ? new Binding(kind, recipeId) : null;
    }

    public static boolean hasBinding(AEItemKey definition) {
        return definition != null && definition.toStack().getOrDefault(
                DataComponents.CUSTOM_DATA, CustomData.EMPTY).contains(BINDING);
    }

    public static boolean bindingMatches(AEItemKey definition, ResourceLocation recipeId, String kind) {
        if (!hasBinding(definition)) return true;
        Binding binding = binding(definition.toStack());
        return binding != null && binding.recipeId().equals(recipeId) && binding.kind().equals(kind);
    }

    public static synchronized IPatternDetails decode(ItemStack stack, Level level) {
        if (!isDedicated(stack) || level == null) return null;
        Binding binding = binding(stack);
        if (binding == null) return null;
        var holder = level.getRecipeManager().byKey(binding.recipeId()).orElse(null);
        if (holder == null) return null;
        ItemStack definition = snapshotDefinition(stack);
        if (definition.isEmpty()) return null;
        AEItemKey key = AEItemKey.of(definition);
        Cached cached = CACHE.get(key);
        if (cached != null && cached.level().get() == level
                && cached.manager().get() == level.getRecipeManager()
                && cached.recipe() == holder.value()) {
            IPatternDetails details = cached.details().get();
            if (details != null) return details;
        }
        IPatternDetails details;
        try {
            ItemStack backend = backend(snapshotDefinition(definition), binding);
            if (binding.kind().equals("crafting")) {
                var payload = definition.get(AEComponents.ENCODED_CRAFTING_PATTERN);
                if (payload == null || !payload.recipeId().equals(binding.recipeId())
                        || definition.has(AEComponents.ENCODED_PROCESSING_PATTERN)
                        || !(holder.value() instanceof CraftingRecipe recipe)) return null;
                var input = CraftingInput.ofPositioned(3, 3, payload.inputs()).input();
                if (!recipe.matches(input, level) || !ItemStack.matches(payload.result(),
                        recipe.assemble(input, level.registryAccess()))) return null;
                details = new AECraftingPattern(AEItemKey.of(backend), level);
            } else {
                if (definition.has(AEComponents.ENCODED_CRAFTING_PATTERN)
                        || !definition.has(AEComponents.ENCODED_PROCESSING_PATTERN)
                        || !(level instanceof ServerLevel serverLevel)) return null;
                details = new AEProcessingPattern(AEItemKey.of(backend));
                var verified = CookingProcessingPatternAdmission.verify(
                        details, serverLevel, binding.recipeId());
                if (verified == null || !binding.kind().equals(
                        verified.kind() == CookingProcessingPatternAdmission.RecipeKind.SMELTING
                                ? "smelting" : "blasting")) return null;
            }
        } catch (IllegalArgumentException | IllegalStateException invalid) {
            return null;
        }
        if (cacheable(holder.value())) {
            CACHE.put(key, new Cached(new WeakReference<>(level),
                    new WeakReference<>(level.getRecipeManager()), holder.value(),
                    new WeakReference<>(details)));
            while (CACHE.size() > CACHE_LIMIT) CACHE.remove(CACHE.keySet().iterator().next());
        }
        return details;
    }

    public static ItemStack encodeCrafting(Level level, RecipeHolder<CraftingRecipe> recipe,
                                           ItemStack[] inputs, boolean substitute,
                                           boolean substituteFluids, Item item) {
        if (level == null || recipe == null || inputs == null || inputs.length != 9
                || !(item instanceof DysonPatternItem)
                || level.getRecipeManager().byKey(recipe.id())
                .map(current -> current.value() != recipe.value()).orElse(true)) return ItemStack.EMPTY;
        var grid = Arrays.stream(inputs).map(stack -> stack == null ? ItemStack.EMPTY
                : stack.copyWithCount(stack.isEmpty() ? 0 : 1)).toList();
        var input = CraftingInput.ofPositioned(3, 3, grid).input();
        if (!recipe.value().matches(input, level)) return ItemStack.EMPTY;
        ItemStack output = recipe.value().assemble(input, level.registryAccess());
        if (output.isEmpty()) return ItemStack.EMPTY;
        ItemStack pattern = new ItemStack(item);
        AECraftingPattern.encode(pattern, recipe, grid.toArray(ItemStack[]::new),
                output, substitute, substituteFluids);
        bind(pattern, new Binding("crafting", recipe.id()));
        return decode(pattern, level) == null ? ItemStack.EMPTY : pattern;
    }

    public static ItemStack encodeCooking(ServerLevel level, RecipeHolder<?> recipe,
                                          ItemStack input, Item item) {
        if (level == null || recipe == null || input == null || input.isEmpty()
                || !(item instanceof DysonPatternItem)
                || level.getRecipeManager().byKey(recipe.id())
                .map(current -> current.value() != recipe.value()).orElse(true)) return ItemStack.EMPTY;
        String kind;
        if (recipe.value().getClass() == SmeltingRecipe.class) kind = "smelting";
        else if (recipe.value().getClass() == BlastingRecipe.class) kind = "blasting";
        else return ItemStack.EMPTY;
        AbstractCookingRecipe cooking = (AbstractCookingRecipe) recipe.value();
        var recipeInput = new SingleRecipeInput(input.copyWithCount(1));
        if (!cooking.matches(recipeInput, level)) return ItemStack.EMPTY;
        ItemStack result = cooking.assemble(recipeInput, level.registryAccess());
        if (result.isEmpty()) return ItemStack.EMPTY;
        ItemStack pattern = new ItemStack(item);
        AEProcessingPattern.encode(pattern, List.of(GenericStack.fromItemStack(input.copyWithCount(1))),
                List.of(GenericStack.fromItemStack(result)));
        bind(pattern, new Binding(kind, recipe.id()));
        return decode(pattern, level) == null ? ItemStack.EMPTY : pattern;
    }

    private static void bind(ItemStack pattern, Binding binding) {
        CompoundTag value = new CompoundTag();
        value.putInt("version", 1);
        value.putString("kind", binding.kind());
        value.putString("recipe", binding.recipeId().toString());
        CompoundTag data = new CompoundTag();
        data.put(BINDING, value);
        pattern.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
    }

    private static ItemStack snapshotDefinition(ItemStack stack) {
        var crafting = stack.get(AEComponents.ENCODED_CRAFTING_PATTERN);
        ItemStack snapshot = stack.copy();
        if (crafting == null) return snapshot;
        if (crafting.inputs() == null || crafting.inputs().size() != 9 || crafting.result() == null
                || crafting.inputs().stream().anyMatch(input -> input == null
                || !input.isEmpty() && input.getCount() != 1)) return ItemStack.EMPTY;
        snapshot.set(AEComponents.ENCODED_CRAFTING_PATTERN, new EncodedCraftingPattern(
                crafting.inputs().stream().map(ItemStack::copy).toList(), crafting.result().copy(),
                crafting.recipeId(), crafting.canSubstitute(), crafting.canSubstituteFluids()));
        return snapshot;
    }

    private static ItemStack backend(ItemStack pattern, Binding binding) {
        ItemStack backend = binding.kind().equals("crafting")
                ? AEItems.CRAFTING_PATTERN.stack() : AEItems.PROCESSING_PATTERN.stack();
        backend.applyComponents(pattern.getComponentsPatch());
        return backend;
    }

    public static ItemStack displayOutput(ItemStack pattern) {
        if (!isDedicated(pattern)) return ItemStack.EMPTY;
        var crafting = pattern.get(AEComponents.ENCODED_CRAFTING_PATTERN);
        if (crafting != null) return crafting.result().copy();
        var processing = pattern.get(AEComponents.ENCODED_PROCESSING_PATTERN);
        if (processing != null) {
            for (var output : processing.sparseOutputs()) {
                if (output != null && output.what() instanceof AEItemKey item
                        && output.amount() > 0 && output.amount() <= Integer.MAX_VALUE) {
                    return item.toStack((int) output.amount());
                }
            }
        }
        return ItemStack.EMPTY;
    }

    private static boolean cacheable(Object recipe) {
        if (recipe instanceof CraftingRecipe crafting
                && crafting.getIngredients().stream().anyMatch(net.minecraft.world.item.crafting.Ingredient::isCustom)) {
            return false;
        }
        return recipe.getClass() == net.minecraft.world.item.crafting.ShapedRecipe.class
                || recipe.getClass() == net.minecraft.world.item.crafting.ShapelessRecipe.class
                || recipe.getClass() == com.gugugaga233.dysoncubeprojectaddon.recipe.CompressionRecipe.class
                || recipe.getClass() == SmeltingRecipe.class || recipe.getClass() == BlastingRecipe.class;
    }

    public static synchronized void invalidateCaches() {
        CACHE.clear();
    }

    static synchronized int cacheSize() {
        return CACHE.size();
    }

    public record Binding(String kind, ResourceLocation recipeId) {
    }

    private record Cached(WeakReference<Level> level, WeakReference<RecipeManager> manager,
                          Object recipe, WeakReference<IPatternDetails> details) {
    }
}
