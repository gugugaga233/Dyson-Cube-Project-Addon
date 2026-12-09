package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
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
import appeng.me.storage.DriveWatcher;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.client.AE2ExactAmountClientCache;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2lt.AE2LightningResourceKeys;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2lt.AE2LightningTestSupport;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetaryLightningResource;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import sonar.fluxnetworks.api.energy.BigNumber;

@Isolated("Temporarily replaces the optional native lightning key cache")
class DysonLightningStorageTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void exactAndBulkItemCellsExposeNativeLongStorageAndPersistTypedIdentity() {
        try (var scope = AE2LightningTestSupport.install()) {
            for (boolean bulk : new boolean[] {false, true}) {
                ItemStack stack = new ItemStack(Items.STONE);
                DysonStorageCellInventory cell = cell(stack, bulk, DysonStorageCellInventory.Kind.ITEM);
                for (PlanetaryLightningResource resource : PlanetaryLightningResource.values()) {
                    AEKey key = AE2LightningResourceKeys.key(resource);
                    assertEquals(64L, cell.insert(key, 64, Actionable.SIMULATE, DysonBatchTestSupport.SOURCE));
                    assertTrue(cell.getExactAmount(resource.id()).isZero());
                    assertEquals(64L, cell.insert(key, 64, Actionable.MODULATE, DysonBatchTestSupport.SOURCE));
                    assertEquals(5L, cell.extract(key, 5, Actionable.SIMULATE, DysonBatchTestSupport.SOURCE));
                    assertEquals(64L, cell.getExactAmount(resource.id()).quoteChunk(100));
                    assertEquals(5L, cell.extract(key, 5, Actionable.MODULATE, DysonBatchTestSupport.SOURCE));
                    assertEquals(0L, cell.insert(AE2LightningTestSupport.impostor(resource), 10,
                            Actionable.MODULATE, DysonBatchTestSupport.SOURCE));
                    assertEquals(0L, cell.extract(AE2LightningTestSupport.wrongType(resource), 10,
                            Actionable.MODULATE, DysonBatchTestSupport.SOURCE));
                    assertEquals(0L, cell(new ItemStack(Items.CHEST), bulk, DysonStorageCellInventory.Kind.FLUID)
                            .insert(key, 10, Actionable.MODULATE, DysonBatchTestSupport.SOURCE));
                    CompoundTag saved = stack.get(DysonBatchTestSupport.CONTENTS).getList("entries", Tag.TAG_COMPOUND)
                            .stream().map(CompoundTag.class::cast)
                            .filter(entry -> resource.id().toString().equals(entry.getString("id")))
                            .findFirst().orElseThrow();
                    assertEquals("ae2lt:lightning", saved.getCompound("key").getString("#t"));
                    assertEquals(resource.serializedName(), saved.getCompound("key").getString("tier"));
                }
                DysonStorageCellInventory reloaded = cell(stack, bulk, DysonStorageCellInventory.Kind.ITEM);
                KeyCounter available = new KeyCounter();
                reloaded.getAvailableStacks(available);
                for (PlanetaryLightningResource resource : PlanetaryLightningResource.values()) {
                    assertEquals(59L, available.get(AE2LightningResourceKeys.key(resource)));
                    assertEquals(59L, reloaded.getExactAmount(resource.id()).quoteChunk(100));
                }
            }
        }
    }

    @Test
    void actualAuditJarKeysRoundTripThroughExactAndBulkCellPersistence() throws Exception {
        Path jar = Path.of(System.getProperty("dcp.resourceAudit.modsDir",
                "F:/无限遗产2网吧落地解压/222/.minecraft/versions/AQS2/mods"))
                .resolve("ae2lt-2.1.2-beta4.jar");
        Assumptions.assumeTrue(Files.isRegularFile(jar), "Installed AE2LT audit JAR is not available");
        try (var scope = AE2LightningTestSupport.installFromJar(jar)) {
            for (boolean bulk : new boolean[] {false, true}) {
                ItemStack stack = new ItemStack(Items.STONE);
                DysonStorageCellInventory cell = cell(stack, bulk, DysonStorageCellInventory.Kind.ITEM);
                BigNumber huge = BigNumber.scientific("7.5", "100000000000");
                for (PlanetaryLightningResource resource : PlanetaryLightningResource.values()) {
                    assertEquals(1L, cell.insert(AE2LightningResourceKeys.key(resource), 1L,
                            Actionable.MODULATE, DysonBatchTestSupport.SOURCE));
                    assertEquals(0, huge.compareTo(cell.insertExact(resource.id(), huge, false)));
                }
                DysonStorageCellInventory reloaded = cell(stack, bulk, DysonStorageCellInventory.Kind.ITEM);
                KeyCounter available = new KeyCounter();
                reloaded.getAvailableStacks(available);
                assertFalse(reloaded.isQuarantined());
                assertEquals(2, reloaded.getStoredTypeCount());
                for (PlanetaryLightningResource resource : PlanetaryLightningResource.values()) {
                    AEKey key = AE2LightningResourceKeys.key(resource);
                    assertEquals("com.moakiee.ae2lt.me.key.LightningKey", key.getClass().getName());
                    assertTrue(available.get(key) > 0L);
                    assertEquals(0, huge.compareTo(reloaded.getExactAmount(resource.id())));
                    assertEquals(1L, reloaded.extract(key, 1L, Actionable.MODULATE, DysonBatchTestSupport.SOURCE));
                }
            }
        }
    }

    @Test
    void missingOptionalModPreservesBalancesAndNativeIdentityThroughUnrelatedWrites() {
        for (boolean bulk : new boolean[] {false, true}) {
            ItemStack stack = new ItemStack(Items.STONE);
            BigNumber huge = BigNumber.scientific("7.5", "100000000000");
            try (var scope = AE2LightningTestSupport.install()) {
                DysonStorageCellInventory cell = cell(stack, bulk, DysonStorageCellInventory.Kind.ITEM);
                for (PlanetaryLightningResource resource : PlanetaryLightningResource.values()) {
                    cell.insertExact(resource.id(), huge, false);
                }
            }
            try (var scope = AE2LightningTestSupport.withoutMod()) {
                DysonStorageCellInventory offline = cell(stack, bulk, DysonStorageCellInventory.Kind.ITEM);
                KeyCounter available = new KeyCounter();
                offline.getAvailableStacks(available);
                assertTrue(available.isEmpty());
                for (PlanetaryLightningResource resource : PlanetaryLightningResource.values()) {
                    assertEquals(0, huge.compareTo(offline.getExactAmount(resource.id())));
                }
                offline.insert(AEItemKey.of(Items.IRON_INGOT), 4, Actionable.MODULATE, DysonBatchTestSupport.SOURCE);
            }
            try (var scope = AE2LightningTestSupport.install()) {
                DysonStorageCellInventory restored = cell(stack, bulk, DysonStorageCellInventory.Kind.ITEM);
                assertEquals(3, restored.getStoredTypeCount());
                for (PlanetaryLightningResource resource : PlanetaryLightningResource.values()) {
                    AEKey key = AE2LightningResourceKeys.key(resource);
                    KeyCounter available = new KeyCounter();
                    restored.getAvailableStacks(available);
                    assertTrue(available.get(key) > 0);
                    assertEquals(0, huge.compareTo(restored.getExactAmount(resource.id())));
                }
            }
        }
    }

    @Test
    void idAloneOrWrongPersistentTypeNeverBecomesNativeLightning() {
        try (var scope = AE2LightningTestSupport.install()) {
            for (PlanetaryLightningResource resource : PlanetaryLightningResource.values()) {
                for (boolean wrongType : new boolean[] {false, true}) {
                    CompoundTag row = new CompoundTag();
                    row.putString("id", resource.id().toString());
                    row.put("amount", BigNumber.valueOf(99).toTag());
                    if (wrongType) {
                        CompoundTag identity = new CompoundTag();
                        identity.putString("#t", "ae2:item");
                        identity.putString("tier", resource.serializedName());
                        row.put("key", identity);
                    }
                    net.minecraft.nbt.ListTag entries = new net.minecraft.nbt.ListTag();
                    entries.add(row.copy());
                    CompoundTag root = new CompoundTag();
                    root.put("entries", entries);
                    ItemStack stack = new ItemStack(Items.STONE);
                    stack.set(DysonBatchTestSupport.CONTENTS, root);
                    DysonStorageCellInventory cell = cell(stack, false, DysonStorageCellInventory.Kind.ITEM);
                    assertTrue(cell.getExactAmount(resource.id()).isZero());
                    cell.insert(AEItemKey.of(Items.STONE), 1, Actionable.MODULATE, DysonBatchTestSupport.SOURCE);
                    assertTrue(stack.get(DysonBatchTestSupport.CONTENTS).getList("entries", Tag.TAG_COMPOUND).contains(row));
                }
            }
        }
    }

    @Test
    void bothNativeTiersMoveWholeBigNumbersBidirectionallyThroughMountedIoAndBulkAdapter() {
        try (var scope = AE2LightningTestSupport.install()) {
            for (boolean bulk : new boolean[] {false, true}) {
                ItemStack portStack = new ItemStack(Items.STONE);
                DysonCellStorage port = bulk
                        ? new DysonBulkStorageCellInventory(portStack, DysonStorageCellInventory.Kind.ITEM,
                                DysonBatchTestSupport.CONTENTS)
                        : cell(portStack, false, DysonStorageCellInventory.Kind.ITEM);
                ItemStack driveStack = new ItemStack(Items.CHEST);
                DysonStorageCellInventory drive = cell(driveStack, bulk, DysonStorageCellInventory.Kind.ITEM);
                var grid = new DysonBatchTestSupport.Grid();
                grid.mount(new DriveWatcher(drive, () -> {}), 0);
                BigNumber huge = BigNumber.scientific("3", "100000000000");
                for (PlanetaryLightningResource resource : PlanetaryLightningResource.values()) {
                    port.insertExact(resource.id(), huge, false);
                }
                assertTrue(DysonExactNetworkTransfer.emptyCellToNetwork(
                        new DysonExactNetworkTransfer.TickContext(grid.grid), port, null, DysonBatchTestSupport.SOURCE));
                assertTrue(port.exactEntries().isEmpty());
                assertEquals(2, drive.getStoredTypeCount());
                assertTrue(DysonExactNetworkTransfer.fillCellFromNetwork(
                        new DysonExactNetworkTransfer.TickContext(grid.grid), port, null, DysonBatchTestSupport.SOURCE));
                assertTrue(drive.exactEntries().isEmpty());
                DysonStorageCellInventory reloaded = cell(portStack, bulk, DysonStorageCellInventory.Kind.ITEM);
                for (PlanetaryLightningResource resource : PlanetaryLightningResource.values()) {
                    assertEquals(0, huge.compareTo(reloaded.getExactAmount(resource.id())));
                }
                assertEquals(0, grid.ordinary.insertCalls);
            }
        }
    }

    @Test
    void exportAcceptanceUsesNativeIdentityAndPreservesDriveFilters() {
        try (var scope = AE2LightningTestSupport.install()) {
            for (boolean bulk : new boolean[] {false, true}) {
                DysonStorageCellInventory cell = cell(new ItemStack(Items.STONE), bulk, DysonStorageCellInventory.Kind.ITEM);
                DriveWatcher visible = new DriveWatcher(cell, () -> {});
                var destination = new AE2ExportStorageTargets.Destination(null, visible, cell, 0);
                for (PlanetaryLightningResource resource : PlanetaryLightningResource.values()) {
                    AEKey key = AE2LightningResourceKeys.key(resource);
                    BigNumber huge = BigNumber.scientific("1", "100");
                    assertTrue(AE2ExportStorageTargets.acceptsExact(destination, key, huge, DysonBatchTestSupport.SOURCE));
                    assertFalse(AE2ExportStorageTargets.acceptsExact(destination,
                            AE2LightningTestSupport.impostor(resource), huge, DysonBatchTestSupport.SOURCE));
                    visible.setAllowInsertion(false);
                    assertFalse(AE2ExportStorageTargets.acceptsExact(destination, key, huge, DysonBatchTestSupport.SOURCE));
                    visible.setAllowInsertion(true);
                    assertTrue(cell.exactEntries().isEmpty());
                }
            }
        }
    }

    @Test
    void itemOnlyTransactionsDoNotClearUnrelatedNativeLightning() {
        try (var scope = AE2LightningTestSupport.install()) {
            for (boolean bulk : new boolean[] {false, true}) {
                DysonStorageCellInventory cell = cell(new ItemStack(Items.STONE), bulk, DysonStorageCellInventory.Kind.ITEM);
                BigNumber huge = BigNumber.scientific("9", "100");
                for (PlanetaryLightningResource resource : PlanetaryLightningResource.values()) {
                    cell.insertExact(resource.id(), huge, false);
                }
                ResourceLocation iron = ResourceLocation.parse("minecraft:iron_ingot");
                ResourceLocation gold = ResourceLocation.parse("minecraft:gold_ingot");
                cell.insertExact(iron, BigNumber.valueOf(10), false);
                assertTrue(cell.tryApplyExactTransaction(Map.of(iron, BigNumber.valueOf(10)),
                        Map.of(gold, BigNumber.valueOf(1))));
                assertTrue(cell.replaceExactAmounts(Map.of(gold, BigNumber.valueOf(2))));
                for (PlanetaryLightningResource resource : PlanetaryLightningResource.values()) {
                    assertEquals(0, huge.compareTo(cell.getExactAmount(resource.id())));
                }
            }
        }
    }

    @Test
    void exactSyncAndClientCacheSeparateNativeTypeAndNeverOverrideFiniteOnlyStorage() {
        try (var scope = AE2LightningTestSupport.install()) {
            for (PlanetaryLightningResource resource : PlanetaryLightningResource.values()) {
                AEKey key = AE2LightningResourceKeys.key(resource);
                DysonStorageCellInventory cell = cell(new ItemStack(Items.STONE), false, DysonStorageCellInventory.Kind.ITEM);
                BigNumber huge = BigNumber.scientific("3.5", "25");
                cell.insertExact(resource.id(), huge, false);
                FiniteStorage nativeStorage = new FiniteStorage(key, 100, 37);
                assertTrue(AE2ExactAmountSync.collectMountedAmounts(List.of(nativeStorage), Map.of()).isEmpty());
                var totals = AE2ExactAmountSync.collectMountedAmounts(List.of(cell, nativeStorage), Map.of());
                var exactKey = AE2ExactAmountSync.key(key);
                assertEquals("ae2lt:lightning", exactKey.kind());
                assertEquals(0, huge.deepCopy().add(BigNumber.valueOf(37)).compareTo(totals.get(exactKey)));
                var snapshot = AE2ExactAmountSync.createSnapshot(totals);
                AE2ExactAmountClientCache.accept(91, snapshot.payload());
                try {
                    assertNotNull(AE2ExactAmountClientCache.get(91, key));
                    assertNull(AE2ExactAmountClientCache.get(91, AE2LightningTestSupport.impostor(resource)));
                    assertNull(AE2ExactAmountClientCache.get(91, AE2LightningTestSupport.wrongType(resource)));
                    assertEquals(snapshot.payload().getList("entries", Tag.TAG_COMPOUND).getCompound(0).getString("exact"),
                            AE2ExactAmountClientCache.get(91, key).exact());
                } finally {
                    AE2ExactAmountClientCache.clear(91);
                }
            }
        }
    }

    @Test
    void ordinaryNativeStorageRemainsFiniteAndIoReturnsUnacceptedRemainder() {
        try (var scope = AE2LightningTestSupport.install()) {
            for (PlanetaryLightningResource resource : PlanetaryLightningResource.values()) {
                AEKey key = AE2LightningResourceKeys.key(resource);
                FiniteStorage finite = new FiniteStorage(key, 20, 0);
                IGrid grid = network(finite);
                DysonStorageCellInventory cell = cell(new ItemStack(Items.STONE), false, DysonStorageCellInventory.Kind.ITEM);
                cell.insertExact(resource.id(), BigNumber.valueOf(64), false);
                assertTrue(DysonExactNetworkTransfer.emptyCellToNetwork(new DysonExactNetworkTransfer.TickContext(grid),
                        cell, grid.getEnergyService(), DysonBatchTestSupport.SOURCE));
                assertEquals(20L, finite.stock);
                assertEquals(44L, cell.getExactAmount(resource.id()).quoteChunk(100));
                assertSame(key, finite.lastKey);
                assertTrue(DysonExactNetworkTransfer.fillCellFromNetwork(new DysonExactNetworkTransfer.TickContext(grid),
                        cell, grid.getEnergyService(), DysonBatchTestSupport.SOURCE));
                assertEquals(0L, finite.stock);
                assertEquals(64L, cell.getExactAmount(resource.id()).quoteChunk(100));
                BigNumber huge = BigNumber.scientific("1", "100000000000");
                cell.insertExact(resource.id(), huge, false);
                assertFalse(DysonExactNetworkTransfer.emptyCellToNetwork(new DysonExactNetworkTransfer.TickContext(grid),
                        cell, grid.getEnergyService(), DysonBatchTestSupport.SOURCE));
                assertEquals(0L, finite.stock);
                assertEquals(0, huge.compareTo(cell.getExactAmount(resource.id())));
            }
        }
    }

    private static DysonStorageCellInventory cell(ItemStack stack, boolean bulk, DysonStorageCellInventory.Kind kind) {
        return new DysonStorageCellInventory(stack, null, kind, bulk, DysonBatchTestSupport.CONTENTS);
    }

    private static IGrid network(MEStorage inventory) {
        IEnergyService energy = DysonBatchTestSupport.proxy(IEnergyService.class, (ignored, method, arguments) -> {
            if (method.getName().equals("extractAEPower")) return arguments[0];
            if (method.getName().equals("isNetworkPowered")) return true;
            throw new UnsupportedOperationException(method.getName());
        });
        IStorageService storage = DysonBatchTestSupport.proxy(IStorageService.class, (ignored, method, arguments) -> {
            if (method.getName().equals("getInventory")) return inventory;
            if (method.getName().equals("getCachedInventory")) {
                KeyCounter counter = new KeyCounter();
                inventory.getAvailableStacks(counter);
                return counter;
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

    private static final class FiniteStorage implements MEStorage {
        private final AEKey key;
        private final long capacity;
        private long stock;
        private AEKey lastKey;

        private FiniteStorage(AEKey key, long capacity, long stock) {
            this.key = key;
            this.capacity = capacity;
            this.stock = stock;
        }

        @Override
        public long insert(AEKey what, long amount, Actionable mode, IActionSource source) {
            if (!key.equals(what)) return 0;
            lastKey = what;
            long accepted = Math.min(amount, capacity - stock);
            if (mode == Actionable.MODULATE) stock += accepted;
            return accepted;
        }

        @Override
        public long extract(AEKey what, long amount, Actionable mode, IActionSource source) {
            if (!key.equals(what)) return 0;
            lastKey = what;
            long extracted = Math.min(amount, stock);
            if (mode == Actionable.MODULATE) stock -= extracted;
            return extracted;
        }

        @Override
        public void getAvailableStacks(KeyCounter out) {
            if (stock > 0) out.add(key, stock);
        }

        @Override
        public Component getDescription() {
            return Component.literal("Native finite lightning storage");
        }
    }
}
