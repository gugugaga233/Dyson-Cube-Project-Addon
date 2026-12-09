package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.api.storage.MEStorage;
import appeng.me.storage.DriveWatcher;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import net.minecraft.resources.ResourceLocation;

final class DysonBatchStorageAccess {
    private static final ThreadLocal<Probe> PROBE = new ThreadLocal<>();

    private DysonBatchStorageAccess() {
    }

    static DysonStorageCellInventory exactInventory(MEStorage mounted) {
        if (mounted instanceof DysonStorageCellInventory exact) return exact;
        if (mounted instanceof DriveWatcher watcher
                && watcher.getCell() instanceof DysonStorageCellInventory exact) return exact;
        return null;
    }

    static boolean canTransfer(DysonNetworkBatchSources.Cell cell, AEKey key,
                               CraftingQuantity amount, boolean debit, IActionSource source) {
        ResourceLocation identity = DysonStorageKeyResolver.id(key, cell.inventory().kind());
        if (identity == null || amount.signum() <= 0) return false;
        if (!cell.inventory().canApplySingleExactTransfer(
                identity, amount.toFluxValue(), debit)) return false;
        return probeMounted(cell, key, debit, source);
    }

    static boolean canExtractSnapshot(DysonNetworkBatchSources.Cell cell,
                                      DysonStorageCellInventory.ReadSnapshot snapshot, AEKey key,
                                      CraftingQuantity amount, IActionSource source) {
        ResourceLocation identity = DysonStorageKeyResolver.id(key, cell.inventory().kind());
        if (identity == null || amount.signum() <= 0 || snapshot == null
                || !snapshot.belongsTo(cell.inventory())
                || !snapshot.canExtract(identity, amount.toFluxValue())) return false;
        return probeMounted(cell, key, true, source);
    }

    private static boolean probeMounted(DysonNetworkBatchSources.Cell cell, AEKey key,
                                        boolean debit, IActionSource source) {
        Probe previous = PROBE.get();
        PROBE.set(new Probe(cell.inventory(), key, debit));
        try {
            return (debit ? cell.visible().extract(key, 1L, Actionable.SIMULATE, source)
                    : cell.visible().insert(key, 1L, Actionable.SIMULATE, source)) == 1L;
        } finally {
            if (previous == null) PROBE.remove();
            else PROBE.set(previous);
        }
    }

    static boolean isProbe(DysonStorageCellInventory inventory, AEKey key,
                            long amount, Actionable mode, boolean debit) {
        Probe probe = PROBE.get();
        return probe != null && probe.inventory() == inventory && probe.key().equals(key)
                && probe.debit() == debit && amount == 1L && mode == Actionable.SIMULATE;
    }

    static boolean isPreferredStorage(MEStorage mounted, AEKey key, IActionSource source) {
        DysonStorageCellInventory inventory = exactInventory(mounted);
        ResourceLocation identity = inventory == null ? null : DysonStorageKeyResolver.id(key, inventory.kind());
        if (inventory == null || identity == null || !inventory.canApplySingleExactTransfer(
                identity, CraftingQuantity.one().toFluxValue(), true)) {
            return mounted.isPreferredStorageFor(key, source);
        }
        Probe previous = PROBE.get();
        PROBE.set(new Probe(inventory, key, true));
        try {
            return mounted.isPreferredStorageFor(key, source);
        } finally {
            if (previous == null) PROBE.remove();
            else PROBE.set(previous);
        }
    }

    private record Probe(DysonStorageCellInventory inventory, AEKey key, boolean debit) {
    }
}
