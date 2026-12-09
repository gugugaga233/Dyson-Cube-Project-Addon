package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.config.Actionable;
import appeng.api.networking.IGrid;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.BatchSourceAllocator;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class BatchPlanSources {
    private BatchPlanSources() {
    }

    static DysonNetworkBatchSources.Snapshot snapshot(IGrid grid, IActionSource source) {
        var original = DysonNetworkBatchSources.snapshot(grid, source);
        if (original == null) return null;
        Map<AEItemKey, CraftingQuantity> available = new LinkedHashMap<>();
        Map<AEItemKey, List<BatchSourceAllocator.Source<AEItemKey, DysonNetworkBatchSources.Source>>> sources =
                new LinkedHashMap<>();
        original.sources().forEach((key, entries) -> {
            for (var entry : entries) {
                var origin = entry.token();
                CraftingQuantity accessible = entry.amount();
                if (origin.cell() == null) {
                    long bounded = accessible.toFluxValue().getExactEnergyLong().orElse(0L);
                    accessible = CraftingQuantity.of(bounded <= 0 ? 0 : origin.network().extract(
                            key, bounded, Actionable.SIMULATE, source));
                }
                add(available, sources, key, origin, accessible);
            }
        });
        Map<AEItemKey, List<BatchSourceAllocator.Source<AEItemKey, DysonNetworkBatchSources.Source>>> copied =
                new LinkedHashMap<>();
        sources.forEach((key, entries) -> copied.put(key, List.copyOf(entries)));
        return new DysonNetworkBatchSources.Snapshot(Map.copyOf(available), Map.copyOf(copied), original.cells());
    }

    private static void add(Map<AEItemKey, CraftingQuantity> available,
                            Map<AEItemKey, List<BatchSourceAllocator.Source<AEItemKey, DysonNetworkBatchSources.Source>>> sources,
                            AEItemKey key, DysonNetworkBatchSources.Source origin, CraftingQuantity amount) {
        if (amount.isZero()) return;
        available.merge(key, amount, CraftingQuantity::add);
        sources.computeIfAbsent(key, ignored -> new ArrayList<>()).add(
                new BatchSourceAllocator.Source<>(key, origin, amount));
    }
}
