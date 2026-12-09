package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.api.config.Actionable;
import appeng.api.config.OperationMode;
import appeng.api.config.Settings;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.security.IActionSource;
import appeng.api.networking.ticking.TickRateModulation;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.storage.cells.CellState;
import appeng.api.storage.cells.StorageCell;
import appeng.api.util.IConfigManager;
import appeng.me.storage.DriveWatcher;
import appeng.util.prioritylist.IPartitionList;
import com.gugugaga233.dysoncubeprojectaddon.mixin.ae2.IOPortBlockEntityMixin;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.api.Test;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import sonar.fluxnetworks.api.energy.BigNumber;

class DysonIOPortExactTransferTest {
    @ParameterizedTest
    @EnumSource(DysonStorageCellInventory.Kind.class)
    void nativePortMovesWholeAmountsInBothDirections(DysonStorageCellInventory.Kind kind) throws Exception {
        for (OperationMode operation : OperationMode.values()) {
            for (boolean bulk : List.of(false, true)) {
                for (String exponent : List.of("30", "100", "100000000000")) {
                    Fixture fixture = new Fixture(kind, operation, bulk, exponent);
                    TestNativePort port = new TestNativePort(operation);

                    CallbackInfoReturnable<Long> callback = port.transfer(fixture.grid.grid, fixture.portCell);

                    assertTrue(callback.isCancelled());
                    assertEquals(256L, callback.getReturnValue());
                    fixture.assertTransferred();
                }
            }
        }
    }

    @ParameterizedTest
    @EnumSource(DysonStorageCellInventory.Kind.class)
    void dysonPortDispatchMovesWholeAmountsInBothDirections(DysonStorageCellInventory.Kind kind) {
        for (OperationMode operation : OperationMode.values()) {
            for (boolean bulk : List.of(false, true)) {
                Fixture fixture = new Fixture(kind, operation, bulk, "30");

                DysonExactNetworkTransfer.PortTransfer result = DysonExactNetworkTransfer.transferPortCell(
                        new DysonExactNetworkTransfer.TickContext(fixture.grid.grid), fixture.portCell,
                        operation, null, DysonBatchTestSupport.SOURCE);

                assertTrue(result.handled());
                assertTrue(result.changed());
                fixture.assertTransferred();
            }
        }
    }

    @ParameterizedTest
    @EnumSource(DysonStorageCellInventory.Kind.class)
    void mountedAccessRestrictionsBlockBothDirections(DysonStorageCellInventory.Kind kind) {
        for (OperationMode operation : OperationMode.values()) {
            Fixture fixture = new Fixture(kind, operation, true, "30");
            fixture.mount.setAllowInsertion(false);
            fixture.mount.setAllowExtraction(false);
            fixture.mount.setExtractFiltering(true, true);

            DysonExactNetworkTransfer.PortTransfer result = fixture.transfer();

            assertTrue(result.handled());
            assertFalse(result.changed());
            fixture.assertUnchanged();
        }
    }

    @ParameterizedTest
    @EnumSource(DysonStorageCellInventory.Kind.class)
    void mountedPartitionFiltersBlockBothDirections(DysonStorageCellInventory.Kind kind) {
        for (OperationMode operation : OperationMode.values()) {
            Fixture fixture = new Fixture(kind, operation, true, "30");
            fixture.mount.setPartitionList(new IPartitionList() {
                @Override
                public boolean isListed(AEKey key) {
                    return false;
                }

                @Override
                public boolean isEmpty() {
                    return false;
                }

                @Override
                public Iterable<AEKey> getItems() {
                    return List.of();
                }
            });
            fixture.mount.setExtractFiltering(true, true);

            assertFalse(fixture.transfer().changed());

            fixture.assertUnchanged();
        }
    }

    @ParameterizedTest
    @EnumSource(DysonStorageCellInventory.Kind.class)
    void blockedDuplicateMountDoesNotHideAnAllowedMount(DysonStorageCellInventory.Kind kind) {
        for (OperationMode operation : OperationMode.values()) {
            Fixture fixture = new Fixture(kind, operation, true, "30");
            fixture.mount.setAllowInsertion(false);
            fixture.mount.setAllowExtraction(false);
            fixture.mount.setExtractFiltering(true, true);
            fixture.grid.mount(new DriveWatcher(fixture.networkCell, () -> {}), -1);

            assertTrue(fixture.transfer().changed());

            fixture.assertTransferred();
        }
    }

    @Test
    void nativeExactTransfersKeepBudgetForOtherCellsAndStayUrgentUntilNextTick() throws Exception {
        TestNativePort port = new TestNativePort(OperationMode.EMPTY);
        Fixture fixture = new Fixture(DysonStorageCellInventory.Kind.ITEM,
                OperationMode.EMPTY, true, "100");
        port.beginTick();
        for (int cellIndex = 0; cellIndex < 6; cellIndex++) {
            DysonStorageCellInventory cell = cellIndex == 0 ? fixture.portCell
                    : new DysonStorageCellInventory(new ItemStack(Items.STONE), null,
                            DysonStorageCellInventory.Kind.ITEM, true, DysonBatchTestSupport.CONTENTS);
            if (cellIndex != 0) cell.insertExact(fixture.id, fixture.amount, false);
            assertEquals(256L, port.transfer(fixture.grid.grid, cell).getReturnValue());
            assertTrue(cell.exactEntries().isEmpty());
            assertEquals(TickRateModulation.URGENT, port.finishTick(TickRateModulation.IDLE));
        }
        assertEquals(0, fixture.amount.multiplySmallInteger(6).compareTo(
                fixture.networkCell.exactEntries().getFirst().amount()));
        port.beginTick();
        assertEquals(TickRateModulation.SLEEP, port.finishTick(TickRateModulation.SLEEP));
    }

    @Test
    void nativePortLeavesThirdPartyCellDispatchUntouched() throws Exception {
        OrdinaryCell cell = new OrdinaryCell();
        TestNativePort port = new TestNativePort(OperationMode.EMPTY);

        CallbackInfoReturnable<Long> callback = port.transfer(null, cell);

        assertFalse(callback.isCancelled());
        assertEquals(0, cell.calls);
        assertFalse(DysonExactNetworkTransfer.transferNativePortCell(
                null, cell, OperationMode.EMPTY, null, null).handled());
        assertEquals(0, cell.calls);
    }

    @Test
    void exactItemKeyMatchingKeepsPlainItemsAndRejectsCustomComponents() {
        ItemStack namedIron = new ItemStack(Items.IRON_INGOT);
        namedIron.set(DataComponents.CUSTOM_NAME, Component.literal("custom iron"));

        assertEquals(AEItemKey.of(Items.IRON_INGOT).getId(), DysonExactNetworkTransfer.matchingId(
                AEItemKey.of(Items.IRON_INGOT), DysonStorageCellInventory.Kind.ITEM));
        assertNull(DysonExactNetworkTransfer.matchingId(AEItemKey.of(namedIron),
                DysonStorageCellInventory.Kind.ITEM));
    }

    @Test
    void exactFluidKeyMatchingKeepsPlainWaterAndRejectsCustomComponents() {
        FluidStack namedWater = new FluidStack(Fluids.WATER, 1000);
        namedWater.set(DataComponents.CUSTOM_NAME, Component.literal("custom water"));

        assertNull(DysonExactNetworkTransfer.matchingId(AEFluidKey.of(namedWater),
                DysonStorageCellInventory.Kind.FLUID));
        assertEquals(AEFluidKey.of(Fluids.WATER).getId(), DysonExactNetworkTransfer.matchingId(
                AEFluidKey.of(Fluids.WATER), DysonStorageCellInventory.Kind.FLUID));
    }

    private static final class Fixture {
        private final DysonBatchTestSupport.Grid grid = new DysonBatchTestSupport.Grid();
        private final DysonStorageCellInventory portCell;
        private final DysonStorageCellInventory networkCell;
        private final DriveWatcher mount;
        private final ResourceLocation id;
        private final BigNumber amount;
        private final OperationMode operation;

        private Fixture(DysonStorageCellInventory.Kind kind, OperationMode operation,
                        boolean bulk, String exponent) {
            this.operation = operation;
            portCell = new DysonStorageCellInventory(new ItemStack(Items.STONE), null,
                    kind, bulk, DysonBatchTestSupport.CONTENTS);
            networkCell = new DysonStorageCellInventory(new ItemStack(Items.CHEST), null,
                    kind, false, DysonBatchTestSupport.CONTENTS);
            id = kind == DysonStorageCellInventory.Kind.ITEM
                    ? AEItemKey.of(Items.IRON_INGOT).getId() : AEFluidKey.of(Fluids.WATER).getId();
            amount = BigNumber.scientific("7.5", exponent);
            source().insertExact(id, amount, false);
            mount = new DriveWatcher(networkCell, () -> {});
            grid.mount(mount, 0);
        }

        private DysonStorageCellInventory source() {
            return operation == OperationMode.FILL ? networkCell : portCell;
        }

        private DysonStorageCellInventory destination() {
            return operation == OperationMode.FILL ? portCell : networkCell;
        }

        private DysonExactNetworkTransfer.PortTransfer transfer() {
            return DysonExactNetworkTransfer.transferNativePortCell(
                    new DysonExactNetworkTransfer.TickContext(grid.grid), portCell,
                    operation, null, DysonBatchTestSupport.SOURCE);
        }

        private void assertTransferred() {
            assertTrue(source().exactEntries().isEmpty());
            assertEquals(1, destination().exactEntries().size());
            assertEquals(0, amount.compareTo(destination().exactEntries().getFirst().amount()));
            assertEquals(1, grid.cacheInvalidations);
            assertEquals(0, grid.ordinary.insertCalls);
        }

        private void assertUnchanged() {
            assertEquals(0, amount.compareTo(source().exactEntries().getFirst().amount()));
            assertTrue(destination().exactEntries().isEmpty());
            assertEquals(0, grid.cacheInvalidations);
        }
    }

    private static final class TestNativePort extends IOPortBlockEntityMixin {
        private final IConfigManager manager;

        private TestNativePort(OperationMode operation) throws Exception {
            manager = IConfigManager.builder(() -> {})
                    .registerSetting(Settings.OPERATION_MODE, operation).build();
            Field source = IOPortBlockEntityMixin.class.getDeclaredField("mySrc");
            source.setAccessible(true);
            source.set(this, DysonBatchTestSupport.SOURCE);
        }

        @Override
        public IConfigManager getConfigManager() {
            return manager;
        }

        private CallbackInfoReturnable<Long> transfer(IGrid grid, StorageCell cell) throws Exception {
            Method handler = IOPortBlockEntityMixin.class.getDeclaredMethod(
                    "dcpAddon$transferExactCell", IGrid.class, StorageCell.class, long.class,
                    CallbackInfoReturnable.class);
            handler.setAccessible(true);
            CallbackInfoReturnable<Long> callback = new CallbackInfoReturnable<>("transferContents", true);
            handler.invoke(this, grid, cell, 256L, callback);
            return callback;
        }

        private void beginTick() throws Exception {
            Method handler = IOPortBlockEntityMixin.class.getDeclaredMethod(
                    "dcpAddon$beginExactTick", IGridNode.class, int.class, CallbackInfoReturnable.class);
            handler.setAccessible(true);
            handler.invoke(this, null, 1, new CallbackInfoReturnable<TickRateModulation>("tickingRequest", true));
        }

        private TickRateModulation finishTick(TickRateModulation original) throws Exception {
            Method handler = IOPortBlockEntityMixin.class.getDeclaredMethod(
                    "dcpAddon$finishExactTick", IGridNode.class, int.class, CallbackInfoReturnable.class);
            handler.setAccessible(true);
            CallbackInfoReturnable<TickRateModulation> callback =
                    new CallbackInfoReturnable<>("tickingRequest", true, original);
            handler.invoke(this, null, 1, callback);
            return callback.getReturnValue();
        }
    }

    private static final class OrdinaryCell implements StorageCell {
        private int calls;

        @Override
        public long insert(AEKey key, long amount, Actionable mode, IActionSource source) {
            calls++;
            return 0L;
        }

        @Override
        public long extract(AEKey key, long amount, Actionable mode, IActionSource source) {
            calls++;
            return 0L;
        }

        @Override
        public CellState getStatus() {
            calls++;
            return CellState.EMPTY;
        }

        @Override
        public double getIdleDrain() {
            return 0.0;
        }

        @Override
        public void persist() {
            calls++;
        }

        @Override
        public Component getDescription() {
            return Component.literal("ordinary I/O test cell");
        }
    }
}
