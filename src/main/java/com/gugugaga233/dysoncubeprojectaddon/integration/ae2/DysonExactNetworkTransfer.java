package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.config.Actionable;
import appeng.api.config.OperationMode;
import appeng.api.networking.IGrid;
import appeng.api.networking.energy.IEnergyService;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.api.storage.MEStorage;
import appeng.api.storage.IStorageProvider;
import appeng.api.storage.StorageHelper;
import appeng.api.storage.cells.StorageCell;
import appeng.parts.storagebus.StorageBusPart;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.CosmicMiningHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.MiningFluidOutputPortBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.MiningItemOutputPortBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.OreProcessingHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.AbsoluteMiningInventory;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Comparator;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import sonar.fluxnetworks.api.energy.BigNumber;

public final class DysonExactNetworkTransfer {
    private static final Runnable NOOP = () -> {
    };

    private DysonExactNetworkTransfer() {
    }

    static PortTransfer transferPortCell(TickContext context, DysonCellStorage cell,
                                                OperationMode operation,
                                                IEnergyService energy, IActionSource actionSource) {
        boolean changed = operation == OperationMode.FILL
                ? fillCellFromNetwork(context, cell, energy, actionSource)
                : emptyCellToNetwork(context, cell, energy, actionSource);
        return new PortTransfer(true, changed);
    }

    public static PortTransfer transferNativePortCell(TickContext context, StorageCell cell,
                                                      OperationMode operation,
                                                      IEnergyService energy, IActionSource actionSource) {
        if (!(cell instanceof DysonStorageCellInventory dysonCell)) {
            return new PortTransfer(false, false);
        }
        return transferPortCell(context, dysonCell, operation, energy, actionSource);
    }

    public record PortTransfer(boolean handled, boolean changed) {
    }

    static List<MountedStorage> batchStorages(IGrid grid) {
        List<MountedStorage> result = new ArrayList<>();
        Set<IStorageProvider> providers = Collections.newSetFromMap(new IdentityHashMap<>());
        Set<MEStorage> storages = Collections.newSetFromMap(new IdentityHashMap<>());
        for (var node : grid.getNodes()) {
            if (!node.isActive() || node.getGrid() != grid) continue;
            IStorageProvider provider = node.getService(IStorageProvider.class);
            if (provider == null || !providers.add(provider)) continue;
            provider.mountInventories((storage, priority) -> {
                if (storage != null && storages.add(storage)) {
                    result.add(new MountedStorage(storage, priority));
                }
            });
        }
        result.sort(Comparator.comparingInt(MountedStorage::priority).reversed());
        return List.copyOf(result);
    }

    record MountedStorage(MEStorage storage, int priority) {
    }

    static boolean fillCellFromNetwork(TickContext context, DysonCellStorage destination,
                                       IEnergyService energy, IActionSource actionSource) {
        IGrid grid = context.grid;
        boolean changed = false;
        destination.beginBatch();
        try {
            DysonStorageCellInventory excluded = destination instanceof DysonStorageCellInventory exact
                    ? exact : null;
            for (ExactSource source : context.sources(destination.kind())) {
                if (excluded != null && source.cell() == excluded) continue;
                boolean sourceChanged = false;
                source.beginBatch().run();
                try {
                    for (ExactStack entry : source.entries()) {
                        if (source.mount() != null && !canTransferMounted(
                                source.mount(), entry.id(), entry.amount(), true, actionSource)) continue;
                        BigNumber transferred = transferExact(
                                source, destination, entry.id(), entry.amount());
                        if (transferred.signum() > 0) {
                            sourceChanged = true;
                            changed = true;
                        }
                    }
                    if (sourceChanged) source.changed().run();
                } finally {
                    source.endBatch().run();
                }
            }
            changed |= fillFromNormalNetwork(grid, destination, energy, actionSource);
        } finally {
            destination.endBatch();
        }
        if (changed) grid.getStorageService().invalidateCache();
        return changed;
    }

    static boolean emptyCellToNetwork(TickContext context, DysonCellStorage source,
                                      IEnergyService energy, IActionSource actionSource) {
        IGrid grid = context.grid;
        List<DysonStorageCellInventory> destinations = findDysonNetworkCells(
                context, source.kind(), source instanceof DysonStorageCellInventory exact ? exact : null);

        boolean changed = false;
        source.beginBatch();
        destinations.forEach(DysonStorageCellInventory::beginBatch);
        try {
            for (DysonStorageCellInventory.ExactEntry entry : source.exactEntries()) {
                BigNumber remaining = entry.amount().deepCopy();
                for (DysonNetworkBatchSources.Cell destination : context.mountedCells(source.kind())) {
                    if (remaining.signum() <= 0) break;
                    if (destination.inventory() == source || !canTransferMounted(
                            destination, entry.id(), remaining, false, actionSource)) continue;
                    BigNumber transferred = transferExact(
                            source, destination.inventory(), entry.id(), remaining);
                    remaining.subtract(transferred.deepCopy());
                    changed |= transferred.signum() > 0;
                }
            }
            changed |= emptyToNormalNetwork(grid, source, energy, actionSource);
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
        boolean changed = false;

        for (Object2LongMap.Entry<AEKey> entry : cached) {
            AEKey key = entry.getKey();
            ResourceLocation id = matchingId(key, destination.kind());
            long available = entry.getLongValue();
            if (id == null || available <= 0) continue;
            if (destination.insertExact(id, BigNumber.valueOf(available), true).signum() <= 0) continue;

            long extracted = StorageHelper.poweredExtraction(
                    energy, network, key, available, actionSource);
            if (extracted <= 0) continue;
            long inserted = 0L;
            try {
                inserted = destination.insertExact(id, BigNumber.valueOf(extracted), false).quoteChunk(extracted);
            } finally {
                long unaccepted = extracted - inserted;
                if (unaccepted > 0L && network.insert(key, unaccepted, Actionable.MODULATE,
                        actionSource) < unaccepted) {
                    throw new IllegalStateException("Finite ME transfer could not restore its unaccepted amount");
                }
            }
            changed |= inserted > 0L;
        }
        return changed;
    }

    private static boolean emptyToNormalNetwork(IGrid grid,
                                                 DysonCellStorage source,
                                                IEnergyService energy,
                                                IActionSource actionSource) {
        MEStorage network = grid.getStorageService().getInventory();
        boolean changed = false;

        for (DysonStorageCellInventory.ExactEntry entry : source.exactEntries()) {
            AEKey key = keyFor(entry.id(), source.kind());
            if (key == null) continue;

            BigNumber available = source.extractExact(entry.id(), entry.amount(), true);
            long requested = finiteNetworkRequest(available);
            if (requested <= 0) continue;
            long accepted = network.insert(key, requested, Actionable.SIMULATE, actionSource);
            if (accepted <= 0) continue;

            BigNumber extractedExact = source.extractExact(
                    entry.id(), BigNumber.valueOf(accepted), false);
            long extracted = extractedExact.quoteChunk(accepted);
            if (extracted <= 0) continue;
            long inserted = 0L;
            try {
                inserted = Math.max(0L, Math.min(extracted, StorageHelper.poweredInsert(
                        energy, network, key, extracted, actionSource)));
            } finally {
                if (inserted < extracted) {
                    BigNumber unaccepted = BigNumber.valueOf(extracted - inserted);
                    if (source.insertExact(entry.id(), unaccepted, false).compareTo(unaccepted) < 0) {
                        throw new IllegalStateException("Finite ME output could not restore its unaccepted amount");
                    }
                }
            }
            changed |= inserted > 0;
        }
        return changed;
    }

    static BigNumber transferToDysonNetwork(DysonCellStorage source,
                                            List<DysonStorageCellInventory> destinations,
                                            ResourceLocation id, BigNumber requested) {
        BigNumber remaining = requested == null ? new BigNumber(0L) : requested.deepCopy();
        BigNumber transferredTotal = new BigNumber(0L);
        for (DysonStorageCellInventory destination : destinations) {
            if (remaining.signum() <= 0) break;
            BigNumber transferred = transferExact(source, destination, id, remaining);
            if (transferred.signum() <= 0) continue;
            transferredTotal.add(transferred.deepCopy());
            remaining.subtract(transferred.deepCopy());
        }
        return transferredTotal;
    }

    private static boolean canTransferMounted(DysonNetworkBatchSources.Cell mount,
                                               ResourceLocation id, BigNumber amount,
                                               boolean extract, IActionSource actionSource) {
        AEKey key = keyFor(id, mount.inventory().kind());
        return key != null && DysonBatchStorageAccess.canTransfer(
                mount, key, CraftingQuantity.from(amount), extract, actionSource);
    }

    static long finiteNetworkRequest(BigNumber available) {
        if (available == null || available.signum() <= 0) return 0L;
        long requested = available.quoteChunk(MiningPortMEStorage.OPERATIONAL_WINDOW);
        return requested > 0 && BigNumber.isWithinPrecision(available, BigNumber.valueOf(requested))
                ? requested : 0L;
    }

    static BigNumber transferExact(DysonCellStorage source, DysonCellStorage destination,
                                   ResourceLocation id, BigNumber requested) {
        return transferExact(source::extractExactForDysonTransfer, source::insertExact,
                destination, id, requested);
    }

    private static BigNumber transferExact(ExactSource source, DysonCellStorage destination,
                                           ResourceLocation id, BigNumber requested) {
        return transferExact((resource, maximum, simulate) -> source.extract(resource, maximum),
                (resource, amount, simulate) -> source.restore(resource, amount),
                destination, id, requested);
    }

    private static BigNumber transferExact(ExactExtractor extractor, ExactInserter refund,
                                           DysonCellStorage destination, ResourceLocation id,
                                           BigNumber requested) {
        if (id == null || requested == null || requested.signum() <= 0) return new BigNumber(0L);
        BigNumber accepted = destination.insertExact(id, requested, true);
        if (accepted.signum() <= 0) return new BigNumber(0L);

        BigNumber extracted = extractor.extract(id, accepted, false);
        if (extracted.signum() <= 0) return new BigNumber(0L);

        if (extracted.compareTo(accepted) > 0) {
            BigNumber excess = extracted.deepCopy().subtract(accepted.deepCopy());
            BigNumber refunded = refund.insert(id, excess, false);
            if (refunded.compareTo(excess) < 0) {
                throw new IllegalStateException("Exact ME transfer could not restore its excess debit");
            }
            extracted = accepted.deepCopy();
        }

        BigNumber inserted = new BigNumber(0L);
        try {
            inserted = destination.insertExact(id, extracted, false);
            if (inserted.compareTo(extracted) > 0) inserted = extracted.deepCopy();
            return inserted;
        } finally {
            if (inserted.compareTo(extracted) < 0) {
                BigNumber unaccepted = extracted.deepCopy().subtract(inserted.deepCopy());
                BigNumber refunded = refund.insert(id, unaccepted, false);
                if (refunded.compareTo(unaccepted) < 0) {
                    throw new IllegalStateException("Exact ME transfer could not restore its unaccepted amount");
                }
            }
        }
    }

    static ResourceLocation matchingId(AEKey key, DysonStorageCellInventory.Kind kind) {
        return DysonStorageKeyResolver.id(key, kind);
    }

    private static AEKey keyFor(ResourceLocation id, DysonStorageCellInventory.Kind kind) {
        return DysonStorageKeyResolver.key(id, kind);
    }

    private static List<ExactSource> findSources(TickContext context,
                                                  DysonStorageCellInventory.Kind kind) {
        List<ExactSource> result = new ArrayList<>();
        Set<AbsoluteMiningInventory> seenLedgers = Collections.newSetFromMap(new IdentityHashMap<>());

        for (StorageBusPart bus : context.storageBuses()) {
            BlockEntity busBlock = bus.getBlockEntity();
            if (busBlock == null || bus.getSide() == null || busBlock.getLevel() == null) continue;
            BlockEntity target = busBlock.getLevel().getBlockEntity(
                    busBlock.getBlockPos().relative(bus.getSide()));
            if (kind == DysonStorageCellInventory.Kind.ITEM
                    && target instanceof MiningItemOutputPortBlockEntity port) {
                CosmicMiningHubBlockEntity hub = port.findHub();
                if (hub != null && hub.isActiveHub()) addLedgerSource(result, seenLedgers,
                        hub.getAbsoluteMiningInventory(), kind, hub::markExternalOutputChanged);
            } else if (kind == DysonStorageCellInventory.Kind.FLUID
                    && target instanceof MiningFluidOutputPortBlockEntity port) {
                CosmicMiningHubBlockEntity hub = port.findHub();
                if (hub != null && hub.isActiveHub()) addLedgerSource(result, seenLedgers,
                        hub.getAbsoluteMiningInventory(), kind, hub::markExternalOutputChanged);
            } else if (kind == DysonStorageCellInventory.Kind.ITEM
                    && target instanceof OreProcessingHubBlockEntity hub) {
                if (!hub.isActiveHub()) continue;
                addLedgerSource(result, seenLedgers, hub.getProductInventory(), kind,
                        hub::markExternalOutputChanged);
            }
        }

        for (DysonNetworkBatchSources.Cell mount : context.mountedCells(kind)) {
            DysonStorageCellInventory cell = mount.inventory();
            result.add(new ExactSource(
                    () -> cell.exactEntries().stream()
                            .map(entry -> new ExactStack(entry.id(), entry.amount())).toList(),
                    cell::extractExactForDysonTransfer,
                    cell::insertExact,
                    cell::beginBatch, NOOP, cell::endBatch, cell, mount));
        }
        return result;
    }

    private static void addLedgerSource(List<ExactSource> result,
                                        Set<AbsoluteMiningInventory> seen,
                                        AbsoluteMiningInventory ledger,
                                        DysonStorageCellInventory.Kind kind,
                                        Runnable changed) {
        if (!seen.add(ledger)) return;
        boolean itemKind = kind == DysonStorageCellInventory.Kind.ITEM;
        result.add(new ExactSource(
                () -> (itemKind ? ledger.itemEntries() : ledger.fluidEntries()).stream()
                        .map(entry -> new ExactStack(entry.id(), entry.amount()))
                        .filter(entry -> entry.amount().signum() > 0)
                        .toList(),
                (id, maximum, simulate) -> kind == DysonStorageCellInventory.Kind.ITEM
                        ? extractLedgerExact(ledger, id, maximum, simulate, itemKind)
                        : extractLedgerExact(ledger, id, maximum, simulate, false),
                (id, amount, simulate) -> {
                    if (simulate) return amount.deepCopy();
                    if (itemKind) {
                        Item item = BuiltInRegistries.ITEM.getOptional(id).orElse(null);
                        if (item == null) return new BigNumber(0L);
                        ledger.addItem(new net.minecraft.world.item.ItemStack(item), amount);
                    } else {
                        Fluid fluid = BuiltInRegistries.FLUID.getOptional(id).orElse(null);
                        if (fluid == null || fluid == Fluids.EMPTY) return new BigNumber(0L);
                        ledger.addFluid(new net.neoforged.neoforge.fluids.FluidStack(fluid, 1), amount);
                    }
                    return amount.deepCopy();
                },
                NOOP, changed, NOOP, null, null));
    }

    private static BigNumber extractLedgerExact(AbsoluteMiningInventory ledger,
                                                ResourceLocation id,
                                                BigNumber maximum,
                                                boolean simulate,
                                                boolean itemKind) {
        BigNumber before = itemKind ? ledger.getItemAmount(id) : ledger.getFluidAmount(id);
        BigNumber reported = itemKind
                ? ledger.extractItemExact(id, maximum, simulate)
                : ledger.extractFluidExact(id, maximum, simulate);
        if (simulate || reported.signum() <= 0) return reported;

        BigNumber after = itemKind ? ledger.getItemAmount(id) : ledger.getFluidAmount(id);
        if (after.compareTo(before) >= 0) return new BigNumber(0L);
        return before.deepCopy().subtract(after.deepCopy());
    }

    private static List<DysonStorageCellInventory> findDysonNetworkCells(
            TickContext context,
            DysonStorageCellInventory.Kind kind,
            DysonStorageCellInventory excluded) {
        return context.driveCells(kind).stream()
                .filter(cell -> cell != excluded)
                .toList();
    }

    private record ExactStack(ResourceLocation id, BigNumber amount) {
    }

    @FunctionalInterface
    private interface Entries {
        List<ExactStack> get();
    }

    @FunctionalInterface
    private interface Extractor {
        BigNumber extract(ResourceLocation id, BigNumber maximum, boolean simulate);
    }

    @FunctionalInterface
    private interface ExactExtractor {
        BigNumber extract(ResourceLocation id, BigNumber maximum, boolean simulate);
    }

    @FunctionalInterface
    private interface ExactInserter {
        BigNumber insert(ResourceLocation id, BigNumber amount, boolean simulate);
    }

    private record ExactSource(Entries entriesSupplier, Extractor extractor,
                               ExactInserter inserter, Runnable beginBatch,
                               Runnable changed, Runnable endBatch,
                               DysonStorageCellInventory cell, DysonNetworkBatchSources.Cell mount) {
        List<ExactStack> entries() {
            return entriesSupplier.get();
        }

        BigNumber extract(ResourceLocation id, BigNumber maximum) {
            return extractor.extract(id, maximum, false);
        }

        BigNumber restore(ResourceLocation id, BigNumber amount, boolean simulate) {
            return inserter.insert(id, amount, simulate);
        }

        BigNumber restore(ResourceLocation id, BigNumber amount) {
            return restore(id, amount, false);
        }
    }

    public static final class TickContext {
        private final IGrid grid;
        private final Map<DysonStorageCellInventory.Kind, List<ExactSource>> sources =
                new EnumMap<>(DysonStorageCellInventory.Kind.class);
        private final Map<DysonStorageCellInventory.Kind, List<DysonStorageCellInventory>> driveCells =
                new EnumMap<>(DysonStorageCellInventory.Kind.class);
        private final Map<DysonStorageCellInventory.Kind, List<DysonNetworkBatchSources.Cell>> mountedCells =
                new EnumMap<>(DysonStorageCellInventory.Kind.class);
        private List<MountedStorage> mountedStorages;
        private List<StorageBusPart> storageBuses;

        public TickContext(IGrid grid) {
            this.grid = grid;
        }

        List<ExactSource> sources(DysonStorageCellInventory.Kind kind) {
            return sources.computeIfAbsent(kind, ignored -> findSources(this, kind));
        }

        List<DysonStorageCellInventory> driveCells(DysonStorageCellInventory.Kind kind) {
            return driveCells.computeIfAbsent(kind, requestedKind -> {
                List<DysonStorageCellInventory> result = new ArrayList<>();
                Set<DysonStorageCellInventory> seen =
                        Collections.newSetFromMap(new IdentityHashMap<>());
                for (DysonNetworkBatchSources.Cell mount : mountedCells(requestedKind)) {
                    DysonStorageCellInventory cell = mount.inventory();
                    if (seen.add(cell)) {
                        result.add(cell);
                    }
                }
                return List.copyOf(result);
            });
        }

        List<DysonNetworkBatchSources.Cell> mountedCells(DysonStorageCellInventory.Kind kind) {
            return mountedCells.computeIfAbsent(kind, requestedKind -> {
                if (mountedStorages == null) mountedStorages = batchStorages(grid);
                List<DysonNetworkBatchSources.Cell> result = new ArrayList<>();
                for (MountedStorage mount : mountedStorages) {
                    DysonStorageCellInventory cell =
                            DysonBatchStorageAccess.exactInventory(mount.storage());
                    if (cell != null && cell.kind() == requestedKind) {
                        result.add(new DysonNetworkBatchSources.Cell(cell, mount.storage(), mount.priority()));
                    }
                }
                return List.copyOf(result);
            });
        }

        List<StorageBusPart> storageBuses() {
            if (storageBuses == null) {
                storageBuses = List.copyOf(grid.getActiveMachines(StorageBusPart.class));
            }
            return storageBuses;
        }

    }
}
