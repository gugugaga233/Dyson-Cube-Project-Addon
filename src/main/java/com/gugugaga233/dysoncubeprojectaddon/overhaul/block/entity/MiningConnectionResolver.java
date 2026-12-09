package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Resolves this mod's mining endpoints through only its output ports. */
final class MiningConnectionResolver {
    private static final int MAX_VISITED_NODES = 512;

    private MiningConnectionResolver() {
    }

    static CosmicMiningHubBlockEntity findHub(BlockEntity start, UUID ownerUuid) {
        Set<CosmicMiningHubBlockEntity> candidates = findEndpoints(
                start, CosmicMiningHubBlockEntity.class, true);
        CosmicMiningHubBlockEntity hub = MiningHubSelection.uniqueOrLegacyOwnerless(
                candidates, ownerUuid,
                candidate -> candidate.isActiveHub() || candidate.ownerUuid() == null,
                CosmicMiningHubBlockEntity::ownerUuid);
        if (hub != null && ownerUuid != null && hub.ownerUuid() == null) {
            hub.claimOrMatchOwner(ownerUuid);
        }
        return hub != null && (hub.isActiveHub() || hub.ownerUuid() == null) ? hub : null;
    }

    static CosmicMiningHubBlockEntity findRegisteredHub(BlockEntity start, UUID ownerUuid) {
        if (ownerUuid == null) return null;
        CosmicMiningHubBlockEntity selected = MiningHubSelection.uniqueOrLegacyOwnerless(
                findEndpoints(start, CosmicMiningHubBlockEntity.class, true), ownerUuid,
                CosmicMiningHubBlockEntity::isRegisteredActiveHub, CosmicMiningHubBlockEntity::ownerUuid);
        return selected != null && selected.isRegisteredActiveHub() ? selected : null;
    }

    static List<OreProcessingHubBlockEntity> findProcessors(CosmicMiningHubBlockEntity start) {
        Set<OreProcessingHubBlockEntity> candidates = findEndpoints(
                start, OreProcessingHubBlockEntity.class);
        UUID ownerUuid = start.ownerUuid();
        List<OreProcessingHubBlockEntity> result = new ArrayList<>();
        for (OreProcessingHubBlockEntity processor : candidates) {
            UUID processorOwner = processor.ownerUuid();
            if (processorOwner != null && ownerUuid != null && !ownerUuid.equals(processorOwner)) continue;
            if (processor.isConnectedTo(start)) result.add(processor);
        }
        return List.copyOf(result);
    }

    static Set<BlockEntity> findOutputPorts(BlockEntity start) {
        return findEndpoints(start, MiningConnectionResolver::isMiningOutputPort,
                blockEntity -> blockEntity);
    }

    static Set<ManaOutputPortBlockEntity> findManaOutputPorts(CosmicMiningHubBlockEntity hub) {
        Set<BlockEntity> endpoints = findEndpoints(hub,
                blockEntity -> blockEntity instanceof CosmicMiningHubBlockEntity
                        || blockEntity instanceof ManaOutputPortBlockEntity, blockEntity -> blockEntity, true);
        Set<ManaOutputPortBlockEntity> ports = new LinkedHashSet<>();
        for (BlockEntity endpoint : endpoints) {
            if (endpoint instanceof CosmicMiningHubBlockEntity otherHub
                    && (otherHub.isActiveHub() || otherHub.ownerUuid() == null)) return Set.of();
            if (endpoint instanceof ManaOutputPortBlockEntity port) ports.add(port);
        }
        return ports;
    }

    static <T> List<T> selectPortBatch(List<T> ports, long outputCycle, int maximum) {
        if (ports == null || ports.isEmpty() || maximum <= 0) return List.of();
        int count = Math.min(maximum, ports.size());
        int first = (int) Math.floorMod(outputCycle, (long) ports.size());
        List<T> selected = new ArrayList<>(count);
        for (int offset = 0; offset < count; offset++) {
            selected.add(ports.get((first + offset) % ports.size()));
        }
        return List.copyOf(selected);
    }

    private static <T> Set<T> findEndpoints(BlockEntity start, Class<T> endpointType) {
        return findEndpoints(start, endpointType, false);
    }

    private static <T> Set<T> findEndpoints(BlockEntity start, Class<T> endpointType, boolean requireComplete) {
        return findEndpoints(start, blockEntity -> endpointType.isInstance(blockEntity),
                endpointType::cast, requireComplete);
    }

    private static <T> Set<T> findEndpoints(BlockEntity start, Predicate<BlockEntity> matches,
                                            java.util.function.Function<BlockEntity, T> cast) {
        return findEndpoints(start, matches, cast, false);
    }

    private static <T> Set<T> findEndpoints(BlockEntity start, Predicate<BlockEntity> matches,
                                            java.util.function.Function<BlockEntity, T> cast,
                                            boolean requireComplete) {
        if (start == null || start.getLevel() == null) return Set.of();

        Set<T> endpoints = new LinkedHashSet<>();
        Set<BlockPos> visited = new HashSet<>();
        ArrayDeque<BlockPos> ports = new ArrayDeque<>();
        ports.add(start.getBlockPos());
        var level = start.getLevel();

        while (!ports.isEmpty()) {
            BlockPos current = ports.removeFirst();
            if (visited.contains(current)) continue;
            if (visited.size() >= MAX_VISITED_NODES) return requireComplete ? Set.of() : endpoints;
            visited.add(current);
            for (Direction direction : Direction.values()) {
                BlockPos adjacentPos = current.relative(direction);
                if (!level.hasChunkAt(adjacentPos)) continue;
                BlockEntity adjacent = level.getBlockEntity(adjacentPos);
                if (adjacent == null) continue;
                if (matches.test(adjacent) && adjacent != start) {
                    endpoints.add(cast.apply(adjacent));
                }
                if (isMiningOutputPort(adjacent)) {
                    ports.addLast(adjacentPos);
                }
            }
        }
        return endpoints;
    }

    private static boolean isMiningOutputPort(BlockEntity blockEntity) {
        return blockEntity instanceof MiningItemOutputPortBlockEntity
                || blockEntity instanceof MiningFluidOutputPortBlockEntity
                || blockEntity instanceof ManaOutputPortBlockEntity;
    }
}
