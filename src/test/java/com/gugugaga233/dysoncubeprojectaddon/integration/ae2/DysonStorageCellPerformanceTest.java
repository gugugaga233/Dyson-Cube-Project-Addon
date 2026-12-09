package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.api.config.Actionable;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.me.storage.DriveWatcher;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestReporter;
import sonar.fluxnetworks.api.energy.BigNumber;

class DysonStorageCellPerformanceTest {
    @Test
    void recordsTheProductionNetworkSnapshotWithoutSkippingRealKeysOrMountPermissions(
            TestReporter reporter) throws IOException {
        var keys = BuiltInRegistries.ITEM.stream()
                .filter(item -> item != Items.AIR)
                .map(AEItemKey::of)
                .filter(BatchItemIdentity::isSupportedOutput)
                .limit(300).toList();
        assertEquals(300, keys.size());
        StringBuilder report = new StringBuilder();
        CraftingQuantity expected = CraftingQuantity.from(BigNumber.scientific("7.5", "100000000000"));
        for (boolean bulk : new boolean[] {false, true}) {
            Map<ResourceLocation, BigNumber> entries = new LinkedHashMap<>();
            keys.forEach(key -> entries.put(key.getId(), expected.toFluxValue()));
            CompoundTag contents = new CompoundTag();
            DysonStorageCellInventory.saveEntries(contents, entries);
            ItemStack stack = new ItemStack(Items.STONE);
            stack.set(DysonBatchTestSupport.CONTENTS, contents);
            var inventory = new DysonStorageCellInventory(stack, null,
                    DysonStorageCellInventory.Kind.ITEM, bulk, DysonBatchTestSupport.CONTENTS);
            AtomicInteger permissionChecks = new AtomicInteger();
            var mounted = new DriveWatcher(inventory, () -> {}) {
                @Override
                public long extract(AEKey key, long amount, Actionable mode,
                                    appeng.api.networking.security.IActionSource source) {
                    permissionChecks.incrementAndGet();
                    return super.extract(key, amount, mode, source);
                }
            };
            var fixture = new DysonBatchTestSupport.Grid();
            fixture.mount(mounted, 0);
            CompoundTag before = contents.copy();
            long[] elapsed = new long[20];
            for (int iteration = -5; iteration < elapsed.length; iteration++) {
                long started = System.nanoTime();
                var snapshot = DysonNetworkBatchSources.snapshot(fixture.grid, DysonBatchTestSupport.SOURCE);
                if (iteration >= 0) elapsed[iteration] = System.nanoTime() - started;
                assertEquals(keys.size(), snapshot.available().size());
                assertEquals(keys.size(), snapshot.sources().size());
                keys.forEach(key -> assertEquals(expected, snapshot.available().get(key)));
                assertEquals(1, snapshot.cells().size());
            }
            Arrays.sort(elapsed);
            assertEquals(25 * keys.size(), permissionChecks.get());
            assertEquals(before, stack.get(DysonBatchTestSupport.CONTENTS));
            report.append(String.format(Locale.ROOT,
                    "item-%s: registeredKeys=%d, amount=7.5E100000000000, scans=20, "
                            + "networkSnapshot-p50/p95=%.3f/%.3fms, permissionChecks=%d%n",
                    bulk ? "bulk" : "normal", keys.size(),
                    percentile(elapsed, 0.5), percentile(elapsed, 0.95), permissionChecks.get()));
        }
        reporter.publishEntry("network-snapshot-performance", report.toString());
        Files.writeString(Path.of(System.getProperty("java.io.tmpdir"),
                "dyson-network-snapshot-performance.txt"), report.toString(), StandardCharsets.UTF_8);
    }

    @Test
    void recordsFourCellModesAndValidatesCachedHugeInventories(TestReporter reporter) throws IOException {
        StringBuilder report = new StringBuilder();
        for (DysonStorageCellInventory.Kind kind : DysonStorageCellInventory.Kind.values()) {
            for (boolean bulk : new boolean[] {false, true}) {
                Map<ResourceLocation, BigNumber> entries = new LinkedHashMap<>();
                for (int index = 0; index < 300; index++) {
                    entries.put(ResourceLocation.parse("test:resource_" + index),
                            BigNumber.scientific("7.5", "100000000000"));
                }
                CompoundTag contents = new CompoundTag();
                DysonStorageCellInventory.saveEntries(contents, entries);
                ItemStack stack = new ItemStack(Items.STONE);
                stack.set(DysonBatchTestSupport.CONTENTS, contents);
                DysonStorageCellInventory inventory = new DysonStorageCellInventory(
                        stack, null, kind, bulk, DysonBatchTestSupport.CONTENTS);
                assertEquals(kind, inventory.kind());
                assertEquals(bulk, inventory.isBulk());
                assertEquals(entries.size(), inventory.exactEntries().size());
                assertTrue(inventory.getTotalAmount().compareTo(BigNumber.valueOf(Long.MAX_VALUE)) > 0);
                String totalBefore = inventory.getTotalDisplay();
                ResourceLocation missing = ResourceLocation.parse("test:overflow");
                assertTrue(inventory.canApplySingleExactTransfer(missing, BigNumber.valueOf(1L), false));
                long[] before = measure(inventory, entries, false);
                long[] after = measure(inventory, entries, true);
                long[] readSnapshot = measureSnapshot(inventory, entries);
                assertEquals(totalBefore, inventory.getTotalDisplay());
                assertEquals(entries.size(), inventory.getStoredTypeCount());
                report.append(String.format(Locale.ROOT,
                        "%s-%s: syntheticTypes=%d, amount=7.5E100000000000, scans=20, "
                                + "copyProbe-p50/p95=%.3f/%.3fms, singleProbe-p50/p95=%.3f/%.3fms, "
                                + "readSnapshot-p50/p95=%.3f/%.3fms%n",
                        kind.id(), bulk ? "bulk" : "normal", entries.size(),
                        percentile(before, 0.5), percentile(before, 0.95),
                        percentile(after, 0.5), percentile(after, 0.95),
                        percentile(readSnapshot, 0.5), percentile(readSnapshot, 0.95)));
            }
        }
        reporter.publishEntry("cell-performance", report.toString());
        Files.writeString(Path.of(System.getProperty("java.io.tmpdir"),
                "dyson-storage-cell-performance.txt"), report.toString(), StandardCharsets.UTF_8);
    }

    private static long[] measure(DysonStorageCellInventory inventory,
                                  Map<ResourceLocation, BigNumber> entries, boolean optimized) {
        long[] elapsed = new long[20];
        BigNumber amount = BigNumber.valueOf(1L);
        int accepted = 0;
        for (int iteration = -5; iteration < elapsed.length; iteration++) {
            long started = System.nanoTime();
            for (ResourceLocation id : entries.keySet()) {
                if (optimized ? inventory.canApplySingleExactTransfer(id, amount, true)
                        : DysonStorageCellInventory.calculateTransactionResult(entries,
                                Map.of(id, amount), Map.of()) != null) accepted++;
            }
            assertEquals(entries.size(), inventory.exactEntries().size());
            if (iteration >= 0) elapsed[iteration] = System.nanoTime() - started;
        }
        assertEquals(25 * entries.size(), accepted);
        Arrays.sort(elapsed);
        return elapsed;
    }

    private static double percentile(long[] elapsed, double fraction) {
        return elapsed[(int) Math.ceil(elapsed.length * fraction) - 1] / 1_000_000.0;
    }

    private static long[] measureSnapshot(DysonStorageCellInventory inventory,
                                          Map<ResourceLocation, BigNumber> entries) {
        long[] elapsed = new long[20];
        BigNumber amount = BigNumber.valueOf(1L);
        int accepted = 0;
        for (int iteration = -5; iteration < elapsed.length; iteration++) {
            long started = System.nanoTime();
            var snapshot = inventory.readSnapshot();
            for (ResourceLocation id : entries.keySet()) {
                if (snapshot.canExtract(id, amount)) accepted++;
            }
            assertEquals(entries.size(), inventory.exactEntries().size());
            if (iteration >= 0) elapsed[iteration] = System.nanoTime() - started;
        }
        assertEquals(25 * entries.size(), accepted);
        Arrays.sort(elapsed);
        return elapsed;
    }
}
