package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.config.Actionable;
import appeng.api.networking.IGrid;
import appeng.api.networking.energy.IEnergyService;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.api.storage.MEStorage;
import appeng.api.storage.StorageHelper;
import appeng.api.storage.cells.StorageCell;
import appeng.blockentity.storage.DriveBlockEntity;
import appeng.parts.storagebus.StorageBusPart;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.CosmicMiningHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.MiningFluidOutputPortBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.MiningItemOutputPortBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.OreProcessingHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.AbsoluteMiningInventory;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.BigNumber;

final class DysonExactNetworkTransfer {
    private static final int MAX_NORMAL_KEYS_PER_TICK = 256;
    private static final Runnable NOOP = () -> {
    };

    private DysonExactNetworkTransfer() {
    }

    static boolean fillCellFromNetwork(IGrid grid, DysonCellStorage destination,
                                       IEnergyService energy, IActionSource actionSource) {
        boolean changed = false;
        destination.beginBatch();
        try {
            for (ExactSource source : findSources(grid, destination.kind(),
                    destination instanceof DysonStorageCellInventory exact ? exact : null)) {
                changed |= fillFromExactSource(source, destination);
            }
            changed |= fillFromNormalNetwork(grid, destination, energy, DysonTransferActionSource.wrap(actionSource));
        } finally {
            destination.endBatch();
        }
        if (changed) grid.getStorageService().invalidateCache();
        return changed;
    }

    static boolean fillFromExactSource(ExactSource source, DysonCellStorage destination) {
        boolean changed = false;
        source.beginBatch().run();
        try {
            for (ExactStack entry : source.entries()) {
                DysonStorageAmount requested = destination.isBulk()
                        ? entry.amount() : capExactTransfer(entry.amount());
                DysonStorageAmount moved = transferExact(source.extractor(), source.restorer(),
                        destination, entry.id(), requested);
                changed |= !moved.isZero();
            }
        } finally {
            try {
                if (changed) source.changed().run();
            } finally {
                source.endBatch().run();
            }
        }
        return changed;
    }

    static boolean emptyCellToNetwork(IGrid grid, DysonCellStorage source,
                                      IEnergyService energy, IActionSource actionSource) {
        List<DysonStorageCellInventory> destinations = findDysonDriveCells(
                grid, source.kind(), source instanceof DysonStorageCellInventory exact ? exact : null);

        boolean changed = false;
        source.beginBatch();
        destinations.forEach(DysonStorageCellInventory::beginBatch);
        try {
            for (DysonStorageCellInventory.ExactEntry entry : source.exactEntries()) {
                DysonStorageAmount remaining = source.isBulk()
                        ? entry.amount() : capExactTransfer(entry.amount());
                for (DysonStorageCellInventory destination : destinations) {
                    DysonStorageAmount moved = transferExact(source, destination, entry.id(), remaining);
                    if (moved.isZero()) continue;
                    remaining = remaining.subtract(moved);
                    changed = true;
                    if (remaining.isZero()) break;
                }
            }
            changed |= emptyToNormalNetwork(grid, source, energy, DysonTransferActionSource.wrap(actionSource));
        } finally {
            destinations.forEach(DysonStorageCellInventory::endBatch);
            source.endBatch();
        }
        if (changed) grid.getStorageService().invalidateCache();
        return changed;
    }

    private static boolean fillFromNormalNetwork(IGrid grid,
                                                 DysonCellStorage destination,
                                                 IEnergyService energy,
                                                 IActionSource actionSource) {
        MEStorage network = grid.getStorageService().getInventory();
        KeyCounter cached = grid.getStorageService().getCachedInventory();
        int keysRemaining = MAX_NORMAL_KEYS_PER_TICK;
        boolean changed = false;

        for (Object2LongMap.Entry<AEKey> entry : cached) {
            if (keysRemaining-- <= 0) break;
            AEKey key = entry.getKey();
            ResourceLocation id = matchingId(key, destination.kind());
            long available = entry.getLongValue();
            if (id == null || available <= 0) continue;
            long accepted = destination.insertExact(id, DysonStorageAmount.finite(available), true).quote(available);
            if (accepted <= 0) continue;

            long extracted = StorageHelper.poweredExtraction(
                    energy, network, key, accepted, actionSource);
            if (extracted <= 0) continue;
            long inserted;
            try {
                inserted = destination.insertExact(id, DysonStorageAmount.finite(extracted), false).quote(extracted);
            } catch (DysonCellStorage.InsertBeforeWriteException failure) {
                try {
                    restoreNetwork(network, key, extracted, actionSource);
                } catch (RuntimeException refundFailure) {
                    failure.addSuppressed(refundFailure);
                }
                throw failure;
            }
            restoreNetwork(network, key, extracted - inserted, actionSource);
            changed |= inserted > 0;
        }
        return changed;
    }

    private static void restoreNetwork(MEStorage network, AEKey key, long amount, IActionSource actionSource) {
        if (amount > 0 && network.insert(key, amount, Actionable.MODULATE, actionSource) < amount) {
            throw new IllegalStateException("Finite ME transfer could not restore its unaccepted amount for " + key);
        }
    }

    private static boolean emptyToNormalNetwork(IGrid grid,
                                                 DysonCellStorage source,
                                                IEnergyService energy,
                                                IActionSource actionSource) {
        MEStorage network = grid.getStorageService().getInventory();
        int keysRemaining = MAX_NORMAL_KEYS_PER_TICK;
        boolean changed = false;

        for (DysonStorageCellInventory.ExactEntry entry : source.exactEntries()) {
            if (keysRemaining-- <= 0) break;
            AEKey key = keyFor(entry.id(), source.kind());
            if (key == null) continue;

            long requested = source.extractExact(entry.id(), DysonStorageAmount.finite(Long.MAX_VALUE), true)
                    .quote(Long.MAX_VALUE);
            if (requested <= 0) continue;
            long accepted = Math.min(requested, network.insert(key, requested, Actionable.SIMULATE, actionSource));
            if (accepted <= 0) continue;

            DysonStorageAmount extractedExact = source.extractExact(
                    entry.id(), DysonStorageAmount.finite(accepted), false);
            long extracted = extractedExact.quote(accepted);
            if (extracted <= 0) continue;
            long inserted = Math.max(0L, Math.min(extracted, StorageHelper.poweredInsert(
                    energy, network, key, extracted, actionSource)));
            restoreCell(source, entry.id(), DysonStorageAmount.finite(extracted - inserted));
            changed |= inserted > 0;
        }
        return changed;
    }

    private static void restoreCell(DysonCellStorage cell, ResourceLocation id, DysonStorageAmount amount) {
        if (!amount.isZero() && cell.insertExact(id, amount, false).compareTo(amount) < 0) {
            throw new IllegalStateException("Dyson cell could not restore its unaccepted amount for " + id);
        }
    }

    static DysonStorageAmount transferExact(DysonCellStorage source, DysonCellStorage destination,
                                            ResourceLocation id, DysonStorageAmount requested) {
        return transferExact((key, amount) -> source.extractExact(key, amount, false),
                (key, amount) -> restoreCell(source, key, amount), destination, id, requested);
    }

    static DysonStorageAmount transferLedgerEntry(AbsoluteMiningInventory source, boolean item,
                                                 DysonCellStorage destination, ResourceLocation id,
                                                 BigNumber requested) {
        if ((destination.kind() == DysonStorageCellInventory.Kind.ITEM) != item) return DysonStorageAmount.ZERO;
        return transferExact((key, amount) -> extractLedger(source, item, key, amount),
                (key, amount) -> restoreLedger(source, item, key, amount),
                destination, id, DysonStorageAmount.fromLedger(requested));
    }

    private static DysonStorageAmount transferExact(ExactDebit debit, ExactRefund refund,
                                                  DysonCellStorage destination, ResourceLocation id,
                                                  DysonStorageAmount requested) {
        if (requested.isZero()) return requested;
        DysonStorageAmount accepted = min(destination.insertExact(id, requested, true), requested);
        if (accepted.isZero()) return accepted;
        DysonStorageAmount extracted = debit.extract(id, accepted);
        if (extracted.isZero()) return extracted;
        if (extracted.compareTo(accepted) > 0) {
            refund.restore(id, extracted.subtract(accepted));
            extracted = accepted;
        }

        DysonStorageAmount inserted;
        try {
            inserted = min(destination.insertExact(id, extracted, false), extracted);
        } catch (DysonCellStorage.InsertBeforeWriteException failure) {
            try {
                refund.restore(id, extracted);
            } catch (RuntimeException refundFailure) {
                failure.addSuppressed(refundFailure);
            }
            throw failure;
        }
        if (inserted.compareTo(extracted) < 0) {
            refund.restore(id, extracted.subtract(inserted));
        }
        return inserted;
    }

    private static DysonStorageAmount min(DysonStorageAmount first, DysonStorageAmount second) {
        return first.compareTo(second) <= 0 ? first : second;
    }

    private static DysonStorageAmount capExactTransfer(DysonStorageAmount amount) {
        return amount.quote(Long.MAX_VALUE) == Long.MAX_VALUE
                ? DysonStorageAmount.finite(Long.MAX_VALUE) : amount;
    }

    private static ResourceLocation matchingId(AEKey key, DysonStorageCellInventory.Kind kind) {
        return DysonStorageCellInventory.keyId(key, kind);
    }

    private static AEKey keyFor(ResourceLocation id, DysonStorageCellInventory.Kind kind) {
        if (kind == DysonStorageCellInventory.Kind.ITEM) {
            return BatchItemIdentity.resolve(id);
        }
        Fluid fluid = BuiltInRegistries.FLUID.getOptional(id).orElse(null);
        return fluid == null || fluid == Fluids.EMPTY ? null : AEFluidKey.of(fluid);
    }

    private static List<ExactSource> findSources(IGrid grid,
                                                  DysonStorageCellInventory.Kind kind,
                                                  DysonStorageCellInventory excluded) {
        List<ExactSource> result = new ArrayList<>();
        Set<AbsoluteMiningInventory> seenLedgers = Collections.newSetFromMap(new IdentityHashMap<>());

        if (kind == DysonStorageCellInventory.Kind.ITEM) {
            for (MiningItemOutputPortBlockEntity port : grid.getActiveMachines(MiningItemOutputPortBlockEntity.class)) {
                CosmicMiningHubBlockEntity hub = port.findHub();
                if (hub != null) addLedgerSource(result, seenLedgers,
                        hub.getAbsoluteMiningInventory(), kind, hub::markExternalOutputChanged);
            }
            for (OreProcessingHubBlockEntity hub : grid.getActiveMachines(OreProcessingHubBlockEntity.class)) {
                addLedgerSource(result, seenLedgers, hub.getProductInventory(), kind, hub::markExternalOutputChanged);
            }
        } else {
            for (MiningFluidOutputPortBlockEntity port : grid.getActiveMachines(MiningFluidOutputPortBlockEntity.class)) {
                CosmicMiningHubBlockEntity hub = port.findHub();
                if (hub != null) addLedgerSource(result, seenLedgers,
                        hub.getAbsoluteMiningInventory(), kind, hub::markExternalOutputChanged);
            }
        }

        for (StorageBusPart bus : grid.getActiveMachines(StorageBusPart.class)) {
            BlockEntity busBlock = bus.getBlockEntity();
            if (busBlock == null || bus.getSide() == null || busBlock.getLevel() == null) continue;
            BlockEntity target = busBlock.getLevel().getBlockEntity(
                    busBlock.getBlockPos().relative(bus.getSide()));
            if (kind == DysonStorageCellInventory.Kind.ITEM
                    && target instanceof MiningItemOutputPortBlockEntity port) {
                CosmicMiningHubBlockEntity hub = port.findHub();
                if (hub != null) addLedgerSource(result, seenLedgers,
                        hub.getAbsoluteMiningInventory(), kind, hub::markExternalOutputChanged);
            } else if (kind == DysonStorageCellInventory.Kind.FLUID
                    && target instanceof MiningFluidOutputPortBlockEntity port) {
                CosmicMiningHubBlockEntity hub = port.findHub();
                if (hub != null) addLedgerSource(result, seenLedgers,
                        hub.getAbsoluteMiningInventory(), kind, hub::markExternalOutputChanged);
            } else if (kind == DysonStorageCellInventory.Kind.ITEM
                    && target instanceof OreProcessingHubBlockEntity hub) {
                addLedgerSource(result, seenLedgers, hub.getProductInventory(), kind,
                        hub::markExternalOutputChanged);
            }
        }

        for (DysonStorageCellInventory cell : findDysonDriveCells(grid, kind, excluded)) {
            result.add(new ExactSource(
                    () -> cell.exactEntries().stream()
                            .map(entry -> new ExactStack(entry.id(), entry.amount())).toList(),
                    (id, amount) -> cell.extractExact(id, amount, false),
                    (id, amount) -> restoreCell(cell, id, amount),
                    cell::beginBatch, NOOP, cell::endBatch));
        }
        return result;
    }

    private static void addLedgerSource(List<ExactSource> result,
                                        Set<AbsoluteMiningInventory> seen,
                                        AbsoluteMiningInventory ledger,
                                        DysonStorageCellInventory.Kind kind,
                                        Runnable changed) {
        if (!seen.add(ledger)) return;
        result.add(ledgerSource(ledger, kind, changed));
    }

    static ExactSource ledgerSource(AbsoluteMiningInventory ledger, DysonStorageCellInventory.Kind kind,
                                   Runnable changed) {
        boolean itemKind = kind == DysonStorageCellInventory.Kind.ITEM;
        return new ExactSource(
                () -> (itemKind ? ledger.itemEntries() : ledger.fluidEntries()).stream()
                        .map(entry -> new ExactStack(entry.id(), DysonStorageAmount.fromLedger(entry.amount())))
                        .filter(entry -> !entry.amount().isZero())
                        .toList(),
                (id, maximum) -> extractLedger(ledger, itemKind, id, maximum),
                (id, amount) -> restoreLedger(ledger, itemKind, id, amount),
                NOOP, changed, NOOP);
    }

    private static void restoreLedger(AbsoluteMiningInventory ledger, boolean itemKind, ResourceLocation id,
                                      DysonStorageAmount amount) {
        BigNumber refund = amount.exactNumber();
        if (refund == null || !ledger.restoreMeasured(id, itemKind, refund)) {
            throw new IllegalStateException("Dyson mining ledger could not restore its unaccepted amount for " + id);
        }
    }

    private static DysonStorageAmount extractLedger(AbsoluteMiningInventory ledger, boolean itemKind,
                                                    ResourceLocation id, DysonStorageAmount requested) {
        BigNumber measuredRequest = requested.exactNumber();
        return measuredRequest != null && ledger.extractMeasured(id, itemKind, measuredRequest)
                ? requested : DysonStorageAmount.ZERO;
    }

    private static List<DysonStorageCellInventory> findDysonDriveCells(
            IGrid grid,
            DysonStorageCellInventory.Kind kind,
            DysonStorageCellInventory excluded) {
        List<DysonStorageCellInventory> result = new ArrayList<>();
        Set<StorageCell> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (DriveBlockEntity drive : grid.getActiveMachines(DriveBlockEntity.class)) {
            for (int slot = 0; slot < drive.getCellCount(); slot++) {
                StorageCell cell = drive.getOriginalCellInventory(slot);
                if (cell instanceof DysonStorageCellInventory dysonCell
                        && dysonCell != excluded
                        && dysonCell.kind() == kind
                        && seen.add(cell)) {
                    result.add(dysonCell);
                }
            }
        }
        return result;
    }

    private record ExactStack(ResourceLocation id, DysonStorageAmount amount) {
    }

    @FunctionalInterface
    private interface Entries {
        List<ExactStack> get();
    }

    @FunctionalInterface
    private interface ExactDebit {
        DysonStorageAmount extract(ResourceLocation id, DysonStorageAmount maximum);
    }

    @FunctionalInterface
    private interface ExactRefund {
        void restore(ResourceLocation id, DysonStorageAmount amount);
    }

    record ExactSource(Entries entriesSupplier, ExactDebit extractor, ExactRefund restorer,
                       Runnable beginBatch, Runnable changed, Runnable endBatch) {
        List<ExactStack> entries() {
            return entriesSupplier.get();
        }
    }
}
