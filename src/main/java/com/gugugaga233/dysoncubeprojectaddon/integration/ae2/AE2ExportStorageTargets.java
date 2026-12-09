package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.implementations.blockentities.IChestOrDrive;
import appeng.api.networking.IGrid;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.api.storage.MEStorage;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.CosmicMiningHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.AE2StorageCellTarget;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import sonar.fluxnetworks.api.energy.BigNumber;

final class AE2ExportStorageTargets {
    private AE2ExportStorageTargets() {
    }

    static String options(CosmicMiningHubBlockEntity hub) {
        return destinations(hub).stream().map(destination -> destination.target().encode())
                .collect(Collectors.joining(";"));
    }

    static boolean isAvailable(CosmicMiningHubBlockEntity hub, AE2StorageCellTarget target) {
        return target != null && select(destinations(hub), target) != null;
    }

    static AE2StorageCellTarget bind(CosmicMiningHubBlockEntity hub, AE2StorageCellTarget target) {
        return bind(destinations(hub), target);
    }

    static AE2StorageCellTarget bind(List<Destination> destinations, AE2StorageCellTarget target) {
        Destination selected = select(destinations, target);
        if (selected == null) return null;
        DysonStorageCellInventory exact = selected.exact();
        if (exact == null) return selected.target();
        if (!exact.readSnapshot().usable()) return null;
        var identity = exact.existingBatchIdentity();
        if (!target.identity().equals(identity == null ? "" : identity.toString())) return null;
        if (identity == null) identity = exact.batchIdentity();
        if (identity == null || !exact.readSnapshot().usable()
                || !identity.equals(exact.existingBatchIdentity())) return null;
        return new AE2StorageCellTarget(target.dimension(), target.position(), target.slot(),
                target.itemId(), identity.toString());
    }

    private static List<Destination> destinations(CosmicMiningHubBlockEntity hub) {
        if (!(hub.getLevel() instanceof ServerLevel level)) return List.of();
        AE2WirelessTargetResolver.Target connection =
                AE2WirelessTargetResolver.resolveMachineNetwork(level, hub.getBlockPos());
        return connection == null ? List.of() : destinations(connection.grid());
    }

    static List<Destination> destinations(IGrid grid) {
        if (grid == null) return List.of();
        return destinations(grid, DysonExactNetworkTransfer.batchStorages(grid));
    }

    static List<Destination> destinations(IGrid grid,
            List<DysonExactNetworkTransfer.MountedStorage> mounts) {
        if (grid == null) return List.of();
        List<Destination> result = new ArrayList<>();
        Map<MEStorage, Integer> mountedPriorities = new IdentityHashMap<>();
        for (var mount : mounts) mountedPriorities.put(mount.storage(), mount.priority());
        Set<IChestOrDrive> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (var node : grid.getNodes()) {
            if (!node.isActive() || node.getGrid() != grid
                    || !(node.getOwner() instanceof IChestOrDrive drive)
                    || !(node.getOwner() instanceof BlockEntity owner)
                    || !seen.add(drive) || !drive.isPowered()
                    || !(owner.getLevel() instanceof ServerLevel level) || owner.isRemoved()) continue;
            var chunk = level.getChunkSource().getChunkNow(
                    owner.getBlockPos().getX() >> 4, owner.getBlockPos().getZ() >> 4);
            if (chunk == null || chunk.getBlockEntities().get(owner.getBlockPos()) != owner) continue;
            for (int slot = 0; slot < Math.min(4096, drive.getCellCount()); slot++) {
                MEStorage visible = drive.getCellInventory(slot);
                var cellItem = drive.getCellItem(slot);
                if (visible == null || cellItem == null) continue;
                Integer priority = mountedPriorities.get(visible);
                if (priority == null) continue;
                DysonStorageCellInventory exact = DysonBatchStorageAccess.exactInventory(visible);
                Destination destination = createDestination(level.dimension().location().toString(),
                        owner.getBlockPos().asLong(), slot,
                        BuiltInRegistries.ITEM.getKey(cellItem).toString(), visible, exact, priority);
                if (destination != null) result.add(destination);
            }
        }
        result.sort(Comparator.comparing((Destination destination) -> destination.target().dimension())
                .thenComparingLong(destination -> destination.target().position())
                .thenComparingInt(destination -> destination.target().slot()));
        return List.copyOf(result);
    }

    static Destination createDestination(String dimension, long position, int slot, String itemId,
                                         MEStorage visible, DysonStorageCellInventory exact, int priority) {
        var identity = "";
        if (exact != null) {
            if (!exact.readSnapshot().usable()) return null;
            var existingIdentity = exact.existingBatchIdentity();
            if (existingIdentity != null) identity = existingIdentity.toString();
        }
        AE2StorageCellTarget target = new AE2StorageCellTarget(
                dimension, position, slot, itemId, identity);
        return new Destination(target, visible, exact, priority);
    }

    static Destination select(List<Destination> destinations, AE2StorageCellTarget target) {
        if (target == null) return null;
        return destinations.stream().filter(destination -> destination.target().equals(target))
                .findFirst().orElse(null);
    }

    static boolean acceptsExact(Destination destination, AEKey key, BigNumber amount,
                                IActionSource source) {
        if (destination == null || destination.exact() == null || key == null
                || amount == null || amount.signum() <= 0) return false;
        boolean matchesKind = DysonStorageKeyResolver.id(key, destination.exact().kind()) != null;
        return matchesKind && DysonBatchStorageAccess.canTransfer(
                new DysonNetworkBatchSources.Cell(destination.exact(), destination.visible(),
                        destination.priority()), key, CraftingQuantity.from(amount), false, source);
    }

    record Destination(AE2StorageCellTarget target, MEStorage visible,
                       DysonStorageCellInventory exact, int priority) {
    }
}
