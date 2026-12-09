package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;

import appeng.api.stacks.AEItemKey;
import appeng.api.networking.security.IActionSource;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.AbsoluteMiningInventory;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingExportSettings;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.AE2StorageCellTarget;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.List;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonExactNetworkTransfer.MountedStorage;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import sonar.fluxnetworks.api.energy.BigNumber;

class MiningHubAE2WirelessOutputTest {
    private static final ResourceLocation IRON = ResourceLocation.parse("minecraft:iron_ingot");

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void partialNetworkInsertionReturnsUnacceptedReservationAndCountsOnlyAcceptedAmount() {
        OreProcessingExportSettings settings = new OreProcessingExportSettings();
        assertTrue(settings.configure(IRON, OreProcessingExportSettings.Kind.MINED_ITEM, true, ""));
        AtomicLong cache = new AtomicLong(100);

        long inserted = MiningHubAE2WirelessOutput.transferReserved(settings, IRON,
                OreProcessingExportSettings.Kind.MINED_ITEM, 100,
                amount -> cache.getAndAdd(-amount), amount -> Math.min(amount, 30),
                cache::addAndGet);

        assertEquals(30, inserted);
        assertEquals(70, cache.get());
        assertTrue(settings.encodeRules(OreProcessingExportSettings.Kind.MINED_ITEM)
                .contains(",30"));
    }

    @Test
    void rejectedNetworkInsertionRestoresEntireReservationWithoutCountingIt() {
        OreProcessingExportSettings settings = new OreProcessingExportSettings();
        assertTrue(settings.configure(IRON, OreProcessingExportSettings.Kind.PROCESSED_ITEM, true, ""));
        AtomicLong cache = new AtomicLong(100);

        long inserted = MiningHubAE2WirelessOutput.transferReserved(settings, IRON,
                OreProcessingExportSettings.Kind.PROCESSED_ITEM, 100,
                amount -> cache.getAndAdd(-amount), amount -> 0, cache::addAndGet);

        assertEquals(0, inserted);
        assertEquals(100, cache.get());
        assertTrue(settings.encodeRules(OreProcessingExportSettings.Kind.PROCESSED_ITEM)
                .contains(",0"));
    }

    @Test
    void transferDoesNotStartWhenCacheCannotRepresentFiniteExtraction() {
        OreProcessingExportSettings settings = new OreProcessingExportSettings();
        assertTrue(settings.configure(IRON, OreProcessingExportSettings.Kind.MINED_ITEM, true, ""));
        AtomicLong cache = new AtomicLong(0);

        long inserted = MiningHubAE2WirelessOutput.transferReserved(settings, IRON,
                OreProcessingExportSettings.Kind.MINED_ITEM, 0,
                amount -> cache.getAndAdd(-amount), amount -> amount, cache::addAndGet);

        assertEquals(0, inserted);
        assertEquals(0, cache.get());
    }

    @Test
    void meStorageQuoteHidesFiniteAmountsThatWouldBeSwallowedByFluxPrecision() {
        assertEquals(MiningPortMEStorage.OPERATIONAL_WINDOW,
                MiningPortMEStorage.quote(BigNumber.valueOf(MiningPortMEStorage.OPERATIONAL_WINDOW)));
        assertEquals(0, MiningPortMEStorage.quote(BigNumber.scientific("1", "10000")));
    }

    @Test
    void wirelessExactPushPersistsEachMountedDysonCellOncePerPass() {
        AtomicInteger saves = new AtomicInteger();
        var stack = new ItemStack(Items.STONE);
        var cell = new DysonStorageCellInventory(stack, saves::incrementAndGet,
                DysonStorageCellInventory.Kind.ITEM, true, DysonBatchTestSupport.CONTENTS);
        var mount = new MountedStorage(cell, 0);
        var settings = new OreProcessingExportSettings();
        var source = new AbsoluteMiningInventory();
        var huge = BigNumber.scientific("1", "100000000000");
        var resources = List.of(Items.IRON_INGOT, Items.GOLD_INGOT, Items.DIAMOND);
        for (var resource : resources) {
            var id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(resource);
            source.addItem(new ItemStack(resource), huge);
            assertTrue(settings.configure(id, OreProcessingExportSettings.Kind.MINED_ITEM, true, ""));
        }

        boolean changed = MiningHubAE2WirelessOutput.withBatchedExactStorages(List.of(mount), () -> {
            for (var resource : resources) {
                var key = AEItemKey.of(resource);
                assertTrue(MiningHubAE2WirelessOutput.pushEntry(settings, key.getId(),
                        OreProcessingExportSettings.Kind.MINED_ITEM, source, key, null, null,
                        List.of(), List.of(mount), IActionSource.empty()));
            }
            assertEquals(0, saves.get());
            return true;
        });

        assertTrue(changed);
        assertEquals(1, saves.get());
        var reloaded = new DysonStorageCellInventory(stack, null,
                DysonStorageCellInventory.Kind.ITEM, true, DysonBatchTestSupport.CONTENTS);
        assertEquals(resources.size(), reloaded.exactEntries().size());
        assertTrue(source.itemEntries().isEmpty());
        reloaded.exactEntries().forEach(entry -> assertEquals(0, huge.compareTo(entry.amount())));
    }

    @Test
    void explicitCellScanningRunsOnlyForEnabledTargetsInAnyResourceCategory() {
        var target = new AE2StorageCellTarget("minecraft:overworld", 1L, 0,
                "ae2:item_storage_cell_1k", "");
        var destinations = List.of(new AE2ExportStorageTargets.Destination(null, null, null, 0));
        for (var kind : List.of(OreProcessingExportSettings.Kind.MINED_ITEM,
                OreProcessingExportSettings.Kind.PROCESSED_ITEM,
                OreProcessingExportSettings.Kind.FLUID)) {
            var settings = new OreProcessingExportSettings();
            var scans = new AtomicInteger();
            java.util.function.Supplier<List<AE2ExportStorageTargets.Destination>> scan = () -> {
                scans.incrementAndGet();
                return destinations;
            };
            assertTrue(MiningHubAE2WirelessOutput.selectedDestinations(settings, scan).isEmpty());
            assertTrue(settings.setCellTarget(IRON, kind, target));
            assertTrue(MiningHubAE2WirelessOutput.selectedDestinations(settings, scan).isEmpty());
            assertEquals(0, scans.get());
            assertTrue(settings.configure(IRON, kind, true, ""));
            assertSame(destinations, MiningHubAE2WirelessOutput.selectedDestinations(settings, scan));
            assertEquals(1, scans.get());
            assertTrue(settings.setCellTarget(IRON, kind, null));
            assertTrue(MiningHubAE2WirelessOutput.selectedDestinations(settings, scan).isEmpty());
            assertEquals(1, scans.get());
        }
    }

    @Test
    void duplicateMountsDoNotLeaveTheCellInAnUnfinishedBatch() {
        AtomicInteger saves = new AtomicInteger();
        var cell = new DysonStorageCellInventory(new ItemStack(Items.STONE), saves::incrementAndGet,
                DysonStorageCellInventory.Kind.ITEM, true, DysonBatchTestSupport.CONTENTS);
        var mount = new MountedStorage(cell, 0);

        assertThrows(IllegalStateException.class, () ->
                MiningHubAE2WirelessOutput.withBatchedExactStorages(List.of(mount, mount), () -> {
                    cell.insertExact(IRON, BigNumber.valueOf(1), false);
                    throw new IllegalStateException("output interrupted");
                }));

        assertEquals(1, saves.get());
        cell.insertExact(IRON, BigNumber.valueOf(1), false);
        assertEquals(2, saves.get());
        assertEquals(0, BigNumber.valueOf(2).compareTo(cell.exactEntries().getFirst().amount()));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void hostSaveFailuresStillFinishAndPersistEveryMountedCellBatch(boolean bulk) {
        var firstFailure = new IllegalStateException("last mounted host save failed");
        var secondFailure = new IllegalArgumentException("middle mounted host save failed");
        var cells = List.of(batchCell(bulk, () -> {}),
                batchCell(bulk, () -> { throw secondFailure; }),
                batchCell(bulk, () -> { throw firstFailure; }));

        var failure = assertThrows(IllegalStateException.class, () ->
                MiningHubAE2WirelessOutput.withBatchedExactStorages(batchMounts(cells), () -> {
                    insertAll(cells);
                    return true;
                }));

        assertSame(firstFailure, failure);
        assertArrayEquals(new Throwable[]{secondFailure}, failure.getSuppressed());
        assertClosedAndPersisted(cells);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void operationFailureKeepsAllHostSaveFailuresWithoutSkippingOtherBatches(boolean bulk) {
        var operationFailure = new UnsupportedOperationException("export operation failed");
        var firstFailure = new IllegalStateException("last mounted host save failed");
        var secondFailure = new IllegalArgumentException("middle mounted host save failed");
        var cells = List.of(batchCell(bulk, () -> {}),
                batchCell(bulk, () -> { throw secondFailure; }),
                batchCell(bulk, () -> { throw firstFailure; }));

        var failure = assertThrows(UnsupportedOperationException.class, () ->
                MiningHubAE2WirelessOutput.withBatchedExactStorages(batchMounts(cells), () -> {
                    insertAll(cells);
                    throw operationFailure;
                }));

        assertSame(operationFailure, failure);
        assertArrayEquals(new Throwable[]{firstFailure, secondFailure}, failure.getSuppressed());
        assertClosedAndPersisted(cells);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void hostSaveErrorStillFinishesOtherMountedCellBatchesBeforePropagating(boolean bulk) {
        var saveFailure = new AssertionError("host save failed with an error");
        var cells = List.of(batchCell(bulk, () -> {}), batchCell(bulk, () -> {}),
                batchCell(bulk, () -> { throw saveFailure; }));

        var failure = assertThrows(AssertionError.class, () ->
                MiningHubAE2WirelessOutput.withBatchedExactStorages(batchMounts(cells), () -> {
                    insertAll(cells);
                    return true;
                }));

        assertSame(saveFailure, failure);
        assertEquals(0, failure.getSuppressed().length);
        assertClosedAndPersisted(cells);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void sharedOperationAndSaveFailureDoesNotReplaceTheCauseWithSelfSuppression(boolean bulk) {
        var sharedFailure = new IllegalStateException("shared operation and save failure");
        var otherFailure = new IllegalArgumentException("another host save failed");
        var cells = List.of(batchCell(bulk, () -> {}),
                batchCell(bulk, () -> { throw otherFailure; }),
                batchCell(bulk, () -> { throw sharedFailure; }));

        var failure = assertThrows(IllegalStateException.class, () ->
                MiningHubAE2WirelessOutput.withBatchedExactStorages(batchMounts(cells), () -> {
                    insertAll(cells);
                    throw sharedFailure;
                }));

        assertSame(sharedFailure, failure);
        assertArrayEquals(new Throwable[]{otherFailure}, failure.getSuppressed());
        assertClosedAndPersisted(cells);
    }

    private static BatchCell batchCell(boolean bulk, Runnable failOnFirstSave) {
        var stack = new ItemStack(Items.STONE);
        var saves = new AtomicInteger();
        var firstSave = new AtomicBoolean(true);
        var inventory = new DysonStorageCellInventory(stack, () -> {
            saves.incrementAndGet();
            if (firstSave.getAndSet(false)) failOnFirstSave.run();
        }, DysonStorageCellInventory.Kind.ITEM, bulk, DysonBatchTestSupport.CONTENTS);
        return new BatchCell(stack, inventory, saves, bulk);
    }

    private static List<MountedStorage> batchMounts(List<BatchCell> cells) {
        return cells.stream().map(cell -> new MountedStorage(cell.inventory(), 0)).toList();
    }

    private static void insertAll(List<BatchCell> cells) {
        for (var cell : cells) {
            assertEquals(0, BigNumber.valueOf(1).compareTo(
                    cell.inventory().insertExact(IRON, BigNumber.valueOf(1), false)));
        }
    }

    private static void assertClosedAndPersisted(List<BatchCell> cells) {
        for (var cell : cells) {
            assertEquals(1, cell.saves().get());
            assertThrows(IllegalStateException.class, cell.inventory()::endBatch);
            var reloaded = new DysonStorageCellInventory(cell.stack(), null,
                    DysonStorageCellInventory.Kind.ITEM, cell.bulk(), DysonBatchTestSupport.CONTENTS);
            assertEquals(0, BigNumber.valueOf(1).compareTo(reloaded.exactEntries().getFirst().amount()));
            assertEquals(0, BigNumber.valueOf(1).compareTo(
                    cell.inventory().insertExact(IRON, BigNumber.valueOf(1), false)));
            assertEquals(2, cell.saves().get());
            reloaded = new DysonStorageCellInventory(cell.stack(), null,
                    DysonStorageCellInventory.Kind.ITEM, cell.bulk(), DysonBatchTestSupport.CONTENTS);
            assertEquals(0, BigNumber.valueOf(2).compareTo(reloaded.exactEntries().getFirst().amount()));
        }
    }

    private record BatchCell(ItemStack stack, DysonStorageCellInventory inventory, AtomicInteger saves, boolean bulk) {
    }
}
