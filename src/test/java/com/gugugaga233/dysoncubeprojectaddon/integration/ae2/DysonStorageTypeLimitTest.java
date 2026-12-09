package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.api.config.Actionable;
import appeng.api.networking.IGrid;
import appeng.api.networking.energy.IEnergyService;
import appeng.api.networking.security.IActionSource;
import appeng.api.networking.storage.IStorageService;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.api.storage.MEStorage;
import appeng.api.storage.cells.CellState;
import appeng.me.storage.DriveWatcher;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetaryLightningResource;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import sonar.fluxnetworks.api.energy.BigNumber;

@Isolated("Temporarily replaces the optional native lightning key cache")
class DysonStorageTypeLimitTest {
    private static final int TYPE_FIXTURE_SIZE = 300;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void allFourCellKindsInsertReloadExtractAndTransferBeyondTheOldLimit() {
        for (DysonStorageCellInventory.Kind kind : DysonStorageCellInventory.Kind.values()) {
            for (boolean bulk : new boolean[] {false, true}) {
                ItemStack sourceStack = new ItemStack(Items.STONE);
                ItemStack destinationStack = new ItemStack(Items.CHEST);
                DysonCellStorage source = storage(sourceStack, kind, bulk);
                DysonStorageCellInventory destination = new DysonStorageCellInventory(
                        destinationStack, null, kind, bulk, DysonBatchTestSupport.CONTENTS);
                List<ResourceLocation> ids = new ArrayList<>(TYPE_FIXTURE_SIZE);
                source.beginBatch();
                for (int index = 0; index < TYPE_FIXTURE_SIZE; index++) {
                    ResourceLocation id = ResourceLocation.fromNamespaceAndPath("type_limit",
                            kind.id() + "/resource_" + index);
                    ids.add(id);
                    assertEquals(5, source.insertExact(id, BigNumber.valueOf(5), false).quoteChunk(10));
                }
                source.endBatch();

                DysonStorageCellInventory loaded = new DysonStorageCellInventory(
                        sourceStack, null, kind, bulk, DysonBatchTestSupport.CONTENTS);
                assertEquals(TYPE_FIXTURE_SIZE, loaded.getStoredTypeCount());
                assertEquals(CellState.NOT_EMPTY, loaded.getStatus());
                BigNumber transferAmount = BigNumber.valueOf(5);
                for (ResourceLocation id : ids) {
                    assertEquals(0, transferAmount.compareTo(DysonExactNetworkTransfer.transferToDysonNetwork(
                            loaded, List.of(destination), id, transferAmount)));
                }
                assertTrue(loaded.exactEntries().isEmpty());
                DysonStorageCellInventory destinationReloaded = new DysonStorageCellInventory(
                        destinationStack, null, kind, bulk, DysonBatchTestSupport.CONTENTS);
                assertEquals(TYPE_FIXTURE_SIZE, destinationReloaded.getStoredTypeCount());
                for (ResourceLocation id : ids) {
                    assertEquals(0, transferAmount.compareTo(destinationReloaded.getExactAmount(id)));
                    assertEquals(0, transferAmount.compareTo(DysonExactNetworkTransfer.transferToDysonNetwork(
                            destinationReloaded, List.of(loaded), id, transferAmount)));
                }
                assertTrue(destinationReloaded.exactEntries().isEmpty());
                assertEquals(TYPE_FIXTURE_SIZE, loaded.getStoredTypeCount());
                assertEquals(CellState.EMPTY, destinationReloaded.getStatus());
                loaded.beginBatch();
                for (int index = 0; index < 257; index++) {
                    assertEquals(5, loaded.extractExact(ids.get(index), BigNumber.valueOf(5), false).quoteChunk(10));
                }
                loaded.endBatch();
                loaded = new DysonStorageCellInventory(sourceStack, null, kind, bulk,
                        DysonBatchTestSupport.CONTENTS);
                assertEquals(TYPE_FIXTURE_SIZE - 257, loaded.getStoredTypeCount());
                assertEquals(CellState.NOT_EMPTY, loaded.getStatus());
                for (int index = 0; index < 257; index++) {
                    assertTrue(loaded.getExactAmount(ids.get(index)).isZero());
                }
            }
        }
    }

    @Test
    void exactAndBulkIoMoveThreeHundredRegisteredItemsThroughMountedDriveStorageBothWays() {
        List<ResourceLocation> ids = registeredItems();
        for (boolean bulk : new boolean[] {false, true}) {
            ItemStack portStack = new ItemStack(Items.STONE);
            ItemStack driveStack = new ItemStack(Items.CHEST);
            DysonCellStorage port = storage(portStack, DysonStorageCellInventory.Kind.ITEM, bulk);
            DysonStorageCellInventory drive = new DysonStorageCellInventory(driveStack, null,
                    DysonStorageCellInventory.Kind.ITEM, bulk, DysonBatchTestSupport.CONTENTS);
            port.beginBatch();
            ids.forEach(id -> port.insertExact(id, BigNumber.valueOf(5), false));
            port.endBatch();
            var grid = new DysonBatchTestSupport.Grid();
            grid.mount(new DriveWatcher(drive, () -> {}), 0);

            assertTrue(DysonExactNetworkTransfer.emptyCellToNetwork(
                    new DysonExactNetworkTransfer.TickContext(grid.grid), port, null, DysonBatchTestSupport.SOURCE));
            assertTrue(port.exactEntries().isEmpty());
            DysonStorageCellInventory reloadedDrive = new DysonStorageCellInventory(driveStack, null,
                    DysonStorageCellInventory.Kind.ITEM, bulk, DysonBatchTestSupport.CONTENTS);
            assertEquals(TYPE_FIXTURE_SIZE, reloadedDrive.getStoredTypeCount());
            assertAmounts(reloadedDrive, ids);
            assertTrue(DysonExactNetworkTransfer.fillCellFromNetwork(
                    new DysonExactNetworkTransfer.TickContext(grid.grid), port, null, DysonBatchTestSupport.SOURCE));
            assertTrue(drive.exactEntries().isEmpty());
            DysonStorageCellInventory reloadedPort = new DysonStorageCellInventory(portStack, null,
                    DysonStorageCellInventory.Kind.ITEM, bulk, DysonBatchTestSupport.CONTENTS);
            assertEquals(TYPE_FIXTURE_SIZE, reloadedPort.getStoredTypeCount());
            assertAmounts(reloadedPort, ids);
            assertEquals(0, grid.ordinary.insertCalls);
        }
    }

    @Test
    void ordinaryFiniteNetworkIoDoesNotStopAfterTwoHundredFiftySixKeys() {
        List<ResourceLocation> ids = registeredItems();
        for (boolean bulk : new boolean[] {false, true}) {
            ItemStack portStack = new ItemStack(Items.STONE);
            DysonCellStorage port = storage(portStack, DysonStorageCellInventory.Kind.ITEM, bulk);
            port.beginBatch();
            ids.forEach(id -> port.insertExact(id, BigNumber.valueOf(5), false));
            port.endBatch();
            MultiStorage finite = new MultiStorage();
            IGrid grid = ordinaryNetwork(finite);
            assertTrue(DysonExactNetworkTransfer.emptyCellToNetwork(
                    new DysonExactNetworkTransfer.TickContext(grid), port,
                    grid.getEnergyService(), DysonBatchTestSupport.SOURCE));
            assertTrue(port.exactEntries().isEmpty());
            assertEquals(TYPE_FIXTURE_SIZE, finite.amounts.size());
            assertTrue(finite.amounts.values().stream().allMatch(amount -> amount == 5L));
            assertTrue(DysonExactNetworkTransfer.fillCellFromNetwork(
                    new DysonExactNetworkTransfer.TickContext(grid), port,
                    grid.getEnergyService(), DysonBatchTestSupport.SOURCE));
            assertTrue(finite.amounts.isEmpty());
            DysonStorageCellInventory reloaded = new DysonStorageCellInventory(portStack, null,
                    DysonStorageCellInventory.Kind.ITEM, bulk, DysonBatchTestSupport.CONTENTS);
            assertEquals(TYPE_FIXTURE_SIZE, reloaded.getStoredTypeCount());
            assertAmounts(reloaded, ids);
        }
    }

    @Test
    void exactAndBulkLightningCellsRemainTwoTypesAndRetainTheirNativeBoundary() {
        try (var scope = com.gugugaga233.dysoncubeprojectaddon.integration.ae2lt.AE2LightningTestSupport.install()) {
            for (boolean bulk : new boolean[] {false, true}) {
                DysonStorageCellInventory cell = new DysonStorageCellInventory(new ItemStack(Items.STONE), null,
                        DysonStorageCellInventory.Kind.ITEM, bulk, DysonBatchTestSupport.CONTENTS);
                BigNumber huge = BigNumber.scientific("1", "100000000000");
                for (PlanetaryLightningResource resource : PlanetaryLightningResource.values()) {
                    assertEquals(0, huge.compareTo(cell.insertExact(resource.id(), huge, false)));
                }
                assertEquals(2, cell.getStoredTypeCount());
                assertEquals(Integer.MAX_VALUE, DysonStorageCellInventory.MAX_TYPES);
            }
        }
    }

    @Test
    void ordinaryLongReadStillHonorsItsBoundedRequestWithoutChangingHugeBalance() {
        DysonStorageCellInventory cell = new DysonStorageCellInventory(new ItemStack(Items.STONE), null,
                DysonStorageCellInventory.Kind.ITEM, true, DysonBatchTestSupport.CONTENTS);
        ResourceLocation iron = ResourceLocation.parse("minecraft:iron_ingot");
        BigNumber huge = BigNumber.scientific("1", "100000000000");
        cell.insertExact(iron, huge, false);
        assertEquals(64L, cell.extract(
                appeng.api.stacks.AEItemKey.of(Items.IRON_INGOT), 64L,
                appeng.api.config.Actionable.SIMULATE, DysonBatchTestSupport.SOURCE));
        assertEquals(0, huge.compareTo(cell.getExactAmount(iron)));
    }

    private static DysonCellStorage storage(ItemStack stack,
                                            DysonStorageCellInventory.Kind kind,
                                            boolean bulk) {
        if (bulk) return new DysonBulkStorageCellInventory(stack, kind, DysonBatchTestSupport.CONTENTS);
        return new DysonStorageCellInventory(stack, null, kind, false, DysonBatchTestSupport.CONTENTS);
    }

    private static List<ResourceLocation> registeredItems() {
        List<ResourceLocation> ids = BuiltInRegistries.ITEM.keySet().stream().sorted()
                .filter(id -> BuiltInRegistries.ITEM.get(id) != Items.AIR)
                .limit(TYPE_FIXTURE_SIZE).toList();
        assertEquals(TYPE_FIXTURE_SIZE, ids.size());
        return ids;
    }

    private static void assertAmounts(DysonStorageCellInventory cell, List<ResourceLocation> ids) {
        KeyCounter available = new KeyCounter();
        cell.getAvailableStacks(available);
        for (ResourceLocation id : ids) {
            assertEquals(5L, cell.getExactAmount(id).quoteChunk(10));
            assertEquals(5L, available.get(AEItemKey.of(BuiltInRegistries.ITEM.get(id))));
        }
    }

    private static IGrid ordinaryNetwork(MEStorage inventory) {
        IEnergyService energy = DysonBatchTestSupport.proxy(IEnergyService.class, (ignored, method, arguments) -> {
            if (method.getName().equals("extractAEPower")) return arguments[0];
            if (method.getName().equals("isNetworkPowered")) return true;
            throw new UnsupportedOperationException(method.getName());
        });
        IStorageService storage = DysonBatchTestSupport.proxy(IStorageService.class, (ignored, method, arguments) -> {
            if (method.getName().equals("getInventory")) return inventory;
            if (method.getName().equals("getCachedInventory")) {
                KeyCounter available = new KeyCounter();
                inventory.getAvailableStacks(available);
                return available;
            }
            if (method.getName().equals("invalidateCache")) return null;
            throw new UnsupportedOperationException(method.getName());
        });
        return DysonBatchTestSupport.proxy(IGrid.class, (ignored, method, arguments) -> switch (method.getName()) {
            case "getNodes" -> List.of();
            case "getActiveMachines" -> java.util.Set.of();
            case "getEnergyService" -> energy;
            case "getStorageService" -> storage;
            default -> throw new UnsupportedOperationException(method.getName());
        });
    }

    private static final class MultiStorage implements MEStorage {
        private final Map<AEKey, Long> amounts = new LinkedHashMap<>();

        @Override
        public long insert(AEKey key, long amount, Actionable mode, IActionSource source) {
            long current = amounts.getOrDefault(key, 0L);
            long accepted = Math.min(amount, 5L - current);
            if (mode == Actionable.MODULATE && accepted > 0L) amounts.put(key, current + accepted);
            return accepted;
        }

        @Override
        public long extract(AEKey key, long amount, Actionable mode, IActionSource source) {
            long current = amounts.getOrDefault(key, 0L);
            long extracted = Math.min(amount, current);
            if (mode == Actionable.MODULATE && extracted > 0L) {
                if (current == extracted) amounts.remove(key);
                else amounts.put(key, current - extracted);
            }
            return extracted;
        }

        @Override
        public void getAvailableStacks(KeyCounter out) {
            amounts.forEach(out::add);
        }

        @Override
        public Component getDescription() {
            return Component.literal("Finite multi-key storage");
        }
    }
}
