package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.networking.security.IActionSource;
import appeng.api.networking.IGrid;
import appeng.api.stacks.AEKey;
import appeng.api.storage.MEStorage;
import appeng.api.storage.StorageHelper;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2lt.AE2LightningResourceKeys;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.CosmicMiningHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.AbsoluteMiningInventory;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingExportSettings;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetaryLightningResource;
import java.util.function.LongConsumer;
import java.util.function.LongUnaryOperator;
import java.util.function.Function;
import java.util.function.Consumer;
import java.util.List;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.function.Supplier;
import java.util.function.ToLongFunction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.fluids.FluidStack;
import net.minecraft.world.level.material.Fluids;
import sonar.fluxnetworks.api.energy.BigNumber;

final class MiningHubAE2WirelessOutput {
    private MiningHubAE2WirelessOutput() {
    }

    static boolean isConnected(CosmicMiningHubBlockEntity hub) {
        return target(hub) != null;
    }

    static void push(CosmicMiningHubBlockEntity hub) {
        AE2WirelessTargetResolver.Target target = target(hub);
        if (target == null) return;
        var network = target.grid().getStorageService().getInventory();
        if (network == null) return;
        OreProcessingExportSettings settings = hub.getAE2ExportSettings();
        var mounts = DysonExactNetworkTransfer.batchStorages(target.grid());
        var destinations = selectedDestinations(settings,
                () -> AE2ExportStorageTargets.destinations(target.grid(), mounts));
        IActionSource actionSource = IActionSource.ofMachine(() -> target.node());
        boolean changed;
        try {
            changed = withBatchedExactStorages(mounts, () -> pushEntries(
                    hub, settings, target.grid(), network, destinations, mounts, actionSource));
        } catch (RuntimeException | Error failure) {
            notifyOutputChanged(failure, hub::markExternalOutputChanged,
                    () -> target.grid().getStorageService().invalidateCache());
            throw failure;
        }
        if (changed) {
            notifyOutputChanged(null, hub::markExternalOutputChanged,
                    () -> target.grid().getStorageService().invalidateCache());
        }
    }

    static void notifyOutputChanged(Throwable operationFailure, Runnable markSource, Runnable invalidateNetwork) {
        Throwable failure = operationFailure;
        try {
            markSource.run();
        } catch (RuntimeException | Error notificationFailure) {
            if (failure == null) failure = notificationFailure;
            else if (notificationFailure != failure) failure.addSuppressed(notificationFailure);
        }
        try {
            invalidateNetwork.run();
        } catch (RuntimeException | Error notificationFailure) {
            if (failure == null) failure = notificationFailure;
            else if (notificationFailure != failure) failure.addSuppressed(notificationFailure);
        }
        if (operationFailure == null) {
            if (failure instanceof RuntimeException notificationFailure) throw notificationFailure;
            if (failure instanceof Error notificationFailure) throw notificationFailure;
        }
    }

    static boolean pushEntries(CosmicMiningHubBlockEntity hub,
                                       OreProcessingExportSettings settings, IGrid grid,
                                       MEStorage network,
                                       List<AE2ExportStorageTargets.Destination> destinations,
                                       List<DysonExactNetworkTransfer.MountedStorage> mounts,
                                       IActionSource actionSource) {
        boolean changed = false;
        AbsoluteMiningInventory inventory = hub.getAbsoluteMiningInventory();
        for (AbsoluteMiningInventory.ExactEntry entry : inventory.itemEntries()) {
            Item item = BuiltInRegistries.ITEM.get(entry.id());
            AEItemKey key = item == null ? null : AEItemKey.of(item);
            if (key == null) continue;
            changed |= pushEntry(settings, entry.id(), OreProcessingExportSettings.Kind.MINED_ITEM,
                    inventory, key, grid, network, destinations, mounts, actionSource);
        }
        for (AbsoluteMiningInventory.ExactEntry entry : inventory.fluidEntries()) {
            Fluid fluid = BuiltInRegistries.FLUID.get(entry.id());
            AEFluidKey key = fluid == null || fluid == Fluids.EMPTY ? null : AEFluidKey.of(fluid);
            if (key == null) continue;
            changed |= pushEntry(settings, entry.id(), OreProcessingExportSettings.Kind.FLUID,
                    inventory, key, grid, network, destinations, mounts, actionSource);
        }
        for (PlanetaryLightningResource resource : PlanetaryLightningResource.values()) {
            AEKey key = AE2LightningResourceKeys.key(resource);
            if (key == null || hub.getStoredLightning(resource).signum() <= 0) continue;
            OutputSource source = new OutputSource(() -> hub.getStoredLightning(resource),
                    amount -> hub.extractLightning(resource, amount, false),
                    amount -> hub.refundLightning(resource, amount), MiningHubAE2WirelessOutput::finiteAmount);
            changed |= pushEntry(settings, resource.id(), OreProcessingExportSettings.Kind.MINED_ITEM,
                    source, key, grid, network, destinations, mounts, actionSource);
        }
        for (var processor : hub.getConnectedProcessingHubs()) {
            AbsoluteMiningInventory products = processor.getProductInventory();
            for (AbsoluteMiningInventory.ExactEntry entry : products.itemEntries()) {
                Item item = BuiltInRegistries.ITEM.get(entry.id());
                AEItemKey key = item == null ? null : AEItemKey.of(item);
                if (key == null) continue;
                if (pushEntry(settings, entry.id(), OreProcessingExportSettings.Kind.PROCESSED_ITEM,
                        products, key, grid, network, destinations, mounts, actionSource)) {
                    processor.markExternalOutputChanged();
                    changed = true;
                }
            }
        }
        return changed;
    }

    static List<AE2ExportStorageTargets.Destination> selectedDestinations(
            OreProcessingExportSettings settings,
            Supplier<List<AE2ExportStorageTargets.Destination>> scan) {
        for (var kind : List.of(OreProcessingExportSettings.Kind.MINED_ITEM,
                OreProcessingExportSettings.Kind.PROCESSED_ITEM,
                OreProcessingExportSettings.Kind.FLUID)) {
            for (var entry : settings.rules(kind).entrySet()) {
                if (entry.getValue().enabled() && settings.cellTarget(entry.getKey(), kind) != null) {
                    return scan.get();
                }
            }
        }
        return List.of();
    }

    static <T> T withBatchedExactStorages(
            List<DysonExactNetworkTransfer.MountedStorage> mounts, Supplier<T> operation) {
        Set<DysonStorageCellInventory> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        List<DysonStorageCellInventory> cells = new ArrayList<>();
        for (var mount : mounts) {
            DysonStorageCellInventory cell = DysonBatchStorageAccess.exactInventory(mount.storage());
            if (cell != null && seen.add(cell)) cells.add(cell);
        }

        int begun = 0;
        Throwable operationFailure = null;
        try {
            for (DysonStorageCellInventory cell : cells) {
                cell.beginBatch();
                begun++;
            }
            return operation.get();
        } catch (RuntimeException | Error failure) {
            operationFailure = failure;
            throw failure;
        } finally {
            Throwable finalizationFailure = operationFailure;
            for (int index = begun - 1; index >= 0; index--) {
                try {
                    cells.get(index).endBatch();
                } catch (RuntimeException | Error failure) {
                    if (finalizationFailure == null) finalizationFailure = failure;
                    else if (finalizationFailure != failure) finalizationFailure.addSuppressed(failure);
                }
            }
            if (operationFailure == null) {
                if (finalizationFailure instanceof RuntimeException failure) throw failure;
                if (finalizationFailure instanceof Error failure) throw failure;
            }
        }
    }

    static boolean pushEntry(OreProcessingExportSettings settings, ResourceLocation id,
                             OreProcessingExportSettings.Kind kind, AbsoluteMiningInventory source,
                             AEKey key, IGrid grid, MEStorage network,
                             List<AE2ExportStorageTargets.Destination> destinations,
                             List<DysonExactNetworkTransfer.MountedStorage> mounts,
                             IActionSource actionSource) {
        boolean fluid = kind == OreProcessingExportSettings.Kind.FLUID;
        OutputSource output = new OutputSource(
                () -> fluid ? source.getFluidAmount(id) : source.getItemAmount(id),
                amount -> fluid ? source.extractFluidExact(id, amount, false)
                        : source.extractItemExact(id, amount, false),
                amount -> refund(source, key, amount), MiningPortMEStorage::quote);
        return pushEntry(settings, id, kind, output, key, grid, network,
                destinations, mounts, actionSource);
    }

    static boolean pushEntry(OreProcessingExportSettings settings, ResourceLocation id,
                             OreProcessingExportSettings.Kind kind, OutputSource source,
                             AEKey key, IGrid grid, MEStorage network,
                             List<AE2ExportStorageTargets.Destination> destinations,
                             List<DysonExactNetworkTransfer.MountedStorage> mounts,
                             IActionSource actionSource) {
        var selected = settings.cellTarget(id, kind);
        if (selected != null) {
            var destination = AE2ExportStorageTargets.select(destinations, selected);
            if (destination == null) return false;
            if (destination.exact() != null) {
                return pushExact(settings, id, kind, source, key, destination, actionSource).signum() > 0;
            }
            return pushFinite(settings, id, kind, source, key, grid, destination.visible(), actionSource) > 0;
        }
        boolean changed = false;
        for (var mount : mounts) {
            var exact = DysonBatchStorageAccess.exactInventory(mount.storage());
            if (exact == null) continue;
            var destination = new AE2ExportStorageTargets.Destination(null,
                    mount.storage(), exact, mount.priority());
            changed |= pushExact(settings, id, kind, source, key, destination, actionSource).signum() > 0;
        }
        return pushFinite(settings, id, kind, source, key, grid, network, actionSource) > 0 || changed;
    }

    private static BigNumber pushExact(OreProcessingExportSettings settings, ResourceLocation id,
                                        OreProcessingExportSettings.Kind kind,
                                        OutputSource source, AEKey key,
                                        AE2ExportStorageTargets.Destination destination,
                                        IActionSource actionSource) {
        BigNumber available = source.available().get();
        BigNumber offered = settings.quoteExact(id, kind, available);
        if (!AE2ExportStorageTargets.acceptsExact(destination, key, offered, actionSource)) {
            return BigNumber.valueOf(0L);
        }
        return transferExactReserved(settings, id, kind, offered,
                source.extract(),
                amount -> destination.exact().insertExact(id, amount, false),
                source.refund());
    }

    private static long pushFinite(OreProcessingExportSettings settings, ResourceLocation id,
                                    OreProcessingExportSettings.Kind kind,
                                    OutputSource source, AEKey key, IGrid grid,
                                    MEStorage destination, IActionSource actionSource) {
        BigNumber available = source.available().get();
        return transferReserved(settings, id, kind, source.finiteQuote().applyAsLong(available),
                count -> finiteAmount(source.extract().apply(BigNumber.valueOf(count))),
                count -> StorageHelper.poweredInsert(grid.getEnergyService(), destination, key,
                        count, actionSource),
                count -> source.refund().accept(BigNumber.valueOf(count)));
    }

    static long finiteAmount(BigNumber amount) {
        if (amount == null || amount.signum() <= 0) return 0L;
        return amount.compareTo(BigNumber.valueOf(Long.MAX_VALUE)) >= 0
                ? Long.MAX_VALUE : Math.max(0L, amount.getEnergyStoredLong());
    }

    record OutputSource(Supplier<BigNumber> available, Function<BigNumber, BigNumber> extract,
                        Consumer<BigNumber> refund, ToLongFunction<BigNumber> finiteQuote) {
    }

    private static void refund(AbsoluteMiningInventory source, AEKey key, BigNumber amount) {
        if (key instanceof AEFluidKey fluid) source.addFluid(fluid.toStack(1), amount);
        else if (key instanceof AEItemKey item) source.addItem(item.toStack(), amount);
    }

    static BigNumber transferExactReserved(OreProcessingExportSettings settings, ResourceLocation id,
                                           OreProcessingExportSettings.Kind kind, BigNumber available,
                                           Function<BigNumber, BigNumber> reserve,
                                           Function<BigNumber, BigNumber> insertion,
                                           Consumer<BigNumber> refund) {
        BigNumber offered = settings.quoteExact(id, kind, available);
        if (offered.signum() <= 0) return BigNumber.valueOf(0L);
        BigNumber reserved = reserve.apply(offered.deepCopy());
        if (reserved == null || reserved.signum() <= 0) return BigNumber.valueOf(0L);
        if (reserved.compareTo(offered) > 0) {
            refund.accept(reserved.deepCopy().subtract(offered.deepCopy()));
            reserved = offered;
        }
        BigNumber inserted;
        try {
            inserted = insertion.apply(reserved.deepCopy());
        } catch (RuntimeException exception) {
            refund.accept(reserved);
            return BigNumber.valueOf(0L);
        }
        if (inserted == null || inserted.signum() < 0) inserted = BigNumber.valueOf(0L);
        if (inserted.compareTo(reserved) > 0) inserted = reserved.deepCopy();
        if (inserted.compareTo(reserved) < 0) {
            refund.accept(reserved.deepCopy().subtract(inserted.deepCopy()));
        }
        settings.recordTransferredExact(id, kind, inserted);
        return inserted;
    }

    /**
     * Keeps the finite AE2 boundary lossless: reserve the real cache amount first,
     * insert only that reservation, then account only for what ME accepted.
     */
    static long transferReserved(OreProcessingExportSettings settings, ResourceLocation id,
                                 OreProcessingExportSettings.Kind kind, long available,
                                 LongUnaryOperator reserve, LongUnaryOperator insertion,
                                 LongConsumer refund) {
        if (settings == null || id == null || reserve == null || insertion == null || available <= 0) {
            return 0;
        }
        long offered = settings.quote(id, kind, available);
        if (offered <= 0) return 0;
        long reserved = clamp(invoke(reserve, offered), offered);
        if (reserved <= 0) return 0;

        long inserted;
        try {
            inserted = clamp(insertion.applyAsLong(reserved), reserved);
        } catch (RuntimeException exception) {
            if (refund != null) refund.accept(reserved);
            return 0;
        }
        if (inserted < reserved && refund != null) refund.accept(reserved - inserted);
        if (inserted > 0) settings.recordTransferred(id, kind, inserted);
        return inserted;
    }

    private static long invoke(LongUnaryOperator operation, long value) {
        try {
            return operation.applyAsLong(value);
        } catch (RuntimeException exception) {
            return 0;
        }
    }

    private static long clamp(long value, long maximum) {
        return Math.max(0L, Math.min(maximum, value));
    }

    private static AE2WirelessTargetResolver.Target target(CosmicMiningHubBlockEntity hub) {
        if (!(hub.getLevel() instanceof ServerLevel level)) return null;
        return AE2WirelessTargetResolver.resolveMachineNetwork(level, hub.getBlockPos());
    }
}
