package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.networking.security.IActionSource;
import appeng.api.storage.MEStorage;
import appeng.api.storage.StorageHelper;
import appeng.api.stacks.AEItemKey;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.biology.BiologicalLootInventory;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.BiologicalCatchHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.BiologicalHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.BiologicalProcessingHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingExportSettings;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import sonar.fluxnetworks.api.energy.BigNumber;

/** Optional AE2 boundary for both biological hubs; storage selection stays ME-owned. */
final class BiologicalAE2WirelessOutput {
    private BiologicalAE2WirelessOutput() {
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
        AE2WirelessTargetResolver.Target target = target(hub);
        if (target == null || target.grid() == null) return;
        var network = target.grid().getStorageService().getInventory();
        if (network == null) return;
        OreProcessingExportSettings settings = hub.getAE2ExportSettings();
        BiologicalLootInventory inventory = hub.getOutputInventory();
        var mounts = DysonExactNetworkTransfer.batchStorages(target.grid());
        var destinations = MiningHubAE2WirelessOutput.selectedDestinations(settings,
                () -> AE2ExportStorageTargets.destinations(target.grid(), mounts));
        IActionSource actionSource = IActionSource.ofMachine(() -> target.node());
        Function<ItemStack, BigNumber> protectedAmount = hub instanceof BiologicalCatchHubBlockEntity capture
                ? stack -> capture.protectedForAdjacentProcessors(stack,
                        available(inventory, stack))
                : ignored -> new BigNumber(0);
        boolean changed;
        try {
            changed = pushEntries(settings, kind, inventory, network, destinations, mounts, actionSource,
                    () -> hub.canOperate() && target.node().isActive() && target.node().isPowered()
                            && target.node().getGrid() == target.grid(),
                    (destination, key, amount) -> StorageHelper.poweredInsert(target.grid().getEnergyService(),
                            destination, key, amount, actionSource), protectedAmount);
        } catch (RuntimeException | Error failure) {
            MiningHubAE2WirelessOutput.notifyOutputChanged(failure, hub::setChanged,
                    () -> target.grid().getStorageService().invalidateCache());
            throw failure;
        }
        MiningHubAE2WirelessOutput.notifyOutputChanged(null, hub::setChanged, () -> {
            if (changed) target.grid().getStorageService().invalidateCache();
        });
    }

    static boolean pushEntries(OreProcessingExportSettings settings, OreProcessingExportSettings.Kind kind,
                               BiologicalLootInventory inventory, MEStorage network,
                               List<AE2ExportStorageTargets.Destination> destinations,
                               List<DysonExactNetworkTransfer.MountedStorage> mounts,
                               IActionSource actionSource, BooleanSupplier active, FiniteInsertion insertion) {
        return pushEntries(settings, kind, inventory, network, destinations, mounts, actionSource,
                active, insertion, ignored -> new BigNumber(0));
    }

    static boolean pushEntries(OreProcessingExportSettings settings, OreProcessingExportSettings.Kind kind,
                               BiologicalLootInventory inventory, MEStorage network,
                               List<AE2ExportStorageTargets.Destination> destinations,
                               List<DysonExactNetworkTransfer.MountedStorage> mounts,
                               IActionSource actionSource, BooleanSupplier active, FiniteInsertion insertion,
                               Function<ItemStack, BigNumber> protectedAmount) {
        return MiningHubAE2WirelessOutput.withBatchedExactStorages(mounts, () -> {
            boolean transferred = false;
            for (BiologicalLootInventory.EntrySnapshot entry : inventory.entries()) {
                if (!active.getAsBoolean()) break;
                BigNumber reserved = protectedAmount.apply(entry.stack());
                transferred |= pushEntry(settings, kind, inventory, entry.stack(), network,
                        destinations, mounts, actionSource, insertion,
                        reserved == null ? new BigNumber(0) : reserved);
            }
            return transferred;
        });
    }

    static boolean pushEntry(OreProcessingExportSettings settings, OreProcessingExportSettings.Kind kind,
                             BiologicalLootInventory inventory, ItemStack stack, MEStorage network,
                             List<AE2ExportStorageTargets.Destination> destinations,
                             List<DysonExactNetworkTransfer.MountedStorage> mounts,
                             IActionSource actionSource, FiniteInsertion finiteInsertion) {
        return pushEntry(settings, kind, inventory, stack, network, destinations, mounts,
                actionSource, finiteInsertion, new BigNumber(0));
    }

    private static boolean pushEntry(OreProcessingExportSettings settings, OreProcessingExportSettings.Kind kind,
                                     BiologicalLootInventory inventory, ItemStack stack, MEStorage network,
                                     List<AE2ExportStorageTargets.Destination> destinations,
                                     List<DysonExactNetworkTransfer.MountedStorage> mounts,
                                     IActionSource actionSource, FiniteInsertion finiteInsertion,
                                     BigNumber protectedAmount) {
        if (stack == null || stack.isEmpty()) return false;
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (!settings.rules(kind).containsKey(id)) settings.configure(id, kind, true, "");
        AEItemKey key = AEItemKey.of(stack);
        var selected = settings.cellTarget(id, kind);
        if (selected != null) {
            var destination = AE2ExportStorageTargets.select(destinations, selected);
            if (destination == null) return false;
            return destination.exact() != null
                    ? pushExact(settings, kind, inventory, stack, key, destination, actionSource, protectedAmount)
                    : pushFinite(settings, kind, inventory, stack, key, destination.visible(), finiteInsertion,
                            protectedAmount);
        }
        boolean changed = false;
        for (var mount : mounts) {
            var exact = DysonBatchStorageAccess.exactInventory(mount.storage());
            if (exact == null) continue;
            changed |= pushExact(settings, kind, inventory, stack, key,
                    new AE2ExportStorageTargets.Destination(null, mount.storage(), exact, mount.priority()),
                    actionSource, protectedAmount);
        }
        return pushFinite(settings, kind, inventory, stack, key, network, finiteInsertion, protectedAmount) || changed;
    }

    private static BigNumber offered(OreProcessingExportSettings settings, OreProcessingExportSettings.Kind kind,
                                     BiologicalLootInventory inventory, ItemStack stack, BigNumber protectedAmount) {
        for (var entry : inventory.entries()) {
            if (ItemStack.isSameItemSameComponents(stack, entry.stack())) {
                BigNumber available = entry.amount();
                if (protectedAmount != null && protectedAmount.signum() > 0) {
                    BigNumber reserved = protectedAmount.compareTo(available) >= 0
                            ? available.deepCopy() : protectedAmount.deepCopy();
                    BigNumber surplus = available.deepCopy().subtract(reserved);
                    available = surplus.compareTo(available) == 0
                            ? available.deepCopy().multiply(new BigNumber("0.5")) : surplus;
                }
                return settings.quoteExact(BuiltInRegistries.ITEM.getKey(stack.getItem()), kind, available);
            }
        }
        return new BigNumber(0);
    }

    private static boolean pushExact(OreProcessingExportSettings settings, OreProcessingExportSettings.Kind kind,
                                     BiologicalLootInventory inventory, ItemStack stack, AEItemKey key,
                                     AE2ExportStorageTargets.Destination destination, IActionSource actionSource,
                                     BigNumber protectedAmount) {
        BigNumber offered = offered(settings, kind, inventory, stack, protectedAmount);
        try {
            if (!AE2ExportStorageTargets.acceptsExact(destination, key, offered, actionSource)) return false;
        } catch (RuntimeException exception) {
            return false;
        }
        BigNumber inserted = transferReserved(inventory, stack, offered,
                amount -> destination.exact().insertExact(key.getId(), amount, false));
        settings.recordTransferredExact(key.getId(), kind, inserted);
        return inserted.signum() > 0;
    }

    private static boolean pushFinite(OreProcessingExportSettings settings, OreProcessingExportSettings.Kind kind,
                                      BiologicalLootInventory inventory, ItemStack stack, AEItemKey key,
                                      MEStorage destination, FiniteInsertion insertion, BigNumber protectedAmount) {
        if (destination == null) return false;
        long amount = offered(settings, kind, inventory, stack, protectedAmount).quoteChunk(Long.MAX_VALUE);
        if (amount <= 0) return false;
        BigNumber inserted = transferReserved(inventory, stack, BigNumber.valueOf(amount), reserved -> {
            long count = reserved.quoteChunk(amount);
            if (count <= 0) return new BigNumber(0);
            return BigNumber.valueOf(Math.max(0L, Math.min(count, insertion.insert(destination, key, count))));
        });
        settings.recordTransferredExact(key.getId(), kind, inserted);
        return inserted.signum() > 0;
    }

    private static BigNumber available(BiologicalLootInventory inventory, ItemStack stack) {
        for (var entry : inventory.entries()) {
            if (ItemStack.isSameItemSameComponents(stack, entry.stack())) return entry.amount();
        }
        return new BigNumber(0);
    }

    static BigNumber transferReserved(BiologicalLootInventory inventory, ItemStack stack, BigNumber offered,
                                      Function<BigNumber, BigNumber> insertion) {
        BigNumber reserved = inventory.extractMatching(stack, offered, false);
        if (reserved.signum() <= 0) return new BigNumber(0);
        BigNumber inserted = new BigNumber(0);
        try {
            BigNumber accepted = insertion.apply(reserved.deepCopy());
            if (accepted != null && accepted.signum() > 0) {
                inserted = accepted.compareTo(reserved) <= 0 ? accepted.deepCopy() : reserved.deepCopy();
            }
        } catch (RuntimeException exception) {
            return new BigNumber(0);
        } finally {
            if (inserted.compareTo(reserved) < 0) {
                inventory.add(stack, reserved.deepCopy().subtract(inserted.deepCopy()));
            }
        }
        return inserted;
    }

    private static AE2WirelessTargetResolver.Target target(BiologicalHubBlockEntity hub) {
        if (!(hub.getLevel() instanceof ServerLevel level) || !hub.canOperate()) return null;
        var controller = hub.jointController();
        AE2WirelessTargetResolver.Target connection = controller == null ? null
                : AE2WirelessTargetResolver.resolveNetwork(level, controller.getBlockPos());
        if (connection == null) {
            connection = AE2WirelessTargetResolver.resolveNetwork(level, hub.getBlockPos());
        }
        if (connection == null || connection.grid() == null) return null;
        OreProcessingExportSettings settings = hub.getAE2ExportSettings();
        if (settings.hasTarget()) {
            if (!settings.targetDimension().equals(level.dimension().location().toString())) return null;
            var anchor = AE2WirelessTargetResolver.inspect(level, net.minecraft.core.BlockPos.of(settings.targetPosition()));
            if (anchor == null || anchor.node() == null || !anchor.node().isActive()
                    || anchor.node().getGrid() != connection.grid()) return null;
        }
        return connection;
    }

    @FunctionalInterface
    interface FiniteInsertion {
        long insert(MEStorage destination, AEItemKey key, long amount);
    }
}
