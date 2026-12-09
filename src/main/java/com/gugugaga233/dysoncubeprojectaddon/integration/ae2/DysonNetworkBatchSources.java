package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.networking.IGrid;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.api.storage.MEStorage;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.BatchSourceAllocator;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;

final class DysonNetworkBatchSources {
    private DysonNetworkBatchSources() {
    }

    static Snapshot snapshot(IGrid grid, IActionSource actionSource) {
        if (grid == null) return null;
        Map<AEItemKey, CraftingQuantity> available = new LinkedHashMap<>();
        Map<AEItemKey, List<BatchSourceAllocator.Source<AEItemKey, Source>>> sources =
                new LinkedHashMap<>();
        List<Cell> cells = new ArrayList<>();
        Map<DysonStorageCellInventory, DysonStorageCellInventory.ReadSnapshot> readSnapshots =
                new IdentityHashMap<>();
        Map<DysonStorageCellInventory, Set<AEItemKey>> claimedKeys = new IdentityHashMap<>();
        var mounts = new ArrayList<>(DysonExactNetworkTransfer.batchStorages(grid));
        mounts.sort(Comparator.comparingInt(DysonExactNetworkTransfer.MountedStorage::priority));
        for (var mount : mounts) {
            DysonStorageCellInventory inventory = DysonBatchStorageAccess.exactInventory(mount.storage());
            if (inventory != null) {
                if (inventory.kind() != DysonStorageCellInventory.Kind.ITEM) continue;
                DysonStorageCellInventory.ReadSnapshot readable = readSnapshots.computeIfAbsent(
                        inventory, DysonStorageCellInventory::readSnapshot);
                if (!readable.usable()) continue;
                Cell cell = new Cell(inventory, mount.storage(), mount.priority());
                Set<AEItemKey> claimed = claimedKeys.computeIfAbsent(inventory, ignored -> {
                    cells.add(cell);
                    return new HashSet<>();
                });
                for (DysonStorageCellInventory.ExactEntry entry : readable.entries()) {
                    AEItemKey key = itemKey(entry.id());
                    if (key == null || claimed.contains(key)) continue;
                    CraftingQuantity amount = CraftingQuantity.from(entry.amount());
                    if (!DysonBatchStorageAccess.canExtractSnapshot(
                            cell, readable, key, amount, actionSource)) continue;
                    claimed.add(key);
                    merge(available, key, amount);
                    sources.computeIfAbsent(key, ignored -> new ArrayList<>()).add(
                            new BatchSourceAllocator.Source<>(key, new Source(cell, null, amount), amount));
                }
                continue;
            }
            KeyCounter cached = mount.storage().getAvailableStacks();
            for (Object2LongMap.Entry<AEKey> entry : cached) {
                if (!(entry.getKey() instanceof AEItemKey key) || !BatchItemIdentity.isSupportedOutput(key)
                        || entry.getLongValue() <= 0) continue;
                CraftingQuantity ordinary = CraftingQuantity.of(entry.getLongValue());
                merge(available, key, ordinary);
                sources.computeIfAbsent(key, ignored -> new ArrayList<>()).add(
                        new BatchSourceAllocator.Source<>(key,
                                new Source(null, mount.storage(), ordinary), ordinary));
            }
        }

        Map<AEItemKey, List<BatchSourceAllocator.Source<AEItemKey, Source>>> copied =
                new LinkedHashMap<>();
        sources.forEach((key, value) -> copied.put(key, List.copyOf(value)));
        return new Snapshot(Map.copyOf(available), Map.copyOf(copied), List.copyOf(cells));
    }

    static List<Cell> cells(IGrid grid) {
        List<Cell> result = new ArrayList<>();
        Set<DysonStorageCellInventory> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (var mount : DysonExactNetworkTransfer.batchStorages(grid)) {
            DysonStorageCellInventory inventory = DysonBatchStorageAccess.exactInventory(mount.storage());
            if (inventory != null && inventory.kind() == DysonStorageCellInventory.Kind.ITEM
                    && inventory.existingBatchIdentity() != null && seen.add(inventory)) {
                result.add(new Cell(inventory, mount.storage(), mount.priority()));
            }
        }
        return List.copyOf(result);
    }

    private static AEItemKey itemKey(ResourceLocation id) {
        AEItemKey key = BatchItemIdentity.resolve(id);
        return BatchItemIdentity.isSupportedOutput(key) ? key : null;
    }

    private static void merge(Map<AEItemKey, CraftingQuantity> target,
                              AEItemKey key, CraftingQuantity amount) {
        target.merge(key, amount, CraftingQuantity::add);
    }

    record Cell(DysonStorageCellInventory inventory, MEStorage visible, int priority) {
        String locator() {
            UUID identity = inventory.batchIdentity();
            return identity == null ? null : "dyson-cell/" + identity;
        }

    }

    record Snapshot(Map<AEItemKey, CraftingQuantity> available,
                    Map<AEItemKey, List<BatchSourceAllocator.Source<AEItemKey, Source>>> sources,
                    List<Cell> cells) {
    }

    record Source(Cell cell, MEStorage network, CraftingQuantity amount) {
    }
}
