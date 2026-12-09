package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.*;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.api.storage.MEStorage;
import appeng.me.storage.DriveWatcher;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.biology.BiologicalLootInventory;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.AE2StorageCellTarget;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingExportSettings;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.BigNumber;

class BiologicalAE2WirelessOutputTest {
    private static final DataComponentType<CompoundTag> CONTENTS =
            DataComponentType.<CompoundTag>builder().persistent(CompoundTag.CODEC).build();

    @Test
    void bothKindsDefaultToWholeBigNumberExportWithoutFiniteCalls() {
        for (var kind : List.of(OreProcessingExportSettings.Kind.MINED_ITEM,
                OreProcessingExportSettings.Kind.PROCESSED_ITEM)) {
            ItemStack stack = new ItemStack(kind == OreProcessingExportSettings.Kind.MINED_ITEM
                    ? Items.PIG_SPAWN_EGG : Items.PORKCHOP);
            BiologicalLootInventory source = inventory(stack, "1e1000");
            DysonStorageCellInventory cell = cell();
            OreProcessingExportSettings settings = new OreProcessingExportSettings();

            assertTrue(push(settings, kind, source, stack, null,
                    List.of(new DysonExactNetworkTransfer.MountedStorage(cell, 0)), (storage, key, amount) -> {
                        fail("BigNumber output reached the finite API");
                        return 0;
                    }));

            assertTrue(source.entries().isEmpty());
            assertAmount("1e1000", cell.exactEntries().getFirst().amount());
            assertTrue(settings.rules(kind).get(id(stack)).enabled());
        }
    }

    @Test
    void existingDisabledRuleIsPreserved() {
        ItemStack stack = new ItemStack(Items.PIG_SPAWN_EGG);
        var source = inventory(stack, "100");
        var settings = new OreProcessingExportSettings();
        settings.configure(id(stack), OreProcessingExportSettings.Kind.MINED_ITEM, false, "");
        DysonStorageCellInventory cell = cell();

        assertFalse(push(settings, OreProcessingExportSettings.Kind.MINED_ITEM, source, stack, null,
                List.of(new DysonExactNetworkTransfer.MountedStorage(cell, 0)), (storage, key, amount) -> 0));

        assertAmount("100", source.total());
        assertTrue(cell.exactEntries().isEmpty());
        assertFalse(settings.rules(OreProcessingExportSettings.Kind.MINED_ITEM).get(id(stack)).enabled());
    }

    @Test
    void cumulativeBigNumberLimitCountsOnlyAcceptedOutputAndSurvivesReload() {
        ItemStack stack = new ItemStack(Items.PORKCHOP);
        var source = inventory(stack, "1e32");
        var settings = new OreProcessingExportSettings();
        var kind = OreProcessingExportSettings.Kind.PROCESSED_ITEM;
        settings.configure(id(stack), kind, true, "1e30");
        DysonStorageCellInventory cell = cell();
        var mounts = List.of(new DysonExactNetworkTransfer.MountedStorage(cell, 0));

        assertTrue(push(settings, kind, source, stack, null, mounts, (storage, key, amount) -> 0));
        assertAmount("1e30", cell.exactEntries().getFirst().amount());
        assertAmount("9.9e31", source.total());
        var restored = new OreProcessingExportSettings();
        restored.load(settings.save());
        assertFalse(push(restored, kind, source, stack, null, mounts, (storage, key, amount) -> 0));
        assertAmount("9.9e31", source.total());
    }

    @Test
    void ordinaryStorageRetainsItsFiniteCapacityAndRefundsTheRest() {
        ItemStack stack = new ItemStack(Items.PIG_SPAWN_EGG);
        var source = inventory(stack, "100");
        AtomicLong delivered = new AtomicLong();
        MEStorage ordinary = storage(true);

        assertTrue(push(new OreProcessingExportSettings(), OreProcessingExportSettings.Kind.MINED_ITEM,
                source, stack, ordinary, List.of(), (destination, key, amount) -> {
                    assertSame(ordinary, destination);
                    long accepted = Math.min(17L, amount);
                    delivered.addAndGet(accepted);
                    return accepted;
                }));

        assertEquals(17L, delivered.get());
        assertAmount("83", source.total());
    }

    @Test
    void filteredMountedCellCannotReceiveExactOutput() {
        ItemStack stack = new ItemStack(Items.PIG_SPAWN_EGG);
        var source = inventory(stack, "1e40");
        DysonStorageCellInventory cell = cell();
        AtomicLong probes = new AtomicLong();
        DriveWatcher filtered = new DriveWatcher(cell, () -> { }) {
            @Override
            public long insert(AEKey key, long amount, Actionable mode, IActionSource source) {
                assertEquals(Actionable.SIMULATE, mode);
                probes.incrementAndGet();
                return 0L;
            }
        };
        var mounts = List.of(new DysonExactNetworkTransfer.MountedStorage(filtered, 0));

        assertFalse(push(new OreProcessingExportSettings(), OreProcessingExportSettings.Kind.MINED_ITEM,
                source, stack, null, mounts, (storage, key, amount) -> 0));

        assertAmount("1e40", source.total());
        assertTrue(cell.exactEntries().isEmpty());
        assertEquals(1L, probes.get());
    }

    @Test
    void customizedLootDoesNotLoseComponentsInAnExactCell() {
        ItemStack stack = new ItemStack(Items.PORKCHOP);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("special loot"));
        var source = inventory(stack, "1e40");
        DysonStorageCellInventory cell = cell();

        assertFalse(push(new OreProcessingExportSettings(), OreProcessingExportSettings.Kind.PROCESSED_ITEM,
                source, stack, null, List.of(new DysonExactNetworkTransfer.MountedStorage(cell, 0)),
                (storage, key, amount) -> 0));

        assertAmount("1e40", source.total());
        assertTrue(cell.exactEntries().isEmpty());
        assertTrue(ItemStack.isSameItemSameComponents(stack, source.entries().getFirst().stack()));
    }

    @Test
    void missingSelectedCellCannotFallBackToAnotherCellOrNetwork() {
        ItemStack stack = new ItemStack(Items.PIG_SPAWN_EGG);
        var source = inventory(stack, "1e40");
        var settings = new OreProcessingExportSettings();
        var kind = OreProcessingExportSettings.Kind.MINED_ITEM;
        settings.setCellTarget(id(stack), kind, new AE2StorageCellTarget("minecraft:overworld",
                BlockPos.ZERO.asLong(), 0, "minecraft:stone", "00000000-0000-0000-0000-000000000001"));
        settings.configure(id(stack), kind, true, "");
        DysonStorageCellInventory other = cell();

        assertFalse(push(settings, kind, source, stack, storage(true),
                List.of(new DysonExactNetworkTransfer.MountedStorage(other, 0)), (storage, key, amount) -> {
                    fail("Missing selected cell fell back to an unrelated destination");
                    return 0;
                }));

        assertAmount("1e40", source.total());
        assertTrue(other.exactEntries().isEmpty());
    }

    @Test
    void insertionReceivesOnlyTheActuallyReservedBalance() {
        ItemStack stack = new ItemStack(Items.PIG_SPAWN_EGG);
        var source = inventory(stack, "3");

        BigNumber delivered = BiologicalAE2WirelessOutput.transferReserved(source, stack,
                new BigNumber("1e40"), amount -> {
                    assertAmount("3", amount);
                    return amount;
                });

        assertAmount("3", delivered);
        assertAmount("0", source.total());
    }

    @Test
    void exceptionsAndPartialAcceptanceRefundTheUndeliveredBigNumber() {
        ItemStack stack = new ItemStack(Items.PIG_SPAWN_EGG);
        var source = inventory(stack, "1e40");

        assertAmount("0", BiologicalAE2WirelessOutput.transferReserved(source, stack,
                new BigNumber("1e40"), amount -> {
                    throw new IllegalStateException("destination unavailable");
                }));
        assertAmount("1e40", source.total());
        assertAmount("3e39", BiologicalAE2WirelessOutput.transferReserved(source, stack,
                new BigNumber("1e40"), amount -> new BigNumber("3e39")));
        assertAmount("7e39", source.total());
    }

    @Test
    void aWholeBiologicalRoundPersistsEachExactCellOnceAcrossAllResourcesAndMounts() {
        var source = new BiologicalLootInventory();
        for (var item : List.of(Items.PIG_SPAWN_EGG, Items.COW_SPAWN_EGG, Items.CHICKEN_SPAWN_EGG)) {
            source.add(new ItemStack(item), new BigNumber("1e1000"));
        }
        AtomicInteger saves = new AtomicInteger();
        ItemStack backing = new ItemStack(Items.STONE);
        var cell = new DysonStorageCellInventory(backing, () -> saves.incrementAndGet(),
                DysonStorageCellInventory.Kind.ITEM, true, CONTENTS);
        var mounts = List.of(new DysonExactNetworkTransfer.MountedStorage(new DriveWatcher(cell, () -> { }), 10),
                new DysonExactNetworkTransfer.MountedStorage(new DriveWatcher(cell, () -> { }), 0));

        assertTrue(BiologicalAE2WirelessOutput.pushEntries(new OreProcessingExportSettings(),
                OreProcessingExportSettings.Kind.MINED_ITEM, source, null, List.of(), mounts,
                IActionSource.empty(), () -> true, (destination, key, amount) -> {
                    fail("Whole biological output reached the finite API");
                    return 0;
                }));

        assertTrue(source.entries().isEmpty());
        assertEquals(1, saves.get());
        var reloaded = new DysonStorageCellInventory(backing, null,
                DysonStorageCellInventory.Kind.ITEM, true, CONTENTS);
        assertEquals(3, reloaded.exactEntries().size());
        for (var entry : reloaded.exactEntries()) assertAmount("1e1000", entry.amount());
    }

    @Test
    void wholeRoundExportsOnlyCaptureSurplusNeededByAnAdjacentProcessor() {
        var source = new BiologicalLootInventory();
        source.add(new ItemStack(Items.PIG_SPAWN_EGG), BigNumber.valueOf(100));
        source.add(new ItemStack(Items.BONE), BigNumber.valueOf(9));
        var cell = cell();

        assertTrue(BiologicalAE2WirelessOutput.pushEntries(new OreProcessingExportSettings(),
                OreProcessingExportSettings.Kind.MINED_ITEM, source, null, List.of(),
                List.of(new DysonExactNetworkTransfer.MountedStorage(cell, 0)), IActionSource.empty(),
                () -> true, (destination, key, amount) -> {
                    fail("Capture output reached the finite API");
                    return 0;
                }, stack -> stack.is(Items.PIG_SPAWN_EGG) ? BigNumber.valueOf(80) : new BigNumber(0)));

        assertEquals(2, cell.exactEntries().size());
        assertAmount("20", cell.exactEntries().stream()
                .filter(entry -> entry.id().equals(id(new ItemStack(Items.PIG_SPAWN_EGG))))
                .findFirst().orElseThrow().amount());
        assertAmount("9", cell.exactEntries().stream()
                .filter(entry -> entry.id().equals(id(new ItemStack(Items.BONE))))
                .findFirst().orElseThrow().amount());
        assertEquals(1, source.entries().size());
        assertTrue(source.entries().getFirst().stack().is(Items.PIG_SPAWN_EGG));
        assertAmount("80", source.total());
    }

    @Test
    void finiteNetworkExportAlsoLeavesTheProcessorReservationCached() {
        ItemStack stack = new ItemStack(Items.PIG_SPAWN_EGG);
        var source = inventory(stack, "100");
        AtomicLong delivered = new AtomicLong();
        MEStorage ordinary = storage(true);

        assertTrue(BiologicalAE2WirelessOutput.pushEntries(new OreProcessingExportSettings(),
                OreProcessingExportSettings.Kind.MINED_ITEM, source, ordinary, List.of(), List.of(),
                IActionSource.empty(), () -> true, (destination, key, amount) -> {
                    delivered.addAndGet(amount);
                    return amount;
                }, ignored -> BigNumber.valueOf(80)));

        assertEquals(20L, delivered.get());
        assertAmount("80", source.total());
    }

    @Test
    void precisionLimitedReservationKeepsRepresentableBigNumberCache() {
        ItemStack stack = new ItemStack(Items.PIG_SPAWN_EGG);
        var source = inventory(stack, "1e1000");
        var cell = cell();

        assertTrue(BiologicalAE2WirelessOutput.pushEntries(new OreProcessingExportSettings(),
                OreProcessingExportSettings.Kind.MINED_ITEM, source, null, List.of(),
                List.of(new DysonExactNetworkTransfer.MountedStorage(cell, 0)), IActionSource.empty(),
                () -> true, (destination, key, amount) -> {
                    fail("BigNumber capture output reached the finite API");
                    return 0;
                }, ignored -> BigNumber.valueOf(80)));

        assertAmount("5e999", source.total());
        assertAmount("5e999", cell.exactEntries().getFirst().amount());
    }

    @Test
    void interruptedOrInactiveRoundCannotExportTheNextResource() {
        var source = inventory(new ItemStack(Items.PIG_SPAWN_EGG), "1e40");
        source.add(new ItemStack(Items.COW_SPAWN_EGG), new BigNumber("1e40"));
        var cell = cell();
        AtomicInteger checks = new AtomicInteger();

        assertTrue(BiologicalAE2WirelessOutput.pushEntries(new OreProcessingExportSettings(),
                OreProcessingExportSettings.Kind.MINED_ITEM, source, null, List.of(),
                List.of(new DysonExactNetworkTransfer.MountedStorage(cell, 0)), IActionSource.empty(),
                () -> checks.incrementAndGet() == 1, (destination, key, amount) -> 0));

        assertEquals(1, cell.exactEntries().size());
        assertEquals(id(new ItemStack(Items.PIG_SPAWN_EGG)), cell.exactEntries().getFirst().id());
        assertEquals(1, source.entries().size());
        assertTrue(source.entries().getFirst().stack().is(Items.COW_SPAWN_EGG));
        assertAmount("1e40", source.total());
        assertFalse(BiologicalAE2WirelessOutput.pushEntries(new OreProcessingExportSettings(),
                OreProcessingExportSettings.Kind.MINED_ITEM, source, null, List.of(),
                List.of(new DysonExactNetworkTransfer.MountedStorage(cell, 0)), IActionSource.empty(),
                () -> false, (destination, key, amount) -> {
                    fail("Inactive output reached storage");
                    return 0;
                }));
        assertAmount("1e40", source.total());
    }

    @Test
    void aSelectedCellReceivesTheWholeBatchWithoutTouchingOtherStorage() {
        ItemStack stack = new ItemStack(Items.PORKCHOP);
        var source = inventory(stack, "1e1000");
        var selected = cell();
        var other = cell();
        var target = new AE2StorageCellTarget("minecraft:overworld", BlockPos.ZERO.asLong(),
                0, "minecraft:stone", selected.batchIdentity().toString());
        var settings = new OreProcessingExportSettings();
        var kind = OreProcessingExportSettings.Kind.PROCESSED_ITEM;
        settings.configure(id(stack), kind, true, "");
        settings.setCellTarget(id(stack), kind, target);
        var destination = new AE2ExportStorageTargets.Destination(target,
                new DriveWatcher(selected, () -> { }), selected, 0);

        assertTrue(BiologicalAE2WirelessOutput.pushEntry(settings, kind, source, stack,
                storage(true), List.of(destination),
                List.of(new DysonExactNetworkTransfer.MountedStorage(other, 10)), IActionSource.empty(),
                (storage, key, amount) -> {
                    fail("Selected exact storage fell back to the network");
                    return 0;
                }));

        assertTrue(source.entries().isEmpty());
        assertAmount("1e1000", selected.exactEntries().getFirst().amount());
        assertTrue(other.exactEntries().isEmpty());
    }

    @Test
    void aDisabledSelectedCellDoesNotTriggerDestinationScanning() {
        var settings = new OreProcessingExportSettings();
        var stack = new ItemStack(Items.PIG_SPAWN_EGG);
        var kind = OreProcessingExportSettings.Kind.MINED_ITEM;
        settings.configure(id(stack), kind, false, "");
        settings.setCellTarget(id(stack), kind, new AE2StorageCellTarget("minecraft:overworld",
                BlockPos.ZERO.asLong(), 0, "minecraft:stone", "00000000-0000-0000-0000-000000000002"));
        AtomicInteger scans = new AtomicInteger();

        assertTrue(MiningHubAE2WirelessOutput.selectedDestinations(settings, () -> {
            scans.incrementAndGet();
            return List.of();
        }).isEmpty());
        assertEquals(0, scans.get());
        settings.configure(id(stack), kind, true, "");
        MiningHubAE2WirelessOutput.selectedDestinations(settings, () -> {
            scans.incrementAndGet();
            return List.of();
        });
        assertEquals(1, scans.get());
    }

    private static boolean push(OreProcessingExportSettings settings, OreProcessingExportSettings.Kind kind,
                                BiologicalLootInventory source, ItemStack stack, MEStorage network,
                                List<DysonExactNetworkTransfer.MountedStorage> mounts,
                                BiologicalAE2WirelessOutput.FiniteInsertion insertion) {
        return BiologicalAE2WirelessOutput.pushEntry(settings, kind, source, stack, network,
                List.of(), mounts, IActionSource.empty(), insertion);
    }

    private static MEStorage storage(boolean accepts) {
        return new MEStorage() {
            @Override public Component getDescription() { return Component.literal("test storage"); }
            @Override public long insert(AEKey key, long amount, Actionable mode, IActionSource source) {
                return accepts ? amount : 0L;
            }
        };
    }

    private static DysonStorageCellInventory cell() {
        return new DysonStorageCellInventory(new ItemStack(Items.STONE), null,
                DysonStorageCellInventory.Kind.ITEM, true, CONTENTS);
    }

    private static BiologicalLootInventory inventory(ItemStack stack, String amount) {
        BiologicalLootInventory inventory = new BiologicalLootInventory();
        inventory.add(stack, new BigNumber(amount));
        return inventory;
    }

    private static ResourceLocation id(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem());
    }

    private static void assertAmount(String expected, BigNumber actual) {
        assertEquals(0, new BigNumber(expected).compareTo(actual));
    }
}
