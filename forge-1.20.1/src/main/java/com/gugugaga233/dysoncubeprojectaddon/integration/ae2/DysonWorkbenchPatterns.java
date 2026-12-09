package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.api.networking.IGrid;
import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.crafting.pattern.AECraftingPattern;
import appeng.crafting.pattern.CraftingPatternItem;
import appeng.helpers.patternprovider.PatternContainer;
import appeng.me.service.CraftingService;
import appeng.menu.AutoCraftingMenu;
import com.gugugaga233.dysoncubeprojectaddon.DCPAttachments;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.WorkbenchRecipe;
import com.gugugaga233.dysoncubeprojectaddon.item.CompressedItem;
import com.gugugaga233.dysoncubeprojectaddon.recipe.CompressionRecipe;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.level.Level;

final class DysonWorkbenchPatterns {
    private static final int GRID_SIZE = 9;
    private static final CraftingQuantity COMPRESSION_INPUT_COUNT = CraftingQuantity.of(GRID_SIZE);
    private DysonWorkbenchPatterns() {
    }

    static Loader loader(Level level, IGrid grid) {
        var providers = grid.getActiveMachines(DysonPatternProviderBlockEntity.class).stream()
                .filter(provider -> provider.isOnlineOn(grid))
                .map(DysonPatternProviderBlockEntity::patternIndex).toList();
        return new Loader(providers, id -> level.getRecipeManager().byKey(id).orElse(null),
                level.registryAccess(), level, grid);
    }

    static final class Loader implements Function<AEItemKey, List<WorkbenchRecipe<AEItemKey>>> {
        private final List<DysonWorkbenchPatternIndex> providers;
        private final Function<ResourceLocation, ?> recipes;
        private final RegistryAccess registries;
        private final Level level;
        private final IGrid grid;
        private final CraftingService craftingService;
        private Map<ICraftingProvider, PatternContainer> activeProviders;
        private Map<AEItemKey, List<ConvertedPattern>> convertedPatterns;

        Loader(List<DysonWorkbenchPatternIndex> providers, Function<ResourceLocation, ?> recipes,
               RegistryAccess registries, Level level) {
            this(providers, recipes, registries, level, null);
        }

        Loader(List<DysonWorkbenchPatternIndex> providers, Function<ResourceLocation, ?> recipes,
               RegistryAccess registries, Level level, IGrid grid) {
            this.providers = List.copyOf(providers);
            this.recipes = recipes;
            this.registries = registries;
            this.level = level;
            this.grid = grid;
            this.craftingService = grid != null && grid.getCraftingService() instanceof CraftingService service
                    ? service : null;
        }

        Set<AEItemKey> indexedPatterns(Predicate<AEItemKey> filter) {
            var candidates = new LinkedHashSet<AEItemKey>();
            for (var provider : providers) {
                for (var key : provider.keys()) {
                    if (filter.test(key)) candidates.add(key);
                }
            }
            if (craftingService != null) {
                for (var key : craftingService.getCraftables(key -> key instanceof AEItemKey item
                        && BatchItemIdentity.supported(item) && filter.test(item) && !candidates.contains(item))) {
                    if (key instanceof AEItemKey item && !apply(item).isEmpty()) candidates.add(item);
                }
            }
            return candidates;
        }

        @Override
        public List<WorkbenchRecipe<AEItemKey>> apply(AEItemKey key) {
            var dedicated = providers.stream().flatMap(provider -> provider.recipes(key, recipes,
                            tag -> verify(tag, recipes, registries, level)))
                    .filter(recipe -> recipe != null && recipe.output().equals(key)).distinct().toList();
            if (craftingService == null || !dedicated.isEmpty()) return dedicated;
            var result = new LinkedHashSet<WorkbenchRecipe<AEItemKey>>();
            boolean hasConvertedCandidate = false;
            for (var pattern : craftingService.getCraftingFor(key)) {
                if (!isPublishedByActiveProvider(pattern)) continue;
                WorkbenchRecipe<AEItemKey> recipe = null;
                if (pattern instanceof AECraftingPattern crafting && crafting.getOutputs().length == 1) {
                    var tag = crafting.getDefinition().getTag();
                    ResourceLocation binding = tag == null || !tag.contains("recipe", Tag.TAG_STRING) ? null
                            : ResourceLocation.tryParse(tag.getString("recipe"));
                    recipe = verifyPublishedCrafting(binding, crafting.getSparseInputs(), crafting.getPrimaryOutput(),
                            key, recipes, registries, level);
                } else if (pattern instanceof CompressionPatternDetails && level != null) {
                    recipe = verifyPublishedCompression(pattern, key, level, frame ->
                            level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, frame, level).orElse(null));
                } else if (canBeConverted(pattern)) {
                    hasConvertedCandidate = true;
                }
                if (recipe != null) result.add(recipe);
            }
            if (hasConvertedCandidate) {
                for (var candidate : convertedPatterns().getOrDefault(key, List.of())) {
                    var recipe = verifyOriginal(candidate.original(), key, recipes, registries, level);
                    if (recipe != null && candidate.publications().stream()
                            .anyMatch(publication -> matchesConvertedPublication(publication, recipe))) {
                        result.add(recipe);
                    }
                }
            }
            return List.copyOf(result);
        }

        AEItemKey compressionBase(AEItemKey key, Map<AEItemKey, CraftingQuantity> stocks) {
            return DysonWorkbenchPatternIndex.baseOf(providers, key, stocks, recipes);
        }

        private Map<ICraftingProvider, PatternContainer> activeProviders() {
            if (activeProviders != null) return activeProviders;
            activeProviders = new IdentityHashMap<>();
            for (var node : grid.getNodes()) {
                var provider = node.getService(ICraftingProvider.class);
                if (provider == null || !node.isActive() || node.getGrid() != grid) continue;
                var owner = node.getOwner();
                var container = owner instanceof PatternContainer host && host.getGrid() == grid ? host
                        : provider instanceof PatternContainer service && service.getGrid() == grid ? service : null;
                if (container != null) activeProviders.put(provider, container);
                else activeProviders.putIfAbsent(provider, null);
            }
            return activeProviders;
        }

        private boolean isPublishedByActiveProvider(IPatternDetails pattern) {
            var providers = activeProviders();
            for (var provider : craftingService.getProviders(pattern)) {
                if (providers.containsKey(provider)) return true;
            }
            return false;
        }

        private Map<AEItemKey, List<ConvertedPattern>> convertedPatterns() {
            if (convertedPatterns != null) return convertedPatterns;
            convertedPatterns = new HashMap<>();
            for (var entry : activeProviders().entrySet()) {
                var container = entry.getValue();
                if (container == null || container instanceof DysonPatternProviderBlockEntity) continue;
                var provider = entry.getKey();
                var originals = new HashMap<AEItemKey, List<CompoundTag>>();
                for (var stack : container.getTerminalPatternInventory()) {
                    if (!(stack.getItem() instanceof CraftingPatternItem)) continue;
                    var tag = stack.getTag();
                    if (tag == null || !tag.contains("out", Tag.TAG_COMPOUND)) continue;
                    var output = AEItemKey.of(ItemStack.of(tag.getCompound("out")));
                    if (output != null) originals.computeIfAbsent(output, ignored -> new ArrayList<>()).add(tag);
                }
                if (originals.isEmpty()) continue;
                var byOutput = new HashMap<AEItemKey, List<IPatternDetails>>();
                for (var pattern : provider.getAvailablePatterns()) {
                    if (canBeConverted(pattern) && pattern.getPrimaryOutput().what() instanceof AEItemKey output
                            && originals.containsKey(output) && isPublishedBy(pattern, provider)) {
                        byOutput.computeIfAbsent(output, ignored -> new ArrayList<>()).add(pattern);
                    }
                }
                byOutput.forEach((output, publications) -> {
                    var matches = convertedPatterns.computeIfAbsent(output, ignored -> new ArrayList<>());
                    for (var original : originals.get(output)) {
                        matches.add(new ConvertedPattern(original, publications));
                    }
                });
            }
            return convertedPatterns;
        }

        private boolean isPublishedBy(IPatternDetails pattern, ICraftingProvider expected) {
            for (var provider : craftingService.getProviders(pattern)) {
                if (provider == expected) return true;
            }
            return false;
        }
    }

    private record ConvertedPattern(CompoundTag original, List<IPatternDetails> publications) {
    }

    private static boolean canBeConverted(IPatternDetails pattern) {
        return !(pattern instanceof AECraftingPattern) && !(pattern instanceof CompressionPatternDetails)
                && pattern.getOutputs().length == 1;
    }

    private static WorkbenchRecipe<AEItemKey> verifyOriginal(CompoundTag tag, AEItemKey output,
            Function<ResourceLocation, ?> recipes, RegistryAccess registries, Level level) {
        if (!tag.contains("recipe", Tag.TAG_STRING)) return null;
        var binding = ResourceLocation.tryParse(tag.getString("recipe"));
        var slots = tag.getList("in", Tag.TAG_COMPOUND);
        if (slots.isEmpty() || slots.size() > GRID_SIZE) return null;
        var encodedInputs = new GenericStack[slots.size()];
        for (int slot = 0; slot < slots.size(); slot++) {
            var encoded = slots.getCompound(slot);
            if (encoded.isEmpty()) continue;
            encodedInputs[slot] = GenericStack.fromItemStack(ItemStack.of(encoded));
            if (encodedInputs[slot] == null) return null;
        }
        var encodedOutput = GenericStack.fromItemStack(ItemStack.of(tag.getCompound("out")));
        return encodedOutput == null ? null
                : verifyPublishedCrafting(binding, encodedInputs, encodedOutput, output, recipes, registries, level);
    }

    private static boolean matchesConvertedPublication(IPatternDetails publication, WorkbenchRecipe<AEItemKey> recipe) {
        var output = publication.getPrimaryOutput();
        if (output.amount() < 1 || !recipe.output().equals(output.what())
                || !recipe.outputAmount().equals(CraftingQuantity.of(output.amount()))) return false;
        var counts = new HashMap<AEItemKey, CraftingQuantity>();
        int occupied = 0;
        for (var input : publication.getInputs()) {
            var alternatives = input.getPossibleInputs();
            long multiplier = input.getMultiplier();
            if (alternatives.length != 1 || multiplier < 1 || multiplier > GRID_SIZE - occupied) return false;
            var stack = alternatives[0];
            if (!(stack.what() instanceof AEItemKey key) || stack.amount() < 1
                    || stack.amount() > (GRID_SIZE - occupied) / multiplier
                    || input.getRemainingKey(key) != null) return false;
            long count = stack.amount() * multiplier;
            occupied += (int) count;
            counts.merge(key, CraftingQuantity.of(count), CraftingQuantity::add);
        }
        return counts.equals(recipe.inputs());
    }

    static WorkbenchRecipe<AEItemKey> verifyPublishedCrafting(ResourceLocation binding, GenericStack[] encodedInputs,
            GenericStack encodedOutput, AEItemKey output, Function<ResourceLocation, ?> recipes,
            RegistryAccess registries, Level level) {
        if (binding == null || !(recipes.apply(binding) instanceof CraftingRecipe recipe) || !supported(recipe)
                || !encodedOutput.what().equals(output) || encodedOutput.amount() < 1
                || encodedOutput.amount() > Integer.MAX_VALUE || encodedInputs.length > GRID_SIZE) return null;
        ItemStack[] slots = new ItemStack[GRID_SIZE];
        for (int slot = 0; slot < GRID_SIZE; slot++) {
            var input = slot >= encodedInputs.length ? null : encodedInputs[slot];
            if (input == null) {
                slots[slot] = ItemStack.EMPTY;
            } else {
                if (!(input.what() instanceof AEItemKey key) || input.amount() != 1) return null;
                slots[slot] = key.toStack();
            }
        }
        return verifyGrid(recipe, slots, output.toStack((int) encodedOutput.amount()), registries, level);
    }

    static WorkbenchRecipe<AEItemKey> verifyPublishedCompression(IPatternDetails published, AEItemKey output,
            Level level, Function<TransientCraftingContainer, CraftingRecipe> findRecipe) {
        if (!(published instanceof CompressionPatternDetails)
                || !BatchItemIdentity.isSupportedCompression(output)) return null;
        var current = CompressionPatternDetails.decode(published.getDefinition(), level);
        if (current == null || !current.getPrimaryOutput().what().equals(output)
                || !java.util.Arrays.equals(current.getOutputs(), published.getOutputs())) return null;
        var input = current.getInputs()[0].getPossibleInputs()[0];
        if (!(input.what() instanceof AEItemKey key) || !BatchItemIdentity.isSupportedCompression(key)) return null;
        ItemStack[] slots = new ItemStack[GRID_SIZE];
        java.util.Arrays.setAll(slots, slot -> key.toStack());
        var frame = craftingGrid(slots);
        var recipe = findRecipe.apply(frame);
        if (!(recipe instanceof CompressionRecipe compression) || compression.baseOnly()
                || !compression.matches(frame, level)
                || !output.matches(compression.assemble(frame, RegistryAccess.EMPTY))) return null;
        return compressionStep(compression, key, output);
    }

    static WorkbenchRecipe<AEItemKey> verify(CompoundTag encoded, Level level) {
        if (encoded == null || level == null) return null;
        return verify(encoded, id -> level.getRecipeManager().byKey(id).orElse(null),
                level.registryAccess(), level);
    }

    static WorkbenchRecipe<AEItemKey> verify(CompoundTag encoded, Function<ResourceLocation, ?> recipes,
                                            RegistryAccess registries, Level level) {
        if (encoded == null) return null;
        try {
            ResourceLocation id = ResourceLocation.tryParse(encoded.getString("recipe"));
            if (id == null || !(recipes.apply(id) instanceof CraftingRecipe recipe) || !supported(recipe)) return null;
            ListTag input = encoded.getList("inputs", Tag.TAG_COMPOUND);
            if (input.size() != GRID_SIZE) return null;
            if (recipe instanceof CompressionRecipe compression) {
                return verifyCompression(compression, input, encoded.getCompound("output"));
            }
            ItemStack[] slots = new ItemStack[GRID_SIZE];
            for (int slot = 0; slot < GRID_SIZE; slot++) {
                CompoundTag entry = input.getCompound(slot);
                slots[slot] = ItemStack.of(entry);
                if (!entry.isEmpty() && slots[slot].isEmpty()) return null;
            }
            return verifyGrid(recipe, slots, ItemStack.of(encoded.getCompound("output")), registries, level);
        } catch (RuntimeException invalid) {
            return null;
        }
    }

    private static WorkbenchRecipe<AEItemKey> verifyCompression(CompressionRecipe recipe, ListTag slots,
                                                               CompoundTag outputTag) {
        CompoundTag first = slots.getCompound(0);
        for (int slot = 1; slot < GRID_SIZE; slot++) {
            if (!first.equals(slots.getCompound(slot))) return null;
        }
        ItemStack input = ItemStack.of(first);
        ItemStack output = ItemStack.of(outputTag);
        if (input.getCount() != 1 || output.getCount() != 1 || !output.is(recipe.item())) return null;
        AEItemKey inputKey = AEItemKey.of(input);
        AEItemKey outputKey = AEItemKey.of(output);
        if (!BatchItemIdentity.supported(inputKey) || !BatchItemIdentity.isSupportedCompression(outputKey)) return null;
        if (recipe.baseOnly()) {
            if (input.hasTag() || !input.is(recipe.baseItem())
                    || !ItemStack.matches(CompressedItem.withLevel(recipe.item(), BigInteger.ONE), output)) return null;
        } else {
            if (!input.is(recipe.item()) || !BatchItemIdentity.isSupportedCompression(inputKey)) return null;
            ItemStack actual = input.copy();
            DCPAttachments.COMPRESSION_LEVEL.set(actual, CompressedItem.getLevel(input).add(BigInteger.ONE));
            if (!ItemStack.matches(actual, output)) return null;
        }
        return compressionStep(recipe, inputKey, outputKey);
    }

    static WorkbenchRecipe<AEItemKey> compressionStep(CompressionRecipe recipe, AEItemKey inputKey,
                                                       AEItemKey outputKey) {
        return new WorkbenchRecipe<>(recipe.getId() + "/" + compressionIdentity(inputKey) + "/"
                + compressionIdentity(outputKey), outputKey, CraftingQuantity.one(),
                Map.of(inputKey, COMPRESSION_INPUT_COUNT), true, true);
    }

    static CompoundTag encode(CraftingRecipe recipe, ItemStack[] slots, RegistryAccess registries, Level level) {
        if (!supported(recipe) || slots.length != GRID_SIZE) return null;
        var grid = craftingGrid(slots);
        if (!recipe.matches(grid, level)) return null;
        ItemStack result = recipe.assemble(grid, registries);
        if (verifyGrid(recipe, slots, result, registries, level) == null) return null;
        CompoundTag encoded = new CompoundTag();
        encoded.putString("recipe", recipe.getId().toString());
        ListTag input = new ListTag();
        for (ItemStack stack : slots) input.add(stack.isEmpty() ? new CompoundTag() : stack.save(new CompoundTag()));
        encoded.put("inputs", input);
        encoded.put("output", result.save(new CompoundTag()));
        return encoded;
    }

    private static WorkbenchRecipe<AEItemKey> verifyGrid(CraftingRecipe recipe, ItemStack[] slots,
                                                        ItemStack expected, RegistryAccess registries, Level level) {
        if (!safeItem(expected)) return null;
        var grid = craftingGrid(slots);
        Map<AEItemKey, CraftingQuantity> inputs = new LinkedHashMap<>();
        for (ItemStack stack : slots) {
            if (stack.isEmpty()) continue;
            if (stack.getCount() != 1 || !safeItem(stack)) return null;
            AEItemKey key = AEItemKey.of(stack);
            if (key == null) return null;
            inputs.merge(key, CraftingQuantity.one(), CraftingQuantity::add);
        }
        if (inputs.isEmpty()) return null;
        if (recipe instanceof CompressionRecipe compression
                && (inputs.size() != 1 || inputs.values().iterator().next().compareTo(
                        CraftingQuantity.of(GRID_SIZE)) != 0
                        || (compression.baseOnly() && inputs.keySet().iterator().next().hasTag()))) return null;
        if (!recipe.matches(grid, level) || !ItemStack.matches(expected, recipe.assemble(grid, registries))
                || recipe.getRemainingItems(grid).stream().anyMatch(stack -> !stack.isEmpty())) return null;
        AEItemKey output = AEItemKey.of(expected);
        if (output == null) return null;
        return new WorkbenchRecipe<>(recipe.getId() + "/" + inputs + "/" + output,
                output, CraftingQuantity.of(expected.getCount()), inputs, true);
    }

    private static String compressionIdentity(AEItemKey key) {
        if (!key.hasTag()) return key.getId().toString();
        var tag = key.getTag();
        return key.getId() + "/" + tag.getString("dysoncubeproject_addon:compression_level") + "/"
                + compressionProperty(tag, "dysoncubeproject_addon:solar_sail") + "/"
                + compressionProperty(tag, "dysoncubeproject_addon:beam");
    }

    private static String compressionProperty(CompoundTag tag, String name) {
        return tag.contains(name) ? Integer.toString(tag.getInt(name)) : "-";
    }

    private static boolean supported(CraftingRecipe recipe) {
        if (recipe == null) return false;
        Class<?> type = recipe.getClass();
        return type == ShapedRecipe.class || type == ShapelessRecipe.class || type == CompressionRecipe.class;
    }

    private static boolean safeItem(ItemStack stack) {
        return !stack.isEmpty() && BatchItemIdentity.supported(AEItemKey.of(stack));
    }

    static TransientCraftingContainer craftingGrid(ItemStack[] slots) {
        var grid = new TransientCraftingContainer(new AutoCraftingMenu(), 3, 3);
        for (int slot = 0; slot < GRID_SIZE; slot++) grid.setItem(slot, slots[slot].copy());
        return grid;
    }
}
