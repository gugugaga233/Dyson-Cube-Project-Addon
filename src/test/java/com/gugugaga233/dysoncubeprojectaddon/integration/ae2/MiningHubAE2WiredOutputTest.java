package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.storage.IStorageProvider;
import appeng.api.storage.MEStorage;
import appeng.me.storage.DriveWatcher;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.AbsoluteMiningInventory;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingExportSettings;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.core.Direction;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.BigNumber;

class MiningHubAE2WiredOutputTest {
    private static AEItemKey stone;
    private static AEFluidKey water;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        stone = AEItemKey.of(Items.STONE);
        water = AEFluidKey.of(Fluids.WATER);
    }

    @Test
    void everyWiredFaceFindsMountedDysonCellsAndTransfersWholeItemAndFluidCaches() {
        for (Direction direction : Direction.values()) {
            for (var cellKind : DysonStorageCellInventory.Kind.values()) {
                var grid = new DysonBatchTestSupport.Grid();
                var cell = cell(cellKind);
                grid.mount(new DriveWatcher(cell, () -> { }), 7);
                var target = wiredTarget(grid, direction);
                AEKey key = cellKind == DysonStorageCellInventory.Kind.ITEM ? stone : water;
                var kind = cellKind == DysonStorageCellInventory.Kind.ITEM
                        ? OreProcessingExportSettings.Kind.MINED_ITEM
                        : OreProcessingExportSettings.Kind.FLUID;
                BigNumber amount = BigNumber.scientific("1", "100000000000");
                var source = source(key, amount);
                var settings = enabled(key, kind, "");
                assertTrue(target.grid().getActiveMachines(IStorageProvider.class).isEmpty());

                assertTrue(push(target, settings, kind, source, key, grid.ordinary));

                assertTrue(stored(source, key).isZero());
                assertEquals(0, amount.compareTo(cell.exactEntries().getFirst().amount()));
                assertEquals(0, grid.ordinary.insertCalls);
                assertEquals(1, grid.mountCalls);
                assertEquals(1, grid.nodeScanCalls);
                String rulesTag = kind == OreProcessingExportSettings.Kind.FLUID
                        ? "fluidRules" : "minedItemRules";
                var rule = settings.save().getList(rulesTag, Tag.TAG_COMPOUND).getCompound(0);
                assertEquals(0, amount.compareTo(BigNumber.fromTag(rule.getCompound("transferredExact"))));
            }
        }
    }

    @Test
    void exactWiredQuotaAllowsASmallTransferAbsorbedByTheSourcePrecision() {
        var grid = new DysonBatchTestSupport.Grid();
        var cell = cell(DysonStorageCellInventory.Kind.ITEM);
        grid.mount(new DriveWatcher(cell, () -> { }), 0);
        var target = wiredTarget(grid, Direction.SOUTH);
        var kind = OreProcessingExportSettings.Kind.MINED_ITEM;
        var settings = enabled(stone, kind, "50");
        BigNumber amount = BigNumber.scientific("1", "100000000000");
        var source = source(stone, amount);

        assertTrue(push(target, settings, kind, source, stone, grid.ordinary));
        assertFalse(push(target, settings, kind, source, stone, grid.ordinary));

        assertEquals(0, amount.compareTo(source.getItemAmount(stone.getId())));
        assertEquals(0, BigNumber.valueOf(50).compareTo(cell.exactEntries().getFirst().amount()));
        assertEquals(0, settings.quote(stone.getId(), kind, 100));
        assertEquals(0, grid.ordinary.insertCalls);
    }

    @Test
    void finiteDestinationAcceptsPartialQuotaAndReturnsTheUnacceptedReservation() {
        for (var kind : List.of(OreProcessingExportSettings.Kind.MINED_ITEM,
                OreProcessingExportSettings.Kind.PROCESSED_ITEM,
                OreProcessingExportSettings.Kind.FLUID)) {
            var grid = new DysonBatchTestSupport.Grid();
            var target = wiredTarget(grid, Direction.NORTH);
            AEKey key = kind == OreProcessingExportSettings.Kind.FLUID ? water : stone;
            var network = new DysonBatchTestSupport.Ordinary(key, 30, 0);
            var source = source(key, BigNumber.valueOf(100));
            var settings = enabled(key, kind, "50");

            assertTrue(push(target, settings, kind, source, key, network));
            assertFalse(push(target, settings, kind, source, key, network));

            assertEquals(30, network.inserted);
            assertEquals(0, BigNumber.valueOf(70).compareTo(stored(source, key)));
            assertEquals(20, settings.quote(key.getId(), kind, 100));
        }
    }

    @Test
    void finiteDestinationRejectionOrExceptionRestoresCacheAndPreservesQuota() {
        for (boolean fail : List.of(false, true)) {
            var grid = new DysonBatchTestSupport.Grid();
            var target = wiredTarget(grid, Direction.UP);
            var source = source(stone, BigNumber.valueOf(100));
            var kind = OreProcessingExportSettings.Kind.MINED_ITEM;
            var settings = enabled(stone, kind, "50");
            MEStorage network = new MEStorage() {
                @Override
                public Component getDescription() {
                    return Component.literal("rejecting storage");
                }

                @Override
                public long insert(AEKey key, long amount, Actionable mode, IActionSource actionSource) {
                    if (mode == Actionable.SIMULATE) return amount;
                    if (fail) throw new IllegalStateException("destination rejected output");
                    return 0;
                }
            };

            assertFalse(push(target, settings, kind, source, stone, network));

            assertEquals(0, BigNumber.valueOf(100).compareTo(source.getItemAmount(stone.getId())));
            assertEquals(50, settings.quote(stone.getId(), kind, 100));
        }
    }

    @Test
    void inactiveStorageNodeRetainsHugeCacheUntilTheProviderReturns() {
        var grid = new DysonBatchTestSupport.Grid();
        var cell = cell(DysonStorageCellInventory.Kind.ITEM);
        grid.mount(new DriveWatcher(cell, () -> { }), 0);
        var target = wiredTarget(grid, Direction.DOWN);
        var kind = OreProcessingExportSettings.Kind.MINED_ITEM;
        var settings = enabled(stone, kind, "");
        BigNumber amount = BigNumber.scientific("1", "100000000000");
        var source = source(stone, amount);
        grid.active = false;

        assertFalse(push(target, settings, kind, source, stone, grid.ordinary));
        assertTrue(cell.exactEntries().isEmpty());
        assertEquals(0, amount.compareTo(source.getItemAmount(stone.getId())));
        assertEquals(0, grid.mountCalls);

        grid.active = true;
        assertTrue(push(target, settings, kind, source, stone, grid.ordinary));
        assertTrue(source.getItemAmount(stone.getId()).isZero());
        assertEquals(0, amount.compareTo(cell.exactEntries().getFirst().amount()));
        assertEquals(0, grid.ordinary.insertCalls);
    }

    @Test
    void wiredExactOutputHonorsTheMountedStorageInsertionFilter() {
        var grid = new DysonBatchTestSupport.Grid();
        var cell = cell(DysonStorageCellInventory.Kind.ITEM);
        grid.mount(new DriveWatcher(cell, () -> { }) {
            @Override
            public long insert(AEKey key, long amount, Actionable mode, IActionSource actionSource) {
                return 0;
            }
        }, 0);
        var target = wiredTarget(grid, Direction.WEST);
        var kind = OreProcessingExportSettings.Kind.MINED_ITEM;
        var settings = enabled(stone, kind, "");
        BigNumber amount = BigNumber.scientific("1", "100000000000");
        var source = source(stone, amount);

        assertFalse(push(target, settings, kind, source, stone, grid.ordinary));

        assertTrue(cell.exactEntries().isEmpty());
        assertEquals(0, amount.compareTo(source.getItemAmount(stone.getId())));
        assertEquals(stone.getId() + ",true,,0", settings.encodeRules(kind));
        assertEquals(0, grid.ordinary.insertCalls);
    }

    @Test
    void finiteStorageDoesNotPretendToDrainAHugeCacheThroughLongWindows() {
        var grid = new DysonBatchTestSupport.Grid();
        var target = wiredTarget(grid, Direction.EAST);
        var kind = OreProcessingExportSettings.Kind.MINED_ITEM;
        var settings = enabled(stone, kind, "");
        var network = new DysonBatchTestSupport.Ordinary(stone, Long.MAX_VALUE, 0);
        BigNumber amount = BigNumber.scientific("1", "100000000000");
        var source = source(stone, amount);

        assertFalse(push(target, settings, kind, source, stone, network));

        assertEquals(0, amount.compareTo(source.getItemAmount(stone.getId())));
        assertEquals(0, network.insertCalls);
        assertEquals(stone.getId() + ",true,,0", settings.encodeRules(kind));
    }

    private static AE2WirelessTargetResolver.Target wiredTarget(DysonBatchTestSupport.Grid grid,
                                                                Direction direction) {
        var hub = new AE2ConnectionTestSupport.Node(true, true);
        var cable = new AE2ConnectionTestSupport.Node(false, true);
        hub.grid = grid.grid;
        cable.grid = grid.grid;
        AE2ConnectionTestSupport.connect(hub, cable, direction);
        var target = AE2WirelessTargetResolver.resolveConnection(hub.target(), hub, hub::target,
                () -> { throw new AssertionError("wired output must retain its connected network"); });
        assertNotNull(target);
        assertSame(grid.grid, target.grid());
        assertEquals(0, hub.attempts);
        assertFalse(hub.hasWirelessConnection());
        return target;
    }

    private static boolean push(AE2WirelessTargetResolver.Target target,
                                OreProcessingExportSettings settings,
                                OreProcessingExportSettings.Kind kind,
                                AbsoluteMiningInventory source, AEKey key, MEStorage network) {
        var mounts = DysonExactNetworkTransfer.batchStorages(target.grid());
        return MiningHubAE2WirelessOutput.withBatchedExactStorages(mounts, () ->
                MiningHubAE2WirelessOutput.pushEntry(settings, key.getId(), kind, source, key,
                        target.grid(), network, List.of(), mounts,
                        IActionSource.ofMachine(() -> target.node())));
    }

    private static DysonStorageCellInventory cell(DysonStorageCellInventory.Kind kind) {
        return new DysonStorageCellInventory(new ItemStack(Items.CHEST), null, kind, true,
                DysonBatchTestSupport.CONTENTS);
    }

    private static AbsoluteMiningInventory source(AEKey key, BigNumber amount) {
        var source = new AbsoluteMiningInventory();
        if (key instanceof AEItemKey item) source.addItem(item.toStack(), amount);
        else source.addFluid(new FluidStack(Fluids.WATER, 1), amount);
        return source;
    }

    private static BigNumber stored(AbsoluteMiningInventory source, AEKey key) {
        return key instanceof AEItemKey ? source.getItemAmount(key.getId())
                : source.getFluidAmount(key.getId());
    }

    private static OreProcessingExportSettings enabled(AEKey key,
                                                       OreProcessingExportSettings.Kind kind,
                                                       String quota) {
        var settings = new OreProcessingExportSettings();
        assertTrue(settings.configure(key.getId(), kind, true, quota));
        return settings;
    }
}
