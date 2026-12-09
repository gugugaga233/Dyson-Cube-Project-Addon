package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.stacks.AEItemKey;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.WorkbenchRecipe;
import com.gugugaga233.dysoncubeprojectaddon.item.CompressedItem;
import com.gugugaga233.dysoncubeprojectaddon.recipe.CompressionRecipe;
import java.math.BigInteger;
import java.util.BitSet;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

final class DysonWorkbenchPatternIndex {
    static final int MAX_INDEXED_TIER = 100_000;
    private final Map<Integer, Entry> slots = new HashMap<>();
    private final Map<AEItemKey, List<Entry>> outputs = new LinkedHashMap<>();
    private final Map<Item, Map<Proof, Levels>> proofs = new HashMap<>();

    void clear() {
        slots.clear();
        outputs.clear();
        proofs.clear();
    }

    void set(int slot, CompoundTag tag) {
        var old = slots.remove(slot);
        if (old != null) {
            var entries = outputs.get(old.output());
            entries.remove(old);
            if (entries.isEmpty()) outputs.remove(old.output());
            updateCoverage(old, false);
        }
        if (tag == null) return;
        var output = ItemStack.of(tag.getCompound("output"));
        var key = AEItemKey.of(output);
        if (!BatchItemIdentity.supported(key)) return;
        int tier = canonicalTier(key);
        var proof = tier == 0 ? null : proof(output, tier, tag);
        var entry = new Entry(key, proof == null ? tag.copy() : null, tier, proof);
        slots.put(slot, entry);
        outputs.computeIfAbsent(key, ignored -> new ArrayList<>(1)).add(entry);
        updateCoverage(entry, true);
    }

    Collection<Integer> search(String query) {
        var matches = DysonPatternProviderMenu.patternSearch(query);
        return slots.entrySet().stream()
                .filter(entry -> matches.test(entry.getValue().output().getReadOnlyStack()))
                .map(Map.Entry::getKey).sorted().toList();
    }

    Set<AEItemKey> keys() {
        return outputs.keySet();
    }

    Stream<WorkbenchRecipe<AEItemKey>> recipes(AEItemKey key, Function<ResourceLocation, ?> currentRecipe,
                                              Function<CompoundTag, WorkbenchRecipe<AEItemKey>> verify) {
        var entries = outputs.get(key);
        return entries == null ? Stream.empty() : entries.stream().distinct().map(entry -> {
            var proof = entry.proof();
            if (proof == null) return verify.apply(entry.encoded());
            var recipe = proof.current(currentRecipe, key.getItem());
            if (recipe == null) return null;
            var input = proof.base() != null ? AEItemKey.of(proof.base()) : AEItemKey.of(
                    CompressedItem.withLevel(key.getItem(), BigInteger.valueOf(entry.tier() - 1L)));
            return DysonWorkbenchPatterns.compressionStep(recipe, input, key);
        });
    }

    boolean contains(AEItemKey key) {
        return outputs.containsKey(key);
    }

    private void updateCoverage(Entry entry, boolean add) {
        if (entry.tier() == 0) return;
        var groups = proofs.computeIfAbsent(entry.output().getItem(), ignored -> new HashMap<>());
        if (add) {
            groups.computeIfAbsent(entry.proof(), ignored -> new Levels()).add(entry.tier());
        } else {
            var levels = groups.get(entry.proof());
            levels.remove(entry.tier());
            if (levels.bits.isEmpty()) groups.remove(entry.proof());
            if (groups.isEmpty()) proofs.remove(entry.output().getItem());
        }
    }

    static AEItemKey baseOf(List<DysonWorkbenchPatternIndex> providers, AEItemKey target,
                            Map<AEItemKey, CraftingQuantity> stocks, Function<ResourceLocation, ?> currentRecipe) {
        int tier = canonicalTier(target);
        if (tier < 2) return null;
        for (var entry : stocks.entrySet()) {
            var item = entry.getKey();
            if (item.getItem() == target.getItem() && entry.getValue().signum() > 0) {
                int intermediate = canonicalTier(item);
                if (intermediate > 0 && intermediate < tier) return null;
            }
        }
        var verified = new BitSet(tier + 1);
        Item base = null;
        for (var provider : providers) {
            var groups = provider.proofs.get(target.getItem());
            if (groups == null) continue;
            for (var entry : groups.entrySet()) {
                var proof = entry.getKey();
                var bits = entry.getValue().bits;
                if (bits.nextSetBit(1) > tier) continue;
                if (proof == null) return null;
                if (proof.current(currentRecipe, target.getItem()) == null) continue;
                if (proof.base() != null) {
                    if (base != null && base != proof.base()) return null;
                    base = proof.base();
                }
                verified.or(bits);
            }
        }
        if (base == null || verified.nextClearBit(1) <= tier) return null;
        var key = AEItemKey.of(base);
        if (providers.stream().anyMatch(provider -> provider.contains(key))) return null;
        return key;
    }

    private static int canonicalTier(AEItemKey key) {
        if (!BatchItemIdentity.isSupportedCompression(key) || key.getTag().size() != 1) return 0;
        var tier = CompressedItem.getLevel(key.getReadOnlyStack());
        if (tier.signum() <= 0 || tier.compareTo(BigInteger.valueOf(MAX_INDEXED_TIER)) > 0) return 0;
        return tier.intValueExact();
    }

    private static Proof proof(ItemStack output, int tier, CompoundTag tag) {
        var recipe = ResourceLocation.tryParse(tag.getString("recipe"));
        if (recipe == null || output.getCount() != 1) return null;
        var inputs = tag.getList("inputs", Tag.TAG_COMPOUND);
        if (inputs.size() != 9) return null;
        var first = inputs.getCompound(0);
        for (int slot = 1; slot < 9; slot++) {
            if (!first.equals(inputs.getCompound(slot))) return null;
        }
        var input = ItemStack.of(first);
        if (input.isEmpty() || input.getCount() != 1 || !BatchItemIdentity.supported(AEItemKey.of(input))) return null;
        if (tier == 1) return input.hasTag() ? null : new Proof(recipe, input.getItem());
        var previous = CompressedItem.withLevel(output.getItem(), BigInteger.valueOf(tier - 1L));
        return ItemStack.matches(previous, input) ? new Proof(recipe, null) : null;
    }

    private record Entry(AEItemKey output, CompoundTag encoded, int tier, Proof proof) {}

    private record Proof(ResourceLocation recipe, Item base) {
        CompressionRecipe current(Function<ResourceLocation, ?> lookup, Item item) {
            if (lookup.apply(recipe) instanceof CompressionRecipe candidate && candidate.item() == item
                    && candidate.baseOnly() == (base != null) && candidate.baseItem() == base) return candidate;
            return null;
        }
    }

    private static final class Levels {
        private final BitSet bits = new BitSet();
        private final Map<Integer, Integer> duplicates = new HashMap<>();

        private void add(int tier) {
            if (bits.get(tier)) duplicates.merge(tier, 2, (count, ignored) -> count + 1);
            else bits.set(tier);
        }

        private void remove(int tier) {
            var count = duplicates.get(tier);
            if (count == null) bits.clear(tier);
            else if (count == 2) duplicates.remove(tier);
            else duplicates.put(tier, count - 1);
        }
    }
}
