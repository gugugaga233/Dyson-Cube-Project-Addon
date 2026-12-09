package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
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
import com.gugugaga233.dysoncubeprojectaddon.DCPAttachments;
import com.gugugaga233.dysoncubeprojectaddon.DCPContent;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.client.AE2ExactAmountClientCache;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.item.CompressedItem;
import com.gugugaga233.dysoncubeprojectaddon.recipe.CompressionRecipe;
import com.gugugaga233.dysoncubeprojectaddon.testsupport.TestRuntimeRegistrationContext;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData;
import java.math.BigInteger;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import sonar.fluxnetworks.api.energy.BigNumber;

@Isolated("Uses the compression component registry fixture")
class DysonCompressedStorageTest {
    @BeforeAll
    static void registerCompressedItems() {
        TestRuntimeRegistrationContext.ensureInitializedFor(DysonCompressionBatchTest.class);
    }

    @Test
    void resolverRoundTripsWhitelistedComponentsAndSeparatesLevelsAndMaterials() {
        AEItemKey first = sail(1);
        AEItemKey second = sail(2);
        ItemStack changed = second.toStack();
        changed.set(DCPAttachments.SOLAR_SAIL.get(), 144);
        AEItemKey material = AEItemKey.of(changed);
        assertNotEquals(identity(first), identity(second));
        assertNotEquals(identity(second), identity(material));
        for (AEItemKey key : List.of(first, second, material)) {
            assertEquals(BatchItemIdentity.token(key), identity(key));
            assertEquals(key, DysonStorageKeyResolver.key(identity(key), DysonStorageCellInventory.Kind.ITEM));
            assertEquals(identity(key), DysonExactNetworkTransfer.matchingId(key, DysonStorageCellInventory.Kind.ITEM));
            assertEquals("item:" + identity(key), DysonStorageKeyResolver.amountKey(key));
            assertEquals(identity(key).toString(), AE2ExactAmountSync.key(key).id());
        }
        assertNull(DysonStorageKeyResolver.id(second, DysonStorageCellInventory.Kind.FLUID));
    }

    @Test
    void normalLongInsertExtractEnumerationAndNbtKeepCompressionVariantsSeparate() {
        for (boolean bulk : new boolean[] {false, true}) {
            ItemStack stack = new ItemStack(Items.STONE);
            DysonStorageCellInventory cell = cell(stack, bulk);
            AEItemKey first = sail(7);
            AEItemKey second = sail(8);
            assertEquals(64L, cell.insert(first, 64L, Actionable.SIMULATE, DysonBatchTestSupport.SOURCE));
            assertTrue(cell.exactEntries().isEmpty());
            assertEquals(64L, cell.insert(first, 64L, Actionable.MODULATE, DysonBatchTestSupport.SOURCE));
            assertEquals(19L, cell.insert(second, 19L, Actionable.MODULATE, DysonBatchTestSupport.SOURCE));
            assertEquals(4L, cell.extract(first, 4L, Actionable.SIMULATE, DysonBatchTestSupport.SOURCE));
            assertEquals(4L, cell.extract(first, 4L, Actionable.MODULATE, DysonBatchTestSupport.SOURCE));
            DysonStorageCellInventory loaded = cell(stack, bulk);
            KeyCounter visible = new KeyCounter();
            loaded.getAvailableStacks(visible);
            assertEquals(60L, visible.get(first));
            assertEquals(19L, visible.get(second));
            assertEquals(0L, visible.get(sail(6)));
            assertEquals(2, loaded.getStoredTypeCount());
            for (Tag tag : stack.get(DysonBatchTestSupport.CONTENTS).getList("entries", Tag.TAG_COMPOUND)) {
                CompoundTag entry = (CompoundTag) tag;
                ResourceLocation token = ResourceLocation.parse(entry.getString("id"));
                assertNotNull(BatchItemIdentity.resolve(token));
                assertFalse(entry.contains("key"));
            }
        }
    }

    @Test
    void arbitraryNamesDamageAndRemovedComponentsRemainRejected() {
        ItemStack named = sail(7).toStack();
        named.set(DataComponents.CUSTOM_NAME, Component.literal("not a whitelisted component"));
        ItemStack damaged = sail(7).toStack();
        damaged.set(DataComponents.DAMAGE, 1);
        ItemStack removed = sail(7).toStack();
        removed.remove(DCPAttachments.SOLAR_SAIL.get());
        ItemStack namedStone = new ItemStack(Items.STONE);
        namedStone.set(DataComponents.CUSTOM_NAME, Component.literal("custom"));
        ItemStack tool = new ItemStack(Items.IRON_PICKAXE);
        tool.setDamageValue(1);
        DysonStorageCellInventory cell = cell(new ItemStack(Items.STONE), false);
        for (ItemStack stack : List.of(named, damaged, removed, namedStone, tool)) {
            AEItemKey key = AEItemKey.of(stack);
            assertNull(identity(key));
            assertNull(AE2ExactAmountSync.key(key));
            assertEquals(0L, cell.insert(key, 1L, Actionable.MODULATE, DysonBatchTestSupport.SOURCE));
            assertEquals(0L, cell.extract(key, 1L, Actionable.MODULATE, DysonBatchTestSupport.SOURCE));
        }
        assertTrue(cell.exactEntries().isEmpty());
    }

    @Test
    void exactTransactionsMoveWholeHugeCompressedBalancesWithoutMergingOrNarrowing() {
        BigNumber huge = BigNumber.scientific("1.234567890123456789", "30");
        AEItemKey first = sail(7);
        AEItemKey second = sail(8);
        for (boolean bulk : new boolean[] {false, true}) {
            ItemStack stack = new ItemStack(Items.STONE);
            DysonStorageCellInventory cell = cell(stack, bulk);
            assertTrue(cell.tryApplyExactTransaction(UUID.randomUUID(), Map.of(),
                    Map.of(identity(first), huge, identity(second), BigNumber.valueOf(11))));
            DysonStorageCellInventory loaded = cell(stack, bulk);
            assertEquals(0, huge.compareTo(loaded.getExactAmount(identity(first))));
            assertEquals(11L, loaded.getExactAmount(identity(second)).quoteChunk(100));
            assertTrue(loaded.getExactAmount(first.getId()).isZero());
            DysonStorageCellInventory destination = cell(new ItemStack(Items.CHEST), bulk);
            assertEquals(0, huge.compareTo(DysonExactNetworkTransfer.transferExact(
                    loaded, destination, identity(first), huge)));
            assertTrue(loaded.getExactAmount(identity(first)).isZero());
            assertEquals(0, huge.compareTo(destination.extractExact(identity(first), huge, false)));
            assertEquals(11L, loaded.getExactAmount(identity(second)).quoteChunk(100));
        }
    }

    @Test
    void realCompressionRecipeProducesAtLeastOneE30ItemsIntoMountedDysonCellsAndReloads() throws Exception {
        AEItemKey input = sail(7);
        AEItemKey output = sail(8);
        CraftingQuantity requested = CraftingQuantity.from(BigNumber.scientific("1", "30"));
        CraftingQuantity ingredients = requested.multiply(CraftingQuantity.of(9));
        var level = DysonWorkbenchPatternTestSupport.level();
        RecipeHolder<CraftingRecipe> holder = new RecipeHolder<>(ResourceLocation.parse("dyson_storage_test:compression"),
                new CompressionRecipe(CraftingBookCategory.MISC, DCPContent.Items.COMPRESSED_SAIL.get()));
        ItemStack[] ingredientsGrid = new ItemStack[9];
        Arrays.setAll(ingredientsGrid, ignored -> input.toStack());
        var pattern = DysonWorkbenchPatternTestSupport.encode(level, holder, false, ingredientsGrid);
        var recipe = DysonWorkbenchPatterns.describe(pattern, level);
        assertNotNull(recipe);
        assertEquals(output, recipe.output());
        for (boolean bulk : new boolean[] {false, true}) {
            ItemStack stack = new ItemStack(Items.STONE);
            DysonStorageCellInventory cell = cell(stack, bulk);
            assertTrue(cell.tryApplyExactTransaction(Map.of(), Map.of(identity(input), ingredients.toFluxValue())));
            var grid = new DysonBatchTestSupport.Grid();
            grid.mount(new DriveWatcher(cell, () -> {}), 0);
            var snapshot = DysonNetworkBatchSources.snapshot(grid.grid, DysonBatchTestSupport.SOURCE);
            var plan = DysonWorkbenchBatchExecutor.planNewOutput(output, requested, snapshot.available(),
                    key -> key.equals(output) ? List.of(recipe) : List.of());
            var journal = new DysonBatchRequestSavedData();
            var result = DysonWorkbenchBatchExecutor.executePrepared(grid.grid, DysonBatchTestSupport.SOURCE,
                    journal, UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), plan, snapshot);
            assertEquals("committed", result.status());
            DysonStorageCellInventory reloaded = cell(stack, bulk);
            assertTrue(reloaded.getExactAmount(identity(input)).isZero());
            assertEquals(0, requested.toFluxValue().compareTo(reloaded.getExactAmount(identity(output))));
            assertEquals(1, reloaded.getStoredTypeCount());
            assertEquals(0, grid.ordinary.insertCalls);
            assertEquals(DysonBatchRequestSavedData.State.COMMITTED, journal.get(result.requestId()).state());
        }
    }

    @Test
    void mountedExactAndBulkIoPreserveWholeCompressedBalancesAndDriveFiltersBothWays() {
        AEItemKey key = sail(7);
        ResourceLocation token = identity(key);
        BigNumber huge = BigNumber.scientific("1", "30");
        for (boolean bulk : new boolean[] {false, true}) {
            ItemStack portStack = new ItemStack(Items.STONE);
            DysonCellStorage port = bulk ? new DysonBulkStorageCellInventory(portStack,
                    DysonStorageCellInventory.Kind.ITEM, DysonBatchTestSupport.CONTENTS) : cell(portStack, false);
            assertEquals(0, huge.compareTo(port.insertExact(token, huge, false)));
            ItemStack driveStack = new ItemStack(Items.CHEST);
            DysonStorageCellInventory drive = cell(driveStack, bulk);
            DriveWatcher visible = new DriveWatcher(drive, () -> {});
            var destination = new AE2ExportStorageTargets.Destination(null, visible, drive, 0);
            assertTrue(AE2ExportStorageTargets.acceptsExact(destination, key, huge, DysonBatchTestSupport.SOURCE));
            visible.setAllowInsertion(false);
            assertFalse(AE2ExportStorageTargets.acceptsExact(destination, key, huge, DysonBatchTestSupport.SOURCE));
            visible.setAllowInsertion(true);
            var grid = new DysonBatchTestSupport.Grid();
            grid.mount(visible, 0);
            assertTrue(DysonExactNetworkTransfer.emptyCellToNetwork(new DysonExactNetworkTransfer.TickContext(grid.grid),
                    port, null, DysonBatchTestSupport.SOURCE));
            assertTrue(port.exactEntries().isEmpty());
            assertEquals(0, huge.compareTo(cell(driveStack, bulk).getExactAmount(token)));
            assertTrue(DysonExactNetworkTransfer.fillCellFromNetwork(new DysonExactNetworkTransfer.TickContext(grid.grid),
                    port, null, DysonBatchTestSupport.SOURCE));
            assertTrue(drive.exactEntries().isEmpty());
            assertEquals(0, huge.compareTo(cell(portStack, bulk).getExactAmount(token)));
            assertEquals(0, grid.ordinary.insertCalls);
        }
    }

    @Test
    void ordinaryFiniteIoKeepsCompressionLevelsSeparateAndRetainsItsLongCapacity() {
        AEItemKey first = sail(7);
        AEItemKey second = sail(8);
        for (boolean bulk : new boolean[] {false, true}) {
            DysonStorageCellInventory port = cell(new ItemStack(Items.STONE), bulk);
            port.insertExact(identity(first), BigNumber.valueOf(64), false);
            port.insertExact(identity(second), BigNumber.valueOf(37), false);
            FiniteStorage finite = new FiniteStorage();
            IGrid grid = network(finite);
            assertTrue(DysonExactNetworkTransfer.emptyCellToNetwork(new DysonExactNetworkTransfer.TickContext(grid),
                    port, grid.getEnergyService(), DysonBatchTestSupport.SOURCE));
            assertEquals(20L, finite.amounts.get(first).longValue());
            assertEquals(20L, finite.amounts.get(second).longValue());
            assertEquals(44L, port.getExactAmount(identity(first)).quoteChunk(100));
            assertEquals(17L, port.getExactAmount(identity(second)).quoteChunk(100));
            assertTrue(DysonExactNetworkTransfer.fillCellFromNetwork(new DysonExactNetworkTransfer.TickContext(grid),
                    port, grid.getEnergyService(), DysonBatchTestSupport.SOURCE));
            assertTrue(finite.amounts.isEmpty());
            assertEquals(64L, port.getExactAmount(identity(first)).quoteChunk(100));
            assertEquals(37L, port.getExactAmount(identity(second)).quoteChunk(100));
        }
    }

    @Test
    void exactAmountSyncAndClientCacheNeverCombineCompressedLevelsOrMaterials() {
        AEItemKey first = sail(7);
        AEItemKey second = sail(8);
        ItemStack changed = second.toStack();
        changed.set(DCPAttachments.SOLAR_SAIL.get(), 144);
        AEItemKey material = AEItemKey.of(changed);
        DysonStorageCellInventory cell = cell(new ItemStack(Items.STONE), false);
        Map<AEItemKey, BigNumber> expected = Map.of(first, BigNumber.scientific("1", "30"),
                second, BigNumber.scientific("2", "30"), material, BigNumber.scientific("3", "30"));
        expected.forEach((key, amount) -> cell.insertExact(identity(key), amount, false));
        var totals = AE2ExactAmountSync.collectMountedAmounts(List.of(cell), Map.of());
        assertEquals(3, totals.size());
        var snapshot = AE2ExactAmountSync.createSnapshot(totals);
        int container = 984;
        AE2ExactAmountClientCache.accept(container, snapshot.payload());
        try {
            expected.forEach((key, amount) -> {
                assertEquals(0, amount.compareTo(totals.get(AE2ExactAmountSync.key(key))));
                assertEquals(amount.toCalculationString(), AE2ExactAmountClientCache.get(container, key).storage());
            });
            assertNull(AE2ExactAmountClientCache.get(container, sail(6)));
            assertNull(AE2ExactAmountClientCache.get(container, AEItemKey.of(DCPContent.Items.COMPRESSED_SAIL.get())));
            ItemStack named = first.toStack();
            named.set(DataComponents.CUSTOM_NAME, Component.literal("unsupported"));
            assertNull(AE2ExactAmountClientCache.get(container, AEItemKey.of(named)));
        } finally {
            AE2ExactAmountClientCache.clear(container);
        }
    }

    private static AEItemKey sail(int level) {
        return AEItemKey.of(CompressedItem.withLevel(DCPContent.Items.COMPRESSED_SAIL.get(), BigInteger.valueOf(level)));
    }

    private static ResourceLocation identity(AEItemKey key) {
        return DysonStorageKeyResolver.id(key, DysonStorageCellInventory.Kind.ITEM);
    }

    private static DysonStorageCellInventory cell(ItemStack stack, boolean bulk) {
        return new DysonStorageCellInventory(stack, null, DysonStorageCellInventory.Kind.ITEM, bulk,
                DysonBatchTestSupport.CONTENTS);
    }

    private static IGrid network(FiniteStorage inventory) {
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

    private static final class FiniteStorage implements MEStorage {
        private final Map<AEKey, Long> amounts = new LinkedHashMap<>();

        @Override
        public long insert(AEKey key, long amount, Actionable mode, IActionSource source) {
            long accepted = Math.min(amount, 20L - amounts.getOrDefault(key, 0L));
            if (accepted > 0 && mode == Actionable.MODULATE) amounts.merge(key, accepted, Long::sum);
            return accepted;
        }

        @Override
        public long extract(AEKey key, long amount, Actionable mode, IActionSource source) {
            long stored = amounts.getOrDefault(key, 0L);
            long extracted = Math.min(amount, stored);
            if (extracted > 0 && mode == Actionable.MODULATE) {
                if (extracted == stored) amounts.remove(key);
                else amounts.put(key, stored - extracted);
            }
            return extracted;
        }

        @Override
        public void getAvailableStacks(KeyCounter out) {
            amounts.forEach(out::add);
        }

        @Override
        public Component getDescription() {
            return Component.literal("Finite compressed item storage");
        }
    }
}
