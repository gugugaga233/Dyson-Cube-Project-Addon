package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonBatchTestSupport.SOURCE;
import static com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonBatchTestSupport.cell;
import static com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonBatchTestSupport.proxy;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.stacks.AEItemKey;
import appeng.api.storage.IStorageProvider;
import appeng.me.Grid;
import appeng.me.storage.DriveWatcher;
import com.google.common.collect.HashMultimap;
import com.google.common.collect.SetMultimap;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.BatchQuantityInput;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import java.lang.reflect.Field;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import sonar.fluxnetworks.api.energy.BigNumber;

class DysonNetworkBatchSourcesTest {
    @Test
    void realAeGridFindsNodeStorageServicesDespiteEmptyMachineInterfaceLookup() throws Exception {
        var fixture = new Network();
        var inventory = cell();
        AEItemKey iron = AEItemKey.of(Items.IRON_INGOT);
        CraftingQuantity stored = BatchQuantityInput.parse("1.8135E211");
        assertTrue(inventory.tryApplyExactTransaction(Map.of(), Map.of(iron.getId(), stored.toFluxValue())));
        var mounted = new DriveWatcher(inventory, () -> {});
        fixture.addNode(target -> target.mount(mounted, 7), true, fixture.grid);

        assertTrue(fixture.grid.getActiveMachines(IStorageProvider.class).isEmpty());
        var snapshot = DysonNetworkBatchSources.snapshot(fixture.grid, SOURCE);

        assertEquals(stored, snapshot.available().get(iron));
        assertEquals(1, snapshot.sources().get(iron).size());
        assertSame(inventory, snapshot.sources().get(iron).getFirst().token().cell().inventory());
        assertEquals(7, snapshot.cells().getFirst().priority());
    }

    @Test
    void deduplicatesProvidersAndMountedInventoriesAcrossRealGridNodes() throws Exception {
        var fixture = new Network();
        var inventory = cell();
        AEItemKey iron = AEItemKey.of(Items.IRON_INGOT);
        assertTrue(inventory.tryApplyExactTransaction(Map.of(),
                Map.of(iron.getId(), CraftingQuantity.of(12).toFluxValue())));
        var mounted = new DriveWatcher(inventory, () -> {});
        AtomicInteger mountCalls = new AtomicInteger();
        IStorageProvider provider = target -> {
            mountCalls.incrementAndGet();
            target.mount(mounted, 0);
            target.mount(mounted, 0);
        };
        fixture.addNode(provider, true, fixture.grid);
        fixture.addNode(provider, true, fixture.grid);

        var snapshot = DysonNetworkBatchSources.snapshot(fixture.grid, SOURCE);

        assertEquals(CraftingQuantity.of(12), snapshot.available().get(iron));
        assertEquals(1, snapshot.sources().get(iron).size());
        assertEquals(1, snapshot.cells().size());
        assertEquals(1, mountCalls.get());
    }

    @Test
    void ignoresInactiveAndForeignNodesWithoutDroppingOrdinaryActiveStorage() throws Exception {
        var fixture = new Network();
        var other = new Network();
        AEItemKey iron = AEItemKey.of(Items.IRON_INGOT);
        var ordinary = new DysonBatchTestSupport.Ordinary(iron, 0, 3);
        AtomicInteger rejectedMountCalls = new AtomicInteger();
        IStorageProvider rejected = target -> rejectedMountCalls.incrementAndGet();
        fixture.addNode(rejected, false, fixture.grid);
        fixture.addNode(rejected, true, other.grid);
        fixture.addNode(target -> target.mount(ordinary, 0), true, fixture.grid);

        var snapshot = DysonNetworkBatchSources.snapshot(fixture.grid, SOURCE);

        assertEquals(CraftingQuantity.of(3), snapshot.available().get(iron));
        assertEquals(1, snapshot.sources().get(iron).size());
        assertSame(ordinary, snapshot.sources().get(iron).getFirst().token().network());
        assertEquals(0, rejectedMountCalls.get());
    }

    @Test
    void snapshotReadsContentsOnceWithoutSkippingIndividualMountFilters() throws Exception {
        var fixture = new Network();
        AtomicInteger comparisons = new AtomicInteger();
        AtomicInteger probes = new AtomicInteger();
        AtomicInteger saves = new AtomicInteger();
        CompoundTag contents = new CountingContents(comparisons);
        Map<ResourceLocation, BigNumber> entries = new LinkedHashMap<>();
        for (var item : new net.minecraft.world.item.Item[] {
                Items.IRON_INGOT, Items.GOLD_INGOT, Items.COPPER_INGOT, Items.DIAMOND, Items.EMERALD}) {
            entries.put(AEItemKey.of(item).getId(), BigNumber.valueOf(100));
        }
        DysonStorageCellInventory.saveEntries(contents, entries);
        ItemStack stack = new ItemStack(Items.STONE);
        stack.set(DysonBatchTestSupport.CONTENTS, contents);
        var inventory = new DysonStorageCellInventory(stack, saves::incrementAndGet,
                DysonStorageCellInventory.Kind.ITEM, true, DysonBatchTestSupport.CONTENTS);
        AEItemKey excluded = AEItemKey.of(Items.GOLD_INGOT);
        var mounted = new DriveWatcher(inventory, () -> {}) {
            @Override
            public long extract(appeng.api.stacks.AEKey key, long amount, appeng.api.config.Actionable mode,
                                appeng.api.networking.security.IActionSource source) {
                probes.incrementAndGet();
                return key.equals(excluded) ? 0L : super.extract(key, amount, mode, source);
            }
        };
        fixture.addNode(target -> target.mount(mounted, 0), true, fixture.grid);
        comparisons.set(0);

        var snapshot = DysonNetworkBatchSources.snapshot(fixture.grid, SOURCE);

        assertEquals(1, comparisons.get(), "one read-only cell scan must not compare all NBT for every key");
        assertEquals(entries.size(), probes.get());
        assertEquals(entries.size() - 1, snapshot.available().size());
        assertFalse(snapshot.available().containsKey(excluded));
        assertEquals(CraftingQuantity.of(100), snapshot.available().get(AEItemKey.of(Items.IRON_INGOT)));
        assertEquals(0, saves.get());
        assertEquals(contents, stack.get(DysonBatchTestSupport.CONTENTS));
        assertFalse(stack.get(DysonBatchTestSupport.CONTENTS).contains("batchIdentity"));
    }

    @ParameterizedTest
    @ValueSource(ints = {-7, 0, 7})
    void deniedMountDoesNotHideAnotherReadableMountOfTheSameCell(int deniedPriority) throws Exception {
        var fixture = new Network();
        var inventory = cell();
        AEItemKey iron = AEItemKey.of(Items.IRON_INGOT);
        CraftingQuantity stored = BatchQuantityInput.parse("1e(1e11)");
        assertTrue(inventory.tryApplyExactTransaction(Map.of(), Map.of(iron.getId(), stored.toFluxValue())));
        var denied = new DriveWatcher(inventory, () -> {});
        denied.setAllowExtraction(false);
        denied.setExtractFiltering(true, true);
        var allowed = new DriveWatcher(inventory, () -> {});
        assertEquals(0L, denied.extract(iron, 1L, appeng.api.config.Actionable.SIMULATE, SOURCE));
        fixture.addNode(target -> {
            target.mount(denied, deniedPriority);
            target.mount(allowed, 0);
        }, true, fixture.grid);

        var snapshot = DysonNetworkBatchSources.snapshot(fixture.grid, SOURCE);

        assertEquals(stored, snapshot.available().get(iron));
        assertEquals(1, snapshot.sources().get(iron).size());
        assertSame(allowed, snapshot.sources().get(iron).getFirst().token().cell().visible());
        assertEquals(1, snapshot.cells().size());
        assertEquals(stored, DysonBatchTestSupport.amount(inventory, iron.getId()));
    }

    @ParameterizedTest
    @ValueSource(ints = {-7, 0, 7})
    void differentMountFiltersExposeEachCellKeyOnceWithOneReadonlyScan(int firstPriority) throws Exception {
        var fixture = new Network();
        AtomicInteger comparisons = new AtomicInteger();
        AtomicInteger saves = new AtomicInteger();
        CompoundTag contents = new CountingContents(comparisons);
        AEItemKey iron = AEItemKey.of(Items.IRON_INGOT);
        AEItemKey gold = AEItemKey.of(Items.GOLD_INGOT);
        AEItemKey copper = AEItemKey.of(Items.COPPER_INGOT);
        AEItemKey diamond = AEItemKey.of(Items.DIAMOND);
        DysonStorageCellInventory.saveEntries(contents, Map.of(iron.getId(), BigNumber.valueOf(12),
                gold.getId(), BigNumber.valueOf(17), copper.getId(), BigNumber.valueOf(23),
                diamond.getId(), BigNumber.valueOf(29)));
        ItemStack stack = new ItemStack(Items.STONE);
        stack.set(DysonBatchTestSupport.CONTENTS, contents);
        var inventory = new DysonStorageCellInventory(stack, saves::incrementAndGet,
                DysonStorageCellInventory.Kind.ITEM, true, DysonBatchTestSupport.CONTENTS);
        var first = new DriveWatcher(inventory, () -> {}) {
            @Override
            public long extract(appeng.api.stacks.AEKey key, long amount, appeng.api.config.Actionable mode,
                                appeng.api.networking.security.IActionSource source) {
                return key.equals(iron) || key.equals(copper) ? super.extract(key, amount, mode, source) : 0L;
            }
        };
        var second = new DriveWatcher(inventory, () -> {}) {
            @Override
            public long extract(appeng.api.stacks.AEKey key, long amount, appeng.api.config.Actionable mode,
                                appeng.api.networking.security.IActionSource source) {
                return key.equals(gold) || key.equals(copper) ? super.extract(key, amount, mode, source) : 0L;
            }
        };
        fixture.addNode(target -> {
            target.mount(first, firstPriority);
            target.mount(second, 0);
        }, true, fixture.grid);
        comparisons.set(0);

        var snapshot = DysonNetworkBatchSources.snapshot(fixture.grid, SOURCE);

        assertEquals(1, comparisons.get());
        assertEquals(Map.of(iron, CraftingQuantity.of(12), gold, CraftingQuantity.of(17),
                copper, CraftingQuantity.of(23)), snapshot.available());
        assertFalse(snapshot.sources().containsKey(diamond));
        assertEquals(1, snapshot.cells().size());
        for (var sources : snapshot.sources().values()) assertEquals(1, sources.size());
        assertSame(first, snapshot.sources().get(iron).getFirst().token().cell().visible());
        assertSame(second, snapshot.sources().get(gold).getFirst().token().cell().visible());
        assertEquals(0, saves.get());
        assertEquals(contents, stack.get(DysonBatchTestSupport.CONTENTS));
        assertFalse(stack.get(DysonBatchTestSupport.CONTENTS).contains("batchIdentity"));
    }

    @Test
    void legacyReadSnapshotKeepsIdentityUnassignedUntilTheTransactionStarts() throws Exception {
        var fixture = new Network();
        AEItemKey iron = AEItemKey.of(Items.IRON_INGOT);
        CraftingQuantity stored = BatchQuantityInput.parse("1e(1e11)");
        CompoundTag contents = new CompoundTag();
        DysonStorageCellInventory.saveEntries(contents, Map.of(iron.getId(), stored.toFluxValue()));
        ItemStack stack = new ItemStack(Items.STONE);
        stack.set(DysonBatchTestSupport.CONTENTS, contents);
        AtomicInteger saves = new AtomicInteger();
        var inventory = new DysonStorageCellInventory(stack, saves::incrementAndGet,
                DysonStorageCellInventory.Kind.ITEM, true, DysonBatchTestSupport.CONTENTS);
        fixture.addNode(target -> target.mount(new DriveWatcher(inventory, () -> {}), 0), true, fixture.grid);

        var snapshot = DysonNetworkBatchSources.snapshot(fixture.grid, SOURCE);
        assertEquals(stored, snapshot.available().get(iron));
        assertEquals(stored, DysonNetworkBatchSources.snapshot(fixture.grid, SOURCE).available().get(iron));
        assertTrue(DysonNetworkBatchSources.cells(fixture.grid).isEmpty());
        assertNull(inventory.existingBatchIdentity());
        assertEquals(contents, stack.get(DysonBatchTestSupport.CONTENTS));
        assertEquals(0, saves.get());

        var cell = snapshot.sources().get(iron).getFirst().token().cell();
        String locator = cell.locator();
        assertNotNull(locator);
        assertEquals(1, saves.get());
        assertEquals(1, DysonNetworkBatchSources.cells(fixture.grid).size());
        assertEquals(locator, DysonNetworkBatchSources.cells(fixture.grid).getFirst().locator());
        assertEquals(1, saves.get());
        UUID transfer = UUID.randomUUID();
        assertTrue(inventory.tryApplyExactTransaction(transfer,
                Map.of(iron.getId(), BigNumber.valueOf(1)), Map.of()));
        var restored = new DysonStorageCellInventory(stack.copy(), null,
                DysonStorageCellInventory.Kind.ITEM, true, DysonBatchTestSupport.CONTENTS);
        assertEquals(locator, new DysonNetworkBatchSources.Cell(restored, restored, 0).locator());
        assertTrue(restored.hasAppliedTransaction(transfer));
        assertTrue(restored.tryApplyExactTransaction(transfer,
                Map.of(iron.getId(), BigNumber.valueOf(1)), Map.of()));
        assertEquals(0, stored.toFluxValue().compareTo(restored.getExactAmount(iron.getId())));
    }

    @Test
    void invalidIdentityIsExcludedWithoutAssigningAnotherAccountOrChangingTheCell() throws Exception {
        var fixture = new Network();
        AEItemKey iron = AEItemKey.of(Items.IRON_INGOT);
        CompoundTag contents = new CompoundTag();
        DysonStorageCellInventory.saveEntries(contents, Map.of(iron.getId(), BigNumber.valueOf(100)));
        contents.putString("batchIdentity", "unreadable-account");
        ItemStack stack = new ItemStack(Items.STONE);
        stack.set(DysonBatchTestSupport.CONTENTS, contents);
        AtomicInteger saves = new AtomicInteger();
        var inventory = new DysonStorageCellInventory(stack, saves::incrementAndGet,
                DysonStorageCellInventory.Kind.ITEM, true, DysonBatchTestSupport.CONTENTS);
        fixture.addNode(target -> target.mount(new DriveWatcher(inventory, () -> {}), 0), true, fixture.grid);

        var snapshot = DysonNetworkBatchSources.snapshot(fixture.grid, SOURCE);

        assertTrue(snapshot.available().isEmpty());
        assertTrue(snapshot.sources().isEmpty());
        assertTrue(snapshot.cells().isEmpty());
        assertTrue(DysonNetworkBatchSources.cells(fixture.grid).isEmpty());
        assertNull(inventory.existingBatchIdentity());
        assertNull(inventory.batchIdentity());
        assertEquals(contents, stack.get(DysonBatchTestSupport.CONTENTS));
        assertEquals(0, saves.get());
    }

    private static final class CountingContents extends CompoundTag {
        private final AtomicInteger comparisons;

        private CountingContents(AtomicInteger comparisons) {
            this.comparisons = comparisons;
        }

        @Override
        public CountingContents copy() {
            CountingContents copied = new CountingContents(comparisons);
            for (String key : getAllKeys()) copied.put(key, get(key).copy());
            return copied;
        }

        @Override
        public boolean equals(Object other) {
            comparisons.incrementAndGet();
            return super.equals(other);
        }
    }

    private static final class Network {
        private final Grid grid;
        private final SetMultimap<Class<?>, IGridNode> machines = HashMultimap.create();

        private Network() throws ReflectiveOperationException {
            Class<?> unsafeType = Class.forName("sun.misc.Unsafe");
            Field singleton = unsafeType.getDeclaredField("theUnsafe");
            singleton.setAccessible(true);
            grid = (Grid) unsafeType.getMethod("allocateInstance", Class.class)
                    .invoke(singleton.get(null), Grid.class);
            Field machinesField = Grid.class.getDeclaredField("machines");
            machinesField.setAccessible(true);
            machinesField.set(grid, machines);
        }

        private void addNode(IStorageProvider provider, boolean active, IGrid connectedGrid) {
            Object owner = new Object();
            IGridNode node = proxy(IGridNode.class, (instance, method, arguments) -> switch (method.getName()) {
                case "getOwner" -> owner;
                case "getGrid" -> connectedGrid;
                case "isActive" -> active;
                case "getService" -> arguments[0] == IStorageProvider.class ? provider : null;
                case "hashCode" -> System.identityHashCode(instance);
                case "equals" -> instance == arguments[0];
                default -> throw new UnsupportedOperationException(method.getName());
            });
            machines.put(owner.getClass(), node);
        }
    }
}
