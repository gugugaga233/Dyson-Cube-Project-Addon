package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.config.Actionable;
import appeng.api.networking.IGrid;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.api.storage.MEStorage;
import appeng.api.storage.StorageHelper;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.BiologicalCatchHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.BiologicalHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.BiologicalProcessingHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingExportSettings;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.BigNumber;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

final class BiologicalAE2Output {
    private BiologicalAE2Output() {
    }

    static boolean isConnected(BiologicalHubBlockEntity hub) {
        return target(hub) != null;
    }

    static void pushCapture(BiologicalCatchHubBlockEntity hub) {
        push(hub, OreProcessingExportSettings.Kind.MINED_ITEM);
    }

    static void pushProcessed(BiologicalProcessingHubBlockEntity hub) {
        push(hub, OreProcessingExportSettings.Kind.PROCESSED_ITEM);
    }

    private static void push(BiologicalHubBlockEntity hub, OreProcessingExportSettings.Kind kind) {
        var entries = hub.getOutputInventory().entries();
        if (entries.isEmpty()) return;
        var connection = target(hub);
        if (connection == null) return;
        IGrid grid = connection.grid();
        var network = grid.getStorageService().getInventory();
        if (network == null) return;
        var source = DysonTransferActionSource.wrap(IActionSource.ofMachine(connection::node));
        var destinations = MiningHubAE2Output.destinations(grid);
        var exactCells = destinations.stream()
                .map(MiningHubAE2Output.Destination::exact)
                .filter(cell -> cell != null && cell.kind() == DysonStorageCellInventory.Kind.ITEM)
                .distinct().toList();
        exactCells.forEach(DysonStorageCellInventory::beginBatch);
        var inventory = hub.getOutputInventory();
        var settings = hub.getAE2ExportSettings();
        boolean directWrite = false;
        try {
            for (var entry : entries) {
                if (!hub.canOperate() || !AE2WirelessTargetResolver.usable(connection)
                        || connection.node().getGrid() != grid) break;
                var stack = entry.stack();
                var key = AEItemKey.of(stack);
                if (key == null) continue;
                var id = key.getId();
                if (!settings.rules(kind).containsKey(id)) {
                    settings.configure(id, kind, true, "");
                    hub.setChanged();
                }
                BigNumber available = entry.amount();
                if (hub instanceof BiologicalCatchHubBlockEntity capture) {
                    BigNumber reserved = capture.protectedForAdjacentProcessors(stack, available);
                    if (reserved.compareTo(available) >= 0) continue;
                    if (!reserved.isZero()) {
                        BigNumber surplus = available.deepCopy().subtract(reserved);
                        if (surplus.compareTo(available) == 0) {
                            surplus = available.deepCopy().multiply(new BigNumber("0.5"));
                        }
                        if (available.deepCopy().subtract(surplus).compareTo(reserved) < 0) continue;
                        available = surplus;
                    }
                }
                BigNumber offered = settings.quoteExact(id, kind, available);
                if (offered.signum() <= 0) continue;
                var selected = settings.cellTarget(id, kind);
                List<MiningHubAE2Output.Destination> candidates = selected == null ? destinations
                        : destinations.stream().filter(destination -> !selected.identity().isEmpty()
                                && selected.equals(destination.target())).toList();
                boolean moved = false;
                for (var destination : candidates) {
                    var cell = destination.exact();
                    if (cell == null || cell.kind() != DysonStorageCellInventory.Kind.ITEM
                            || !key.equals(key.dropSecondary())) continue;
                    BigNumber receipt = inventory.transferMatching(stack, offered,
                            (amount, simulate) -> insertExact(cell, key, amount, simulate),
                            ignored -> hub.setChanged());
                    if (receipt.signum() > 0) {
                        settings.recordTransferredExact(id, kind, receipt);
                        directWrite = true;
                        moved = true;
                        break;
                    }
                }
                if (moved) continue;
                MEStorage destination = selected == null ? network
                        : candidates.isEmpty() ? null : candidates.get(0).visible();
                if (destination == null) continue;
                BigNumber receipt = inventory.transferMatching(stack, offered,
                        (amount, simulate) -> insertFinite(grid, destination, key, source, amount, simulate),
                        ignored -> hub.setChanged());
                settings.recordTransferredExact(id, kind, receipt);
            }
        } finally {
            RuntimeException firstFailure = null;
            for (var cell : exactCells) {
                try {
                    cell.endBatch();
                } catch (RuntimeException failure) {
                    if (firstFailure == null) firstFailure = failure;
                    else if (firstFailure != failure) firstFailure.addSuppressed(failure);
                }
            }
            if (directWrite || firstFailure != null) grid.getStorageService().invalidateCache();
            if (firstFailure != null) throw firstFailure;
        }
    }

    private static BigNumber insertExact(DysonStorageCellInventory cell, AEItemKey key,
                                         BigNumber amount, boolean simulate) {
        try {
            return cell.insertExact(key.getId(), DysonStorageAmount.fromLedger(amount), simulate).exactNumber();
        } catch (DysonCellStorage.InsertBeforeWriteException failure) {
            return new BigNumber(0);
        }
    }

    private static BigNumber insertFinite(IGrid grid, MEStorage inventory, AEItemKey key, IActionSource source,
                                          BigNumber amount, boolean simulate) {
        long finite = amount.quoteChunk(Long.MAX_VALUE);
        if (finite <= 0) return new BigNumber(0);
        return BigNumber.valueOf(simulate ? inventory.insert(key, finite, Actionable.SIMULATE, source)
                : StorageHelper.poweredInsert(grid.getEnergyService(), inventory, key, finite, source));
    }

    private static AE2WirelessTargetResolver.Target target(BiologicalHubBlockEntity hub) {
        if (!(hub.getLevel() instanceof ServerLevel level) || !hub.canOperate()) return null;
        var controller = hub.jointController();
        var local = controller == null ? null
                : AE2WirelessTargetResolver.resolveNetwork(level, controller.getBlockPos());
        if (local == null) local = AE2WirelessTargetResolver.resolveNetwork(level, hub.getBlockPos());
        if (!AE2WirelessTargetResolver.usable(local) || local.grid() == null) return null;
        var settings = hub.getAE2ExportSettings();
        if (settings.hasTarget()) {
            if (!settings.targetDimension().equals(level.dimension().location().toString())) return null;
            var anchor = AE2WirelessTargetResolver.inspect(level, BlockPos.of(settings.targetPosition()));
            if (!AE2WirelessTargetResolver.usable(anchor) || anchor.grid() != local.grid()) return null;
        }
        return local;
    }
}
