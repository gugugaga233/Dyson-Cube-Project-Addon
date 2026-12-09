package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonBatchTestSupport.cell;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.me.storage.DriveWatcher;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.BigNumber;

class DysonExactNetworkTransferTest {
    private static final ResourceLocation IRON = ResourceLocation.parse("minecraft:iron_ingot");
    private static final ResourceLocation WATER = ResourceLocation.parse("minecraft:water");

    @Test
    void transfersWholeBigNumberAmountWithoutLongSizedChunks() {
        DysonStorageCellInventory source = cell();
        DysonStorageCellInventory destination = cell(new ItemStack(Items.CHEST));
        BigNumber amount = BigNumber.scientific("1", "100");
        source.insertExact(IRON, amount, false);

        BigNumber transferred = DysonExactNetworkTransfer.transferExact(
                source, destination, IRON, amount);

        assertEquals(0, amount.compareTo(transferred));
        assertEquals(0, source.exactEntries().size());
        assertEquals(0, amount.compareTo(destination.exactEntries().getFirst().amount()));
    }

    @Test
    void ioPortMovesAmountsAboveLongMaxDirectlyBetweenDysonCells() {
        var grid = new DysonBatchTestSupport.Grid();
        DysonStorageCellInventory source = cell();
        DysonStorageCellInventory destination = cell(new ItemStack(Items.CHEST));
        BigNumber amount = BigNumber.scientific("9", "100");
        assertTrue(amount.compareTo(BigNumber.valueOf(Long.MAX_VALUE)) > 0);
        source.insertExact(IRON, amount, false);
        CountingDriveWatcher mounted = new CountingDriveWatcher(destination);
        grid.mount(mounted, 0);
        grid.mount(new CountingDriveWatcher(destination), 0);

        boolean moved = DysonExactNetworkTransfer.emptyCellToNetwork(
                new DysonExactNetworkTransfer.TickContext(grid.grid), source, null, DysonBatchTestSupport.SOURCE);

        assertTrue(moved);
        assertTrue(source.exactEntries().isEmpty());
        assertEquals(0, amount.compareTo(destination.exactEntries().getFirst().amount()));
        assertEquals(0, mounted.insertCalls);
        assertEquals(0, mounted.extractCalls);
        assertEquals(0, grid.ordinary.insertCalls);
        assertEquals(1, grid.cacheInvalidations);
    }

    @Test
    void fillsDysonCellsFromMountedStorageInOneBigNumberTransferForItemsAndFluids() {
        for (DysonStorageCellInventory.Kind kind : DysonStorageCellInventory.Kind.values()) {
            var grid = new DysonBatchTestSupport.Grid();
            ItemStack sourceStack = new ItemStack(Items.STONE);
            ItemStack destinationStack = new ItemStack(Items.CHEST);
            DysonStorageCellInventory source = typedCell(sourceStack, kind);
            DysonStorageCellInventory destination = typedCell(destinationStack, kind);
            ResourceLocation id = kind == DysonStorageCellInventory.Kind.ITEM ? IRON : WATER;
            BigNumber amount = BigNumber.scientific("7.5", "100000000000");
            source.insertExact(id, amount, false);
            CountingDriveWatcher mounted = new CountingDriveWatcher(source);
            grid.mount(mounted, 0);

            assertTrue(DysonExactNetworkTransfer.fillCellFromNetwork(
                    new DysonExactNetworkTransfer.TickContext(grid.grid), destination,
                    null, DysonBatchTestSupport.SOURCE));

            assertTrue(source.exactEntries().isEmpty());
            assertTrue(typedCell(sourceStack, kind).exactEntries().isEmpty());
            assertEquals(0, amount.compareTo(destination.exactEntries().getFirst().amount()));
            assertEquals(0, amount.compareTo(typedCell(destinationStack, kind).exactEntries().getFirst().amount()));
            assertEquals(0, mounted.insertCalls);
            assertEquals(0, mounted.extractCalls);
            assertEquals(0, grid.ordinary.insertCalls);
            assertEquals(1, grid.mountCalls);
            assertEquals(1, grid.cacheInvalidations);
        }
    }

    @Test
    void emptiesHugeItemAndFluidCellsIntoTheHighestPriorityDysonStorage() {
        for (DysonStorageCellInventory.Kind kind : DysonStorageCellInventory.Kind.values()) {
            var grid = new DysonBatchTestSupport.Grid();
            DysonStorageCellInventory source = typedCell(new ItemStack(Items.STONE), kind);
            DysonStorageCellInventory lower = typedCell(new ItemStack(Items.CHEST), kind);
            DysonStorageCellInventory higher = typedCell(new ItemStack(Items.BARREL), kind);
            ResourceLocation id = kind == DysonStorageCellInventory.Kind.ITEM ? IRON : WATER;
            BigNumber amount = BigNumber.scientific("1", "100000000000");
            source.insertExact(id, amount, false);
            CountingDriveWatcher highMount = new CountingDriveWatcher(higher);
            grid.mount(new CountingDriveWatcher(lower), -5);
            grid.mount(highMount, 10);

            assertTrue(DysonExactNetworkTransfer.emptyCellToNetwork(
                    new DysonExactNetworkTransfer.TickContext(grid.grid), source,
                    null, DysonBatchTestSupport.SOURCE));

            assertTrue(source.exactEntries().isEmpty());
            assertTrue(lower.exactEntries().isEmpty());
            assertEquals(0, amount.compareTo(higher.exactEntries().getFirst().amount()));
            assertEquals(0, highMount.insertCalls);
            assertEquals(0, highMount.extractCalls);
            assertEquals(0, grid.ordinary.insertCalls);
        }
    }

    @Test
    void cachesMountedCellDiscoveryOncePerTickAcrossKindsAndDeduplicatesDriveWrappers() {
        var grid = new DysonBatchTestSupport.Grid();
        DysonStorageCellInventory lower = cell();
        DysonStorageCellInventory higher = cell(new ItemStack(Items.CHEST));
            DysonStorageCellInventory fluid = typedCell(new ItemStack(Items.BUCKET),
                DysonStorageCellInventory.Kind.FLUID);
        grid.mount(new CountingDriveWatcher(lower), -5);
        grid.mount(new CountingDriveWatcher(higher), 10);
        grid.mount(new CountingDriveWatcher(higher), 0);
        grid.mount(new CountingDriveWatcher(fluid), 0);
        var context = new DysonExactNetworkTransfer.TickContext(grid.grid);

        assertEquals(List.of(higher, lower), context.driveCells(DysonStorageCellInventory.Kind.ITEM));
        assertSame(context.driveCells(DysonStorageCellInventory.Kind.ITEM),
                context.driveCells(DysonStorageCellInventory.Kind.ITEM));
        assertEquals(List.of(fluid), context.driveCells(DysonStorageCellInventory.Kind.FLUID));
        assertEquals(1, grid.mountCalls);
        assertEquals(1, grid.nodeScanCalls);

        DysonStorageCellInventory added = cell(new ItemStack(Items.BARREL));
        grid.mount(new CountingDriveWatcher(added), 20);
        assertEquals(List.of(higher, lower), context.driveCells(DysonStorageCellInventory.Kind.ITEM));
        assertEquals(List.of(added, higher, lower), new DysonExactNetworkTransfer.TickContext(grid.grid)
                .driveCells(DysonStorageCellInventory.Kind.ITEM));
        assertEquals(2, grid.mountCalls);
        assertEquals(2, grid.nodeScanCalls);
    }

    @Test
    void excludesInactiveNodesAndDoesNotTransferACellIntoItself() {
        var grid = new DysonBatchTestSupport.Grid();
        DysonStorageCellInventory source = cell();
        BigNumber amount = BigNumber.scientific("1", "100");
        source.insertExact(IRON, amount, false);
        grid.mount(new CountingDriveWatcher(source), 0);
        grid.active = false;
        assertTrue(new DysonExactNetworkTransfer.TickContext(grid.grid)
                .driveCells(DysonStorageCellInventory.Kind.ITEM).isEmpty());
        assertEquals(0, grid.mountCalls);

        grid.active = true;
        assertFalse(DysonExactNetworkTransfer.emptyCellToNetwork(
                new DysonExactNetworkTransfer.TickContext(grid.grid), source,
                null, DysonBatchTestSupport.SOURCE));
        assertEquals(0, amount.compareTo(source.exactEntries().getFirst().amount()));
        assertEquals(0, grid.cacheInvalidations);
    }

    @Test
    void keepsHugeAmountsPendingWhenOnlyTheFiniteLongInterfaceIsAvailable() {
        var grid = new DysonBatchTestSupport.Grid();
        DysonStorageCellInventory source = cell();
        BigNumber amount = BigNumber.scientific("1", "100000000000");
        source.insertExact(IRON, amount, false);

        assertFalse(DysonExactNetworkTransfer.emptyCellToNetwork(
                new DysonExactNetworkTransfer.TickContext(grid.grid), source,
                null, DysonBatchTestSupport.SOURCE));

        assertEquals(0, DysonExactNetworkTransfer.finiteNetworkRequest(amount));
        assertEquals(0, grid.ordinary.insertCalls);
        assertEquals(0, amount.compareTo(source.exactEntries().getFirst().amount()));
    }

    private static DysonStorageCellInventory typedCell(ItemStack stack, DysonStorageCellInventory.Kind kind) {
        return new DysonStorageCellInventory(stack, null, kind, true, DysonBatchTestSupport.CONTENTS);
    }

    private static final class CountingDriveWatcher extends DriveWatcher {
        private int insertCalls;
        private int extractCalls;

        private CountingDriveWatcher(DysonStorageCellInventory cell) {
            super(cell, () -> {});
        }

        @Override
        public long insert(AEKey key, long amount, Actionable mode, IActionSource source) {
            if (mode == Actionable.MODULATE) insertCalls++;
            return super.insert(key, amount, mode, source);
        }

        @Override
        public long extract(AEKey key, long amount, Actionable mode, IActionSource source) {
            if (mode == Actionable.MODULATE) extractCalls++;
            return super.extract(key, amount, mode, source);
        }
    }

    @Test
    void precisionSwallowedDebitTransfersRequestedAmountUnderFluxPrecision() {
        DysonStorageCellInventory source = cell();
        DysonStorageCellInventory destination = cell(new ItemStack(Items.CHEST));
        BigNumber stored = BigNumber.scientific("1", "100");
        source.insertExact(IRON, stored, false);

        BigNumber transferred = DysonExactNetworkTransfer.transferExact(
                source, destination, IRON, BigNumber.valueOf(1L));

        assertEquals(0, BigNumber.valueOf(1L).compareTo(transferred));
        assertEquals(0, stored.compareTo(source.exactEntries().getFirst().amount()));
        assertEquals(0, BigNumber.valueOf(1L).compareTo(
                destination.exactEntries().getFirst().amount()));
    }

    @Test
    void refundsTheUnacceptedRemainderAfterDestinationPartialAcceptance() {
        DysonStorageCellInventory source = cell();
        BigNumber initial = BigNumber.valueOf(20L);
        source.insertExact(IRON, initial, false);
        PartialStorage destination = new PartialStorage(BigNumber.valueOf(4L));

        BigNumber transferred = DysonExactNetworkTransfer.transferExact(
                source, destination, IRON, BigNumber.valueOf(10L));

        assertEquals(0, BigNumber.valueOf(4L).compareTo(transferred));
        assertEquals(0, BigNumber.valueOf(16L).compareTo(source.exactEntries().getFirst().amount()));
        assertEquals(0, BigNumber.valueOf(4L).compareTo(destination.amount));
    }

    private static final class PartialStorage implements DysonCellStorage {
        private final BigNumber acceptanceLimit;
        private BigNumber amount = new BigNumber(0L);

        private PartialStorage(BigNumber acceptanceLimit) {
            this.acceptanceLimit = acceptanceLimit;
        }

        @Override
        public void rebindStack(ItemStack stack, boolean contentsChanged) {
        }

        @Override
        public DysonStorageCellInventory.Kind kind() {
            return DysonStorageCellInventory.Kind.ITEM;
        }

        @Override
        public List<DysonStorageCellInventory.ExactEntry> exactEntries() {
            return amount.signum() <= 0 ? List.of()
                    : List.of(new DysonStorageCellInventory.ExactEntry(IRON, amount));
        }

        @Override
        public BigNumber insertExact(ResourceLocation id, BigNumber incoming, boolean simulate) {
            if (!IRON.equals(id) || incoming.signum() <= 0) return new BigNumber(0L);
            if (simulate) return incoming.deepCopy();
            BigNumber accepted = incoming.compareTo(acceptanceLimit) > 0
                    ? acceptanceLimit.deepCopy() : incoming.deepCopy();
            amount.add(accepted.deepCopy());
            return accepted;
        }

        @Override
        public BigNumber extractExact(ResourceLocation id, BigNumber maximum, boolean simulate) {
            return new BigNumber(0L);
        }

        @Override
        public void beginBatch() {
        }

        @Override
        public void endBatch() {
        }

        @Override
        public boolean isBulk() {
            return true;
        }
    }
}
