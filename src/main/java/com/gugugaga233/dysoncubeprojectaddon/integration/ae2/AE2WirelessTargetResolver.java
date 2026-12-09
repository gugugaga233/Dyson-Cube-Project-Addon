package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.IInWorldGridNodeHost;
import appeng.api.networking.IManagedGridNode;
import appeng.api.AECapabilities;
import com.mojang.logging.LogUtils;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.AE2GridNodeBridge;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.BiologicalHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.CosmicMiningHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.MiningFluidOutputPortBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.MiningItemOutputPortBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.OreProcessingHubBlockEntity;
import java.lang.ref.WeakReference;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.core.Direction;
import org.slf4j.Logger;

final class AE2WirelessTargetResolver {
    private static final int DISCOVERY_CHUNK_RADIUS = 8;
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final NeoEcoBridge NEO_ECO = NeoEcoBridge.create();
    private static final TimedGridSnapshotCache<BlockEntity, List<LocatedNodeReference>>
            DISCOVERED_NODES = new TimedGridSnapshotCache<>(10L);

    private AE2WirelessTargetResolver() {
    }

    static Target inspect(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null) return null;
        LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) return null;
        BlockEntity blockEntity = chunk.getBlockEntities().get(pos);
        if (blockEntity == null || blockEntity.isRemoved()) return null;
        Target standard = inspectStandard(blockEntity);
        if (isUsableNetwork(standard)) return standard;
        Target capability = inspectCapability(level, pos, blockEntity);
        if (isUsableNetwork(capability)) return capability;
        Target neoEco = inspectNeoEco(blockEntity);
        if (isUsableNetwork(neoEco)) return neoEco;
        return standard != null ? standard : capability != null ? capability : neoEco;
    }

    static Target resolveNetwork(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null || !level.hasChunkAt(pos)) return null;
        Target target = inspect(level, pos);
        LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) return null;
        BlockEntity owner = chunk.getBlockEntities().get(pos);
        return resolveConnection(target, wirelessConnection(owner), () -> inspect(level, pos),
                () -> discoverNetwork(level, pos, owner));
    }

    static Target resolveConnection(Target local, AE2WirelessGridConnection connection,
                                    Supplier<Target> refresh, Supplier<Target> discover) {
        if (local == null || local.node() == null) return null;
        var connections = AE2GridConnectionPolicy.networkConnections(local.node());
        if (connections.wired()) {
            if (connection != null && connection.hasWirelessConnection()) {
                connection.disconnectWireless();
                local = refresh.get();
            }
            return isUsableNetwork(local) ? local : null;
        }
        if (isUsableNetwork(local)) return local;
        if (connection == null || connections.wireless() || connection.hasWirelessConnection()) return null;
        Target discovered = discover.get();
        if (!isUsableNetwork(discovered) || !connection.connectWireless(discovered.node())) return null;
        Target refreshed = refresh.get();
        return isUsableNetwork(refreshed) ? refreshed : null;
    }

    private static Target discoverNetwork(ServerLevel level, BlockPos pos, BlockEntity owner) {
        if (owner == null) return null;
        List<LocatedNodeReference> references = DISCOVERED_NODES.get(
                owner, level.getGameTime(), () -> scanLoadedNodes(level, pos));
        Target discovered = selectNearestNetwork(pos, discoveredNodes(level, references));
        if (discovered == null && !references.isEmpty()) {
            DISCOVERED_NODES.invalidate(owner);
            references = DISCOVERED_NODES.get(
                    owner, level.getGameTime(), () -> scanLoadedNodes(level, pos));
            discovered = selectNearestNetwork(pos, discoveredNodes(level, references));
        }
        return discovered;
    }

    static Target resolveMachineNetwork(ServerLevel level, BlockPos pos) {
        Target machine = resolveNetwork(level, pos);
        if (machine != null || level == null || pos == null || !level.hasChunkAt(pos)) return machine;
        for (Direction direction : Direction.values()) {
            BlockPos adjacent = pos.relative(direction);
            if (!level.hasChunkAt(adjacent)) continue;
            BlockEntity blockEntity = level.getBlockEntity(adjacent);
            if (blockEntity instanceof MiningItemOutputPortBlockEntity
                    || blockEntity instanceof MiningFluidOutputPortBlockEntity) {
                Target port = resolveNetwork(level, adjacent);
                if (port != null) return port;
            }
        }
        return null;
    }

    private static Target inspectStandard(BlockEntity blockEntity) {
        if (blockEntity instanceof IInWorldGridNodeHost host) {
            Target target = inspectHost(host);
            if (target != null) return target;
        }
        return null;
    }

    private static Target inspectHost(IInWorldGridNodeHost host) {
        IGridNode active = findActiveNode(host);
        if (active != null) return new Target(active.getGrid(), active);
        Target fallback = null;
        for (Direction direction : Direction.values()) {
            IGridNode node = host.getGridNode(direction);
            if (node == null) continue;
            Target candidate = new Target(null, node);
            if (fallback == null) fallback = candidate;
        }
        IGridNode main = host.getGridNode(null);
        return fallback != null ? fallback : main == null ? null : new Target(null, main);
    }

    static IGridNode findActiveNode(IInWorldGridNodeHost host) {
        if (host == null) return null;
        for (Direction direction : Direction.values()) {
            IGridNode node = host.getGridNode(direction);
            if (node != null && isActiveNode(node)) return node;
        }
        IGridNode main = host.getGridNode(null);
        return main != null && isActiveNode(main) ? main : null;
    }

    private static boolean isActiveNode(IGridNode node) {
        return node.isActive() && node.isPowered() && node.getGrid() != null;
    }

    static Target selectNearestNetwork(BlockPos origin, Iterable<LocatedNode> candidates) {
        if (origin == null || candidates == null) return null;
        return java.util.stream.StreamSupport.stream(candidates.spliterator(), false)
                .filter(candidate -> candidate != null && candidate.position() != null
                        && isUsableNetwork(new Target(null, candidate.node())))
                .min(Comparator.comparingDouble((LocatedNode candidate) ->
                                candidate.position().distSqr(origin))
                        .thenComparingLong(candidate -> candidate.position().asLong()))
                .map(candidate -> new Target(candidate.node().getGrid(), candidate.node()))
                .orElse(null);
    }

    private static boolean isUsableNetwork(Target target) {
        if (target == null || target.node() == null) return false;
        IGridNode node = target.node();
        if (!isActiveNode(node)) return false;
        IGrid grid = node.getGrid();
        return grid != null && grid.getEnergyService() != null
                && grid.getEnergyService().isNetworkPowered();
    }

    private static List<LocatedNode> discoveredNodes(ServerLevel level,
                                                     List<LocatedNodeReference> references) {
        List<LocatedNode> nodes = new ArrayList<>(references.size());
        for (LocatedNodeReference reference : references) {
            BlockEntity cached = reference.owner().get();
            LevelChunk chunk = level.getChunkSource().getChunkNow(
                    reference.position().getX() >> 4, reference.position().getZ() >> 4);
            if (cached == null || cached.isRemoved() || chunk == null
                    || chunk.getBlockEntities().get(reference.position()) != cached) continue;
            Target current = inspect(level, reference.position());
            if (isUsableNetwork(current)) {
                nodes.add(new LocatedNode(reference.position(), current.node()));
            }
        }
        return nodes;
    }

    private static List<LocatedNodeReference> scanLoadedNodes(ServerLevel level, BlockPos origin) {
        int originChunkX = origin.getX() >> 4;
        int originChunkZ = origin.getZ() >> 4;
        List<ChunkCandidate> chunks = new ArrayList<>();
        for (int chunkX = originChunkX - DISCOVERY_CHUNK_RADIUS;
             chunkX <= originChunkX + DISCOVERY_CHUNK_RADIUS; chunkX++) {
            for (int chunkZ = originChunkZ - DISCOVERY_CHUNK_RADIUS;
                 chunkZ <= originChunkZ + DISCOVERY_CHUNK_RADIUS; chunkZ++) {
                chunks.add(new ChunkCandidate(chunkX, chunkZ,
                        horizontalDistanceToChunkSquared(origin, chunkX, chunkZ)));
            }
        }
        chunks.sort(Comparator.comparingLong(ChunkCandidate::minimumDistanceSquared));

        List<LocatedNodeReference> nodes = new ArrayList<>();
        double nearestNodeDistance = Double.MAX_VALUE;
        for (ChunkCandidate candidate : chunks) {
            if (candidate.minimumDistanceSquared() > nearestNodeDistance) break;
            LevelChunk chunk = level.getChunkSource().getChunkNow(candidate.chunkX(), candidate.chunkZ());
            if (chunk == null) continue;
            for (BlockEntity blockEntity : List.copyOf(chunk.getBlockEntities().values())) {
                if (blockEntity.isRemoved() || blockEntity.getBlockPos().equals(origin)
                        || !hasQueryableNodeHost(blockEntity)) continue;
                Target target = inspect(level, blockEntity.getBlockPos());
                if (!isUsableNetwork(target)) continue;
                BlockPos position = blockEntity.getBlockPos().immutable();
                nodes.add(new LocatedNodeReference(position, new WeakReference<>(blockEntity)));
                nearestNodeDistance = Math.min(nearestNodeDistance,
                        position.distSqr(origin));
            }
        }
        return List.copyOf(nodes);
    }

    private static boolean hasQueryableNodeHost(BlockEntity blockEntity) {
        if (blockEntity instanceof IInWorldGridNodeHost) return true;
        if (blockEntity instanceof CosmicMiningHubBlockEntity hub) {
            return hub.getAE2GridBridge() != null;
        }
        if (blockEntity instanceof BiologicalHubBlockEntity hub) {
            return hub.getAE2GridBridge() != null;
        }
        if (blockEntity instanceof OreProcessingHubBlockEntity hub) {
            return hub.getAE2GridBridge() != null;
        }
        if (blockEntity instanceof MiningItemOutputPortBlockEntity port) {
            return port.getAE2GridBridge() != null;
        }
        if (blockEntity instanceof MiningFluidOutputPortBlockEntity port) {
            return port.getAE2GridBridge() != null;
        }
        return true;
    }

    private static long horizontalDistanceToChunkSquared(BlockPos origin, int chunkX, int chunkZ) {
        long minimumX = (long) chunkX << 4;
        long maximumX = minimumX + 15;
        long minimumZ = (long) chunkZ << 4;
        long maximumZ = minimumZ + 15;
        long dx = origin.getX() < minimumX ? minimumX - origin.getX()
                : Math.max(0L, origin.getX() - maximumX);
        long dz = origin.getZ() < minimumZ ? minimumZ - origin.getZ()
                : Math.max(0L, origin.getZ() - maximumZ);
        return dx * dx + dz * dz;
    }

    private static AE2WirelessGridConnection wirelessConnection(BlockEntity owner) {
        AE2GridNodeBridge bridge = null;
        if (owner instanceof CosmicMiningHubBlockEntity hub) bridge = hub.getAE2GridBridge();
        else if (owner instanceof BiologicalHubBlockEntity hub) bridge = hub.getAE2GridBridge();
        else if (owner instanceof OreProcessingHubBlockEntity hub) bridge = hub.getAE2GridBridge();
        else if (owner instanceof MiningItemOutputPortBlockEntity port) bridge = port.getAE2GridBridge();
        else if (owner instanceof MiningFluidOutputPortBlockEntity port) bridge = port.getAE2GridBridge();
        return bridge instanceof AE2WirelessGridConnection connection ? connection : null;
    }

    private static Target inspectCapability(ServerLevel level, BlockPos pos, BlockEntity blockEntity) {
        if (level == null || pos == null) return null;
        IInWorldGridNodeHost host = level.getCapability(
                AECapabilities.IN_WORLD_GRID_NODE_HOST, pos,
                level.getBlockState(pos), blockEntity);
        return host == null ? null : inspectHost(host);
    }

    private static Target inspectNeoEco(BlockEntity blockEntity) {
        if (!NEO_ECO.available() || !NEO_ECO.driveType().isInstance(blockEntity)) {
            return null;
        }
        try {
            Object nodeValue = NEO_ECO.getMainNode().invoke(blockEntity);
            if (!(nodeValue instanceof IManagedGridNode node)) return null;
            IGridNode current = node.getNode();
            return current == null ? null : new Target(isActiveNode(current) ? current.getGrid() : null, current);
        } catch (InvocationTargetException exception) {
            if (exception.getCause() instanceof Error error) throw error;
            NEO_ECO.logFailure(exception);
            return null;
        } catch (IllegalAccessException | RuntimeException exception) {
            NEO_ECO.logFailure(exception);
            return null;
        }
    }

    record Target(IGrid grid, IGridNode node) {
    }

    record LocatedNode(BlockPos position, IGridNode node) {
    }

    private record LocatedNodeReference(BlockPos position, WeakReference<BlockEntity> owner) {
    }

    private record ChunkCandidate(int chunkX, int chunkZ, long minimumDistanceSquared) {
    }

    private static final class NeoEcoBridge {
        private static final String DRIVE_CLASS =
                "cn.dancingsnow.neoecoae.blocks.entity.storage.ECODriveBlockEntity";
        private final Class<?> driveType;
        private final Method getMainNode;
        private final AtomicBoolean failureLogged = new AtomicBoolean();

        private NeoEcoBridge(Class<?> driveType, Method getMainNode) {
            this.driveType = driveType;
            this.getMainNode = getMainNode;
        }

        static NeoEcoBridge create() {
            try {
                Class<?> type = Class.forName(DRIVE_CLASS, false,
                        AE2WirelessTargetResolver.class.getClassLoader());
                return new NeoEcoBridge(type, type.getMethod("getMainNode"));
            } catch (ReflectiveOperationException | SecurityException | LinkageError ignored) {
                return new NeoEcoBridge(null, null);
            }
        }

        boolean available() {
            return driveType != null;
        }

        Class<?> driveType() {
            return driveType;
        }

        Method getMainNode() {
            return getMainNode;
        }

        void logFailure(Exception exception) {
            if (failureLogged.compareAndSet(false, true)) {
                LOGGER.warn("NeoEcoAE wireless cell bridge failed; target output will pause", exception);
            }
        }
    }
}
