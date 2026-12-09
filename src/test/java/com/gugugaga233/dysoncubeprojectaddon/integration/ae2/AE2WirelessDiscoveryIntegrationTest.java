package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.api.networking.IGridNode;
import appeng.api.networking.IInWorldGridNodeHost;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.me.storage.DriveWatcher;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.AE2ConnectionTestSupport.Node;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.AbsoluteMiningInventory;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingExportSettings;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.BigNumber;

class AE2WirelessDiscoveryIntegrationTest {
    private static final BlockPos ORIGIN = new BlockPos(0, 64, 0);
    private static final BlockPos NEAREST = new BlockPos(2, 64, 0);
    private static final BlockPos FARTHER = new BlockPos(64, 64, 0);

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void vanishedNearestHostImmediatelyDiscoversAnExistingFartherNetwork() throws Exception {
        var fixture = new Discovery();
        var nearest = new Node(true, true);
        var farther = new Node(true, true);
        fixture.add(NEAREST, Direction.NORTH, nearest.api);
        fixture.add(FARTHER, Direction.SOUTH, farther.api);
        assertSame(nearest.api, fixture.discover().node());

        fixture.remove(NEAREST);

        var rediscovered = fixture.discover();
        assertNotNull(rediscovered, "stale nearest references must trigger a loaded-chunk rescan");
        assertSame(farther.api, rediscovered.node());
        assertEquals(100L, fixture.level.getGameTime());
    }

    @Test
    void inactiveCachedHostDoesNotHideAFartherPoweredNetwork() throws Exception {
        var fixture = new Discovery();
        var nearest = new Node(true, true);
        var farther = new Node(true, true);
        fixture.add(NEAREST, Direction.UP, nearest.api);
        fixture.add(FARTHER, Direction.DOWN, farther.api);
        assertSame(nearest.api, fixture.discover().node());

        nearest.grid = AE2ConnectionTestSupport.grid(false);

        var rediscovered = fixture.discover();
        assertNotNull(rediscovered);
        assertSame(farther.api, rediscovered.node());
    }

    @Test
    void replacementAtTheCachedPositionCannotReuseThePreviousHostNode() throws Exception {
        var fixture = new Discovery();
        var previous = new Node(true, true);
        var replacement = new Node(true, true);
        fixture.add(NEAREST, Direction.WEST, previous.api);
        assertSame(previous.api, fixture.discover().node());

        fixture.add(NEAREST, Direction.EAST, replacement.api);

        var rediscovered = fixture.discover();
        assertNotNull(rediscovered);
        assertSame(replacement.api, rediscovered.node());
    }

    @Test
    void genuinelyEmptyDiscoveryRetainsItsNegativeCacheWithoutDuplicateScans() throws Exception {
        var fixture = new Discovery();
        assertNull(fixture.discover());
        int initialLookups = fixture.chunks.lookups;
        assertTrue(initialLookups > 0);

        assertNull(fixture.discover());
        assertEquals(initialLookups, fixture.chunks.lookups);
        var appeared = new Node(true, true);
        fixture.add(FARTHER, Direction.NORTH, appeared.api);
        assertNull(fixture.discover());
        assertEquals(initialLookups, fixture.chunks.lookups);

        fixture.level.gameTime += 10L;
        assertSame(appeared.api, fixture.discover().node());
    }

    @Test
    void rediscoveredGridReceivesWholeBigNumberItemsAndFluidsWithoutFiniteFallback() throws Exception {
        for (var cellKind : DysonStorageCellInventory.Kind.values()) {
            for (Direction face : Direction.values()) {
                var fixture = new Discovery();
                var local = new Node(true, false);
                var original = new Node(true, true);
                var replacement = new Node(true, true);
                var grid = new DysonBatchTestSupport.Grid();
                replacement.grid = grid.grid;
                fixture.add(NEAREST, face, original.api);
                fixture.add(FARTHER, face, replacement.api);
                assertNotNull(AE2WirelessTargetResolver.resolveConnection(local.target(), local,
                        local::target, fixture::discover));
                local.connections.getFirst().destroy();
                fixture.remove(NEAREST);

                var target = AE2WirelessTargetResolver.resolveConnection(local.target(), local,
                        local::target, fixture::discover);

                assertNotNull(target, face.name());
                assertSame(local.api, target.node());
                assertSame(grid.grid, target.grid());
                assertEquals(2, local.attempts);
                AtomicInteger saves = new AtomicInteger();
                ItemStack cellStack = new ItemStack(Items.CHEST);
                var cell = new DysonStorageCellInventory(cellStack, saves::incrementAndGet,
                        cellKind, true, DysonBatchTestSupport.CONTENTS);
                grid.mount(new DriveWatcher(cell, () -> { }), 0);
                AEKey key = cellKind == DysonStorageCellInventory.Kind.ITEM
                        ? AEItemKey.of(Items.IRON_INGOT) : AEFluidKey.of(Fluids.WATER);
                var kind = cellKind == DysonStorageCellInventory.Kind.ITEM
                        ? OreProcessingExportSettings.Kind.MINED_ITEM : OreProcessingExportSettings.Kind.FLUID;
                var source = new AbsoluteMiningInventory();
                BigNumber huge = BigNumber.scientific("1", "100000000000");
                if (cellKind == DysonStorageCellInventory.Kind.ITEM) {
                    source.addItem(new ItemStack(Items.IRON_INGOT), huge);
                } else {
                    source.addFluid(new FluidStack(Fluids.WATER, 1), huge);
                }
                var settings = new OreProcessingExportSettings();
                assertTrue(settings.configure(key.getId(), kind, true, ""));
                var mounts = DysonExactNetworkTransfer.batchStorages(target.grid());

                assertTrue(MiningHubAE2WirelessOutput.withBatchedExactStorages(mounts, () ->
                        MiningHubAE2WirelessOutput.pushEntry(settings, key.getId(), kind, source, key,
                                target.grid(), grid.ordinary, List.of(), mounts,
                                IActionSource.ofMachine(() -> target.node()))));

                assertTrue(cellKind == DysonStorageCellInventory.Kind.ITEM
                        ? source.getItemAmount(key.getId()).isZero() : source.getFluidAmount(key.getId()).isZero());
                var reloaded = new DysonStorageCellInventory(cellStack, null,
                        cellKind, true, DysonBatchTestSupport.CONTENTS);
                assertEquals(0, huge.compareTo(reloaded.getExactAmount(key.getId())));
                assertEquals(1, saves.get());
                assertEquals(0, grid.ordinary.insertCalls);
                assertEquals(1, grid.mountCalls);
            }
        }
    }

    private static final class Discovery {
        private final DiscoveryLevel level;
        private final LoadedChunks chunks;
        private final BlockEntity owner;
        private final Method discover;

        private Discovery() throws ReflectiveOperationException {
            level = allocate(DiscoveryLevel.class);
            chunks = allocate(LoadedChunks.class);
            chunks.loaded = new HashMap<>();
            level.chunks = chunks;
            level.gameTime = 100L;
            owner = add(ORIGIN, null, null);
            discover = AE2WirelessTargetResolver.class.getDeclaredMethod(
                    "discoverNetwork", ServerLevel.class, BlockPos.class, BlockEntity.class);
            discover.setAccessible(true);
        }

        private BlockEntity add(BlockPos position, Direction face, IGridNode node)
                throws ReflectiveOperationException {
            long chunkPosition = ChunkPos.asLong(position.getX() >> 4, position.getZ() >> 4);
            LoadedChunk chunk = chunks.loaded.get(chunkPosition);
            if (chunk == null) {
                chunk = allocate(LoadedChunk.class);
                chunk.entities = new HashMap<>();
                chunks.loaded.put(chunkPosition, chunk);
            }
            var host = new NodeHost(position, face, node);
            chunk.entities.put(position, host);
            return host;
        }

        private void remove(BlockPos position) {
            chunks.loaded.get(ChunkPos.asLong(position.getX() >> 4, position.getZ() >> 4))
                    .entities.remove(position);
        }

        private AE2WirelessTargetResolver.Target discover() {
            try {
                return (AE2WirelessTargetResolver.Target) discover.invoke(null, level, ORIGIN, owner);
            } catch (InvocationTargetException exception) {
                throw new AssertionError("loaded-chunk discovery failed", exception.getCause());
            } catch (ReflectiveOperationException exception) {
                throw new AssertionError(exception);
            }
        }
    }

    private static final class NodeHost extends BlockEntity implements IInWorldGridNodeHost {
        private final Direction face;
        private final IGridNode node;

        private NodeHost(BlockPos position, Direction face, IGridNode node) {
            super(BlockEntityType.CHEST, position, Blocks.CHEST.defaultBlockState());
            this.face = face;
            this.node = node;
        }

        @Override
        public IGridNode getGridNode(Direction direction) {
            return direction == face ? node : null;
        }
    }

    private static final class DiscoveryLevel extends ServerLevel {
        private LoadedChunks chunks;
        private long gameTime;

        private DiscoveryLevel() {
            super(null, null, null, null, Level.OVERWORLD, null, null, false, 0, List.of(), false, null);
            throw new AssertionError("discovery fixture must not start a game world");
        }

        @Override public ServerChunkCache getChunkSource() { return chunks; }
        @Override public long getGameTime() { return gameTime; }
        @Override public BlockState getBlockState(BlockPos position) { return Blocks.CHEST.defaultBlockState(); }
    }

    private static final class LoadedChunks extends ServerChunkCache {
        private Map<Long, LoadedChunk> loaded;
        private int lookups;

        private LoadedChunks() {
            super(null, null, null, null, null, null, 0, 0, false, null, null, null);
            throw new AssertionError("discovery fixture must not start a chunk source");
        }

        @Override
        public LevelChunk getChunkNow(int chunkX, int chunkZ) {
            lookups++;
            return loaded.get(ChunkPos.asLong(chunkX, chunkZ));
        }

        @Override
        public ChunkAccess getChunk(int chunkX, int chunkZ, ChunkStatus status, boolean load) {
            throw new AssertionError("wireless discovery must not load or generate chunks");
        }
    }

    private static final class LoadedChunk extends LevelChunk {
        private Map<BlockPos, BlockEntity> entities;

        private LoadedChunk() {
            super(null, null);
            throw new AssertionError("discovery fixture must not construct a game chunk");
        }

        @Override public Map<BlockPos, BlockEntity> getBlockEntities() { return entities; }
    }

    private static <T> T allocate(Class<T> type) throws ReflectiveOperationException {
        Class<?> unsafeType = Class.forName("sun.misc.Unsafe");
        Field singleton = unsafeType.getDeclaredField("theUnsafe");
        singleton.setAccessible(true);
        return type.cast(unsafeType.getMethod("allocateInstance", Class.class)
                .invoke(singleton.get(null), type));
    }
}
