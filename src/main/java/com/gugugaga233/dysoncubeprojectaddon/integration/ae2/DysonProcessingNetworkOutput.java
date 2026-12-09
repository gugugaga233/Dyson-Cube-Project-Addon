package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.config.Actionable;
import appeng.api.networking.IGrid;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.api.storage.StorageHelper;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.BatchOutputRouter;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingOutputTransactions;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;

final class DysonProcessingNetworkOutput {
    private DysonProcessingNetworkOutput() {
    }

    static List<Target> targets(IGrid grid, IActionSource source, AEItemKey key,
                                CraftingQuantity requested) {
        if (grid == null || source == null || !BatchItemIdentity.isSupportedOutput(key)
                || requested == null || requested.isZero()) return List.of();
        var mounts = DysonExactNetworkTransfer.batchStorages(grid);
        Map<UUID, Integer> identities = identityCounts(mounts);
        List<Target> result = new ArrayList<>();
        var destinations = mounts.stream().map(mount -> new BatchOutputRouter.Destination<>(
                mount, mount.priority(), DysonBatchStorageAccess.isPreferredStorage(
                        mount.storage(), key, source))).toList();
        for (var route : BatchOutputRouter.ordered(destinations)) {
            var mount = route.storage();
            var inventory = DysonBatchStorageAccess.exactInventory(mount.storage());
            if (inventory != null) {
                if (inventory.kind() != DysonStorageCellInventory.Kind.ITEM) continue;
                var cell = new DysonNetworkBatchSources.Cell(inventory, mount.storage(), mount.priority());
                if (DysonBatchStorageAccess.canTransfer(cell, key, requested, false, source)) {
                    UUID identity = inventory.batchIdentity();
                    if (identity == null || identities.getOrDefault(identity, 0) > 1) continue;
                    result.add(new Target(cell.locator(), mount, requested, inventory));
                }
            } else {
                long finite = BatchOutputRouter.ordinaryAmount(requested);
                if (finite <= 0) continue;
                long accepted = StorageHelper.poweredInsert(grid.getEnergyService(), mount.storage(),
                        key, finite, source, Actionable.SIMULATE);
                if (accepted > 0 && accepted <= finite) {
                    result.add(new Target("", mount, CraftingQuantity.of(accepted), null));
                }
            }
        }
        return List.copyOf(result);
    }

    static Target exactTarget(IGrid grid, String locator, CraftingQuantity amount) {
        if (grid == null || locator == null || !locator.startsWith("dyson-cell/")) return null;
        Target result = null;
        for (var mount : DysonExactNetworkTransfer.batchStorages(grid)) {
            var inventory = DysonBatchStorageAccess.exactInventory(mount.storage());
            if (inventory == null || inventory.kind() != DysonStorageCellInventory.Kind.ITEM) continue;
            UUID identity = inventory.existingBatchIdentity();
            if (identity == null || !locator.equals("dyson-cell/" + identity)) continue;
            if (result != null) return null;
            result = new Target(locator, mount, amount, inventory);
        }
        return result;
    }

    static boolean applyExact(Target target, UUID transfer, AEItemKey key,
                               CraftingQuantity amount, IActionSource source, boolean complete) {
        if (target == null || target.inventory() == null || transfer == null
                || !BatchItemIdentity.isSupportedOutput(key) || amount == null || amount.isZero()) return false;
        ResourceLocation item = BatchItemIdentity.token(key);
        var inventory = target.inventory();
        var receipt = inventory.processingOutputReceipt(transfer);
        if (receipt != null && (!receipt.item().equals(item) || !receipt.amount().equals(amount))) return false;
        if (!complete && receipt == null) {
            var cell = new DysonNetworkBatchSources.Cell(inventory,
                    target.mount().storage(), target.mount().priority());
            if (!DysonBatchStorageAccess.canTransfer(cell, key, amount, false, source)) return false;
        }
        return inventory.retainProcessingReceipt(transfer, true, true)
                && inventory.applyProcessingOutput(transfer, item, amount.toFluxValue(), complete);
    }

    static boolean releaseExact(Target target, UUID transfer) {
        return target != null && target.inventory() != null
                && target.inventory().retainProcessingReceipt(transfer, false, true);
    }

    static CraftingQuantity applyOrdinary(IGrid grid, Target target, AEItemKey key, IActionSource source) {
        if (target == null || target.inventory() != null) return CraftingQuantity.zero();
        long requested = BatchOutputRouter.ordinaryAmount(target.amount());
        if (requested <= 0) return CraftingQuantity.zero();
        long accepted = StorageHelper.poweredInsert(grid.getEnergyService(), target.mount().storage(),
                key, requested, source, Actionable.MODULATE);
        if (accepted < 0 || accepted > requested) {
            throw new IllegalStateException("Processing output storage returned an invalid accepted amount");
        }
        return CraftingQuantity.of(accepted);
    }

    static OreProcessingOutputTransactions.Receipt receipt(Target target, UUID transfer) {
        return target == null || target.inventory() == null ? null
                : target.inventory().processingOutputReceipt(transfer);
    }

    private static Map<UUID, Integer> identityCounts(List<DysonExactNetworkTransfer.MountedStorage> mounts) {
        Map<UUID, Integer> result = new HashMap<>();
        for (var mount : mounts) {
            var inventory = DysonBatchStorageAccess.exactInventory(mount.storage());
            if (inventory == null || inventory.kind() != DysonStorageCellInventory.Kind.ITEM) continue;
            UUID identity = inventory.existingBatchIdentity();
            if (identity != null) result.merge(identity, 1, Integer::sum);
        }
        return result;
    }

    record Target(String locator, DysonExactNetworkTransfer.MountedStorage mount,
                  CraftingQuantity amount, DysonStorageCellInventory inventory) {
    }
}
