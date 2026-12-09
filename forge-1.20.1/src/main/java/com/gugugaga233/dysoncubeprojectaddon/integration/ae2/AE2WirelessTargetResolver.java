package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.networking.GridHelper;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.IInWorldGridNodeHost;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;

final class AE2WirelessTargetResolver {
    private static final int DISCOVERY_CHUNK_RADIUS = 8;
    private static final TimedGridSnapshotCache<BlockEntity, List<LocatedNodeReference>> CACHE =
            new TimedGridSnapshotCache<>(20L);

    private AE2WirelessTargetResolver() {
    }

    static Target resolveNetwork(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null || !level.hasChunkAt(pos)) return null;
        Target local = inspect(level, pos);
        if (local == null || local.node() == null) return null;
        BlockEntity owner = loadedOwner(level, pos);
        if (owner == null) return null;
        return resolveConnection(local, () -> inspect(level, pos), () -> discover(level, pos, owner));
    }

    static Target resolveConnection(Target local, java.util.function.Supplier<Target> refresh,
                                    java.util.function.Supplier<Target> discover) {
        if (local == null || local.node() == null) return null;
        AE2WirelessGridConnection connection = local.node().getService(AE2WirelessGridConnection.class);
        AE2GridConnectionPolicy.NetworkConnections state =
                AE2GridConnectionPolicy.networkConnections(local.node());
        if (state.wired()) {
            if (connection != null && connection.hasWirelessConnection()) {
                connection.disconnectWireless();
                local = refresh.get();
            }
            return usable(local) ? local : null;
        }
        if (state.wireless() || connection == null) return state.wireless() && usable(local) ? local : null;
        Target discovered = discover.get();
        if (!usable(discovered) || !connection.connectWireless(discovered.node())) return null;
        Target refreshed = refresh.get();
        return usable(refreshed) ? refreshed : null;
    }

    static Target inspect(ServerLevel level, BlockPos pos) {
        BlockEntity owner = loadedOwner(level, pos);
        if (owner == null || owner.isRemoved()) return null;
        IInWorldGridNodeHost host = owner instanceof IInWorldGridNodeHost direct
                ? direct : GridHelper.getNodeHost(level, pos);
        if (host == null) return null;
        IGridNode node = findNode(host);
        return node == null ? null : new Target(node.getGrid(), node);
    }

    private static BlockEntity loadedOwner(ServerLevel level, BlockPos pos) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        return chunk == null ? null : chunk.getBlockEntities().get(pos);
    }

    static Target selectNearestNetwork(BlockPos origin, Iterable<LocatedNode> candidates) {
        return java.util.stream.StreamSupport.stream(candidates.spliterator(), false)
                .filter(candidate -> candidate != null && usable(new Target(null, candidate.node())))
                .min(Comparator.comparingDouble((LocatedNode candidate) -> candidate.position().distSqr(origin))
                        .thenComparingLong(candidate -> candidate.position().asLong()))
                .map(candidate -> new Target(candidate.node().getGrid(), candidate.node()))
                .orElse(null);
    }

    private static Target discover(ServerLevel level, BlockPos origin, BlockEntity owner) {
        List<LocatedNodeReference> refs = CACHE.get(owner, level.getGameTime(),
                () -> scanLoadedNodes(level, origin));
        Target target = selectNearestNetwork(origin, resolveRefs(level, refs));
        if (target == null && !refs.isEmpty()) {
            CACHE.invalidate(owner);
            target = selectNearestNetwork(origin, resolveRefs(level, CACHE.get(owner,
                    level.getGameTime(), () -> scanLoadedNodes(level, origin))));
        }
        return target;
    }

    private static List<LocatedNode> resolveRefs(ServerLevel level, List<LocatedNodeReference> refs) {
        List<LocatedNode> result = new ArrayList<>();
        for (LocatedNodeReference ref : refs) {
            BlockEntity owner = ref.owner().get();
            if (owner == null || owner.isRemoved() || loadedOwner(level, ref.position()) != owner) continue;
            Target target = inspect(level, ref.position());
            if (eligible(target)) result.add(new LocatedNode(ref.position(), target.node()));
        }
        return result;
    }

    private static List<LocatedNodeReference> scanLoadedNodes(ServerLevel level, BlockPos origin) {
        List<LocatedNodeReference> result = new ArrayList<>();
        int originChunkX = origin.getX() >> 4;
        int originChunkZ = origin.getZ() >> 4;
        List<ChunkCandidate> chunks = new ArrayList<>();
        for (int chunkX = originChunkX - DISCOVERY_CHUNK_RADIUS;
             chunkX <= originChunkX + DISCOVERY_CHUNK_RADIUS; chunkX++) {
            for (int chunkZ = originChunkZ - DISCOVERY_CHUNK_RADIUS;
                 chunkZ <= originChunkZ + DISCOVERY_CHUNK_RADIUS; chunkZ++) {
                chunks.add(new ChunkCandidate(chunkX, chunkZ, chunkDistance(origin, chunkX, chunkZ)));
            }
        }
        chunks.sort(Comparator.comparingLong(ChunkCandidate::minimumDistance));
        double nearest = Double.MAX_VALUE;
        for (ChunkCandidate position : chunks) {
            if (position.minimumDistance() > nearest) break;
            LevelChunk chunk = level.getChunkSource().getChunkNow(position.chunkX(), position.chunkZ());
            if (chunk == null) continue;
            for (BlockEntity candidate : List.copyOf(chunk.getBlockEntities().values())) {
                BlockPos candidatePos = candidate.getBlockPos();
                if (candidate.isRemoved() || candidatePos.equals(origin)) continue;
                double distance = candidatePos.distSqr(origin);
                if (distance > nearest || !eligible(inspect(level, candidatePos))) continue;
                nearest = distance;
                result.add(new LocatedNodeReference(candidatePos.immutable(), new WeakReference<>(candidate)));
            }
        }
        return List.copyOf(result);
    }

    private static long chunkDistance(BlockPos origin, int chunkX, int chunkZ) {
        long minimumX = (long) chunkX << 4;
        long minimumZ = (long) chunkZ << 4;
        long deltaX = Math.max(0, Math.max(minimumX - origin.getX(), origin.getX() - minimumX - 15));
        long deltaZ = Math.max(0, Math.max(minimumZ - origin.getZ(), origin.getZ() - minimumZ - 15));
        return deltaX * deltaX + deltaZ * deltaZ;
    }

    private static IGridNode findNode(IInWorldGridNodeHost host) {
        IGridNode fallback = null;
        for (Direction direction : Direction.values()) {
            IGridNode node = host.getGridNode(direction);
            if (node != null && usable(new Target(null, node))) return node;
            if (fallback == null) fallback = node;
        }
        IGridNode main = host.getGridNode(null);
        return main != null && usable(new Target(null, main)) ? main : fallback != null ? fallback : main;
    }

    private static boolean eligible(Target target) {
        return usable(target) && target.node().getService(AE2WirelessGridConnection.class) == null;
    }

    static boolean usable(Target target) {
        if (target == null || target.node() == null || !target.node().isActive()) return false;
        IGrid grid = target.node().getGrid();
        return grid != null && grid.getEnergyService() != null && grid.getEnergyService().isNetworkPowered();
    }

    record Target(IGrid grid, IGridNode node) {
    }

    record LocatedNode(BlockPos position, IGridNode node) {
    }

    private record LocatedNodeReference(BlockPos position, WeakReference<BlockEntity> owner) {
    }

    private record ChunkCandidate(int chunkX, int chunkZ, long minimumDistance) {
    }
}
