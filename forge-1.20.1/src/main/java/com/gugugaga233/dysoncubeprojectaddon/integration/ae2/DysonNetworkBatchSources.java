package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.config.Actionable;
import appeng.api.networking.IGrid;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.api.storage.MEStorage;
import appeng.me.storage.DriveWatcher;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.BatchSourceAllocator;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.mixin.ae2.NetworkStorageMountsAccessor;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

final class DysonNetworkBatchSources {
    private DysonNetworkBatchSources() {
    }

    static Snapshot snapshot(IGrid grid, IActionSource source) {
        Map<AEItemKey, CraftingQuantity> available = new LinkedHashMap<>();
        Map<AEItemKey, List<BatchSourceAllocator.Source<AEItemKey, Mount>>> sources = new LinkedHashMap<>();
        for (Mount mount : mounts(grid)) {
            if (mount.cell() != null) {
                if (mount.cell().kind() != DysonStorageCellInventory.Kind.ITEM) continue;
                for (var entry : mount.cell().exactEntries()) {
                    AEItemKey key = BatchItemIdentity.resolve(entry.id());
                    if (!BatchItemIdentity.supported(key)) continue;
                    if (mount.storage().extract(key, 1L, Actionable.SIMULATE, source) == 1L) {
                        add(available, sources, key, mount, CraftingQuantity.from(entry.amount().displayNumber()));
                    }
                }
            } else {
                for (var entry : mount.storage().getAvailableStacks()) {
                    if (!(entry.getKey() instanceof AEItemKey key) || !BatchItemIdentity.supported(key)
                            || entry.getLongValue() <= 0) continue;
                    long readable = mount.storage().extract(key, entry.getLongValue(), Actionable.SIMULATE, source);
                    if (readable > 0) add(available, sources, key, mount, CraftingQuantity.of(readable));
                }
            }
        }
        return new Snapshot(available, sources);
    }

    private static void add(Map<AEItemKey, CraftingQuantity> available,
                            Map<AEItemKey, List<BatchSourceAllocator.Source<AEItemKey, Mount>>> sources,
                            AEItemKey key, Mount mount, CraftingQuantity amount) {
        available.merge(key, amount, CraftingQuantity::add);
        sources.computeIfAbsent(key, ignored -> new ArrayList<>())
                .add(new BatchSourceAllocator.Source<>(key, mount, amount));
    }

    static List<Mount> mounts(IGrid grid) {
        var storage = grid.getStorageService().getInventory();
        if (!(storage instanceof NetworkStorageMountsAccessor access)) {
            throw new IllegalStateException("AE2 network does not expose mounted storage");
        }
        List<Mount> mounts = new ArrayList<>();
        var seen = Collections.newSetFromMap(new IdentityHashMap<>());
        access.dyson$getMountedInventory().forEach((priority, storages) -> {
            for (MEStorage mounted : storages) {
                var underlying = mounted instanceof DriveWatcher watcher ? watcher.getCell() : mounted;
                if (!seen.add(underlying)) continue;
                var cell = underlying instanceof DysonStorageCellInventory exact ? exact : null;
                mounts.add(new Mount(mounted, cell, priority));
            }
        });
        return mounts;
    }

    record Mount(MEStorage storage, DysonStorageCellInventory cell, int priority) {
        String locator(boolean create) {
            if (cell == null) return "";
            UUID identity = cell.batchIdentity(create);
            return identity == null ? "" : "dyson-cell/" + identity;
        }

        boolean permits(AEItemKey key, CraftingQuantity amount, boolean debit, IActionSource source) {
            if (cell == null) {
                long finite = amount.toFluxValue().getExactEnergyLong().orElse(0L);
                return finite > 0 && storage.extract(key, finite, Actionable.SIMULATE, source) == finite;
            }
            if (cell.kind() != DysonStorageCellInventory.Kind.ITEM) return false;
            long probe = debit ? storage.extract(key, 1L, Actionable.SIMULATE, source)
                    : storage.insert(key, 1L, Actionable.SIMULATE, source);
            if (probe != 1L) return false;
            var quantity = DysonStorageAmount.fromLedger(amount.toFluxValue());
            var id = BatchItemIdentity.token(key);
            var accepted = debit ? cell.extractExact(id, quantity, true) : cell.insertExact(id, quantity, true);
            return accepted.compareTo(quantity) == 0;
        }
    }

    record Snapshot(Map<AEItemKey, CraftingQuantity> available,
                    Map<AEItemKey, List<BatchSourceAllocator.Source<AEItemKey, Mount>>> sources) {
    }
}
