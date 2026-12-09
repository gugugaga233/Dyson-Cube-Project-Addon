package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonBatchTestSupport.CONTENTS;
import static com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonBatchTestSupport.SOURCE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.api.config.Actionable;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.api.storage.MEStorage;
import appeng.me.storage.DriveWatcher;
import appeng.me.storage.NetworkStorage;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import sonar.fluxnetworks.api.energy.BigNumber;

class DysonStorageCellInventoryPrecisionTest {
    @ParameterizedTest
    @ValueSource(strings = {"59", "60", "61", "100000000000"})
    void ordinaryTransfersDeliverWholeAmountsAcrossThePrecisionBoundary(String exponent) {
        BigNumber huge = BigNumber.scientific("1", exponent);
        for (DysonStorageCellInventory.Kind kind : DysonStorageCellInventory.Kind.values()) {
            AEKey key = largeKey(kind);
            for (boolean bulk : new boolean[] {false, true}) {
                for (long amount : new long[] {1L, 64L}) {
                    boolean absorbed = exponent.equals("100000000000")
                            || exponent.equals("61") && amount == 1L;
                    for (boolean debit : new boolean[] {false, true}) {
                        Fixture fixture = new Fixture(kind, bulk, Map.of(key.getId(), huge));
                        BigNumber expected = debit
                                ? huge.deepCopy().subtract(BigNumber.valueOf(amount))
                                : huge.deepCopy().add(BigNumber.valueOf(amount));
                        assertEquals(absorbed ? 0 : debit ? -1 : 1, expected.compareTo(huge));
                        assertAvailable(fixture, key, MiningPortMEStorage.OPERATIONAL_WINDOW);

                        Fixture reloaded = transfer(fixture, key, amount, debit, amount, expected);

                        assertEquals(1, reloaded.cell.getStoredTypeCount());
                        assertTrue(reloaded.cell.getTotalAmount()
                                .compareTo(BigNumber.valueOf(Long.MAX_VALUE)) > 0);
                    }
                }
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"59", "60", "61", "100000000000"})
    void aHugeUnrelatedTypeDoesNotLimitNewOrExistingSmallBalances(String exponent) {
        BigNumber huge = BigNumber.scientific("1", exponent);
        for (DysonStorageCellInventory.Kind kind : DysonStorageCellInventory.Kind.values()) {
            AEKey large = largeKey(kind);
            AEKey small = smallKey(kind);
            for (boolean bulk : new boolean[] {false, true}) {
                for (long amount : new long[] {1L, 64L}) {
                    for (long initial : new long[] {0L, 5L}) {
                        Map<ResourceLocation, BigNumber> entries = new LinkedHashMap<>();
                        entries.put(large.getId(), huge);
                        if (initial > 0L) entries.put(small.getId(), BigNumber.valueOf(initial));
                        Fixture fixture = new Fixture(kind, bulk, entries);
                        assertAvailable(fixture, large, MiningPortMEStorage.OPERATIONAL_WINDOW);
                        assertAvailable(fixture, small, initial);

                        Fixture credited = transfer(fixture, small, amount, false, amount,
                                BigNumber.valueOf(initial + amount));
                        assertBalance(credited.cell, large, huge);
                        Fixture debited = transfer(credited, small, amount, true, amount,
                                BigNumber.valueOf(initial));

                        assertBalance(debited.cell, large, huge);
                        assertEquals(initial == 0L ? 1 : 2, debited.cell.getStoredTypeCount());
                        assertAvailable(debited, large, MiningPortMEStorage.OPERATIONAL_WINDOW);
                    }
                }
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"59", "60", "61", "100000000000"})
    void aHugeTotalCannotCoverARealShortageOfAnotherType(String exponent) {
        BigNumber huge = BigNumber.scientific("1", exponent);
        for (DysonStorageCellInventory.Kind kind : DysonStorageCellInventory.Kind.values()) {
            AEKey large = largeKey(kind);
            AEKey small = smallKey(kind);
            for (boolean bulk : new boolean[] {false, true}) {
                Fixture fixture = new Fixture(kind, bulk, Map.of(
                        large.getId(), huge, small.getId(), BigNumber.valueOf(5L)));
                CompoundTag before = fixture.contents().copy();
                assertFalse(fixture.cell.canApplySingleExactTransfer(
                        small.getId(), BigNumber.valueOf(64L), true));
                assertFalse(fixture.cell.tryApplyExactTransaction(
                        Map.of(small.getId(), BigNumber.valueOf(64L)), Map.of()));
                assertEquals(before, fixture.contents());
                assertBalance(fixture.cell, small, BigNumber.valueOf(5L));

                Fixture emptied = transfer(fixture, small, 64L, true, 5L, BigNumber.valueOf(0L));
                CompoundTag after = emptied.contents().copy();
                for (long amount : new long[] {1L, 64L}) {
                    for (Actionable mode : Actionable.values()) {
                        assertEquals(0L, emptied.network.extract(small, amount, mode, SOURCE));
                        assertEquals(after, emptied.contents());
                    }
                }
                assertBalance(emptied.cell, large, huge);
                assertEquals(1, emptied.cell.getStoredTypeCount());
                assertAvailable(emptied, small, 0L);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"61", "100000000000"})
    void aelisAvailabilityKeepsItsWindowAndCannotCommitAnAbsorbedDebit(String exponent) {
        BigNumber huge = BigNumber.scientific("1", exponent);
        for (DysonStorageCellInventory.Kind kind : DysonStorageCellInventory.Kind.values()) {
            AEKey key = largeKey(kind);
            for (boolean bulk : new boolean[] {false, true}) {
                Fixture fixture = new Fixture(kind, bulk, Map.of(key.getId(), huge));
                CompoundTag before = fixture.contents().copy();

                assertEquals(Long.MAX_VALUE,
                        fixture.network.extract(key, Long.MAX_VALUE, Actionable.SIMULATE, SOURCE));
                assertEquals(MiningPortMEStorage.OPERATIONAL_WINDOW,
                        DysonAelisReservationCompat.availability(() -> fixture.network.extract(
                                key, Long.MAX_VALUE, Actionable.SIMULATE, SOURCE)));
                assertEquals(0L, DysonAelisReservationCompat.availability(() ->
                        fixture.network.extract(key, 1L, Actionable.MODULATE, SOURCE)));
                assertEquals(0, fixture.cell.extractExact(
                        key.getId(), BigNumber.valueOf(1L), false).signum());
                assertEquals(before, fixture.contents());
                assertFalse(DysonAelisReservationCompat.active());

                Fixture submitted = DysonAelisReservationCompat.submission(() ->
                        transfer(fixture, key, 1L, true, 1L, huge));

                assertFalse(DysonAelisReservationCompat.active());
                assertEquals(0L, DysonAelisReservationCompat.availability(() ->
                        submitted.network.extract(key, 1L, Actionable.MODULATE, SOURCE)));
                assertBalance(transfer(submitted, key, 1L, true, 1L, huge).cell, key, huge);
            }
        }
    }

    @Test
    void ordinaryFiniteExtractionDoesNotConsumeAnUnreturnedFraction() {
        BigNumber huge = BigNumber.scientific("1", "100000000000");
        for (DysonStorageCellInventory.Kind kind : DysonStorageCellInventory.Kind.values()) {
            AEKey large = largeKey(kind);
            AEKey small = smallKey(kind);
            for (boolean bulk : new boolean[] {false, true}) {
                Fixture fixture = new Fixture(kind, bulk, Map.of(
                        large.getId(), huge, small.getId(), new BigNumber("1.5")));

                Fixture reloaded = transfer(fixture, small, 64L, true, 1L, new BigNumber("0.5"));

                CompoundTag before = reloaded.contents().copy();
                assertEquals(0L, reloaded.network.extract(small, 1L, Actionable.SIMULATE, SOURCE));
                assertEquals(0L, reloaded.network.extract(small, 1L, Actionable.MODULATE, SOURCE));
                assertEquals(before, reloaded.contents());
                assertBalance(reloaded.cell, small, new BigNumber("0.5"));
                assertBalance(reloaded.cell, large, huge);
            }
        }
    }

    @Test
    void cachedAvailabilityAndExtractionRefreshAfterAnotherCellViewWrites() {
        BigNumber huge = BigNumber.scientific("1", "100000000000");
        for (DysonStorageCellInventory.Kind kind : DysonStorageCellInventory.Kind.values()) {
            AEKey large = largeKey(kind);
            AEKey small = smallKey(kind);
            for (boolean bulk : new boolean[] {false, true}) {
                Fixture writer = new Fixture(kind, bulk, Map.of(
                        large.getId(), huge, small.getId(), BigNumber.valueOf(5L)));
                Fixture stale = new Fixture(kind, bulk, writer.stack);
                assertAvailable(stale, small, 5L);

                transfer(writer, small, 64L, false, 64L, BigNumber.valueOf(69L));

                assertAvailable(stale, small, 69L);
                Fixture debited = transfer(stale, small, 64L, true, 64L, BigNumber.valueOf(5L));
                assertBalance(debited.cell, large, huge);
                assertAvailable(writer, small, 5L);
            }
        }
    }

    @Test
    void anAbsorbedBatchDebitPreservesAnotherViewsSmallCreditOnPersist() {
        BigNumber huge = BigNumber.scientific("1", "100000000000");
        for (DysonStorageCellInventory.Kind kind : DysonStorageCellInventory.Kind.values()) {
            AEKey large = largeKey(kind);
            AEKey small = smallKey(kind);
            for (boolean bulk : new boolean[] {false, true}) {
                Fixture batching = new Fixture(kind, bulk, Map.of(
                        large.getId(), huge, small.getId(), BigNumber.valueOf(5L)));
                Fixture writer = new Fixture(kind, bulk, batching.stack);
                CompoundTag before = batching.contents().copy();
                batching.cell.beginBatch();
                try {
                    assertEquals(64L, batching.network.extract(large, 64L, Actionable.MODULATE, SOURCE));
                    assertEquals(before, batching.contents());
                    transfer(writer, small, 1L, false, 1L, BigNumber.valueOf(6L));
                } finally {
                    batching.cell.endBatch();
                }

                Fixture reloaded = batching.reloaded();
                assertBalance(reloaded.cell, large, huge);
                assertBalance(reloaded.cell, small, BigNumber.valueOf(6L));
                assertAvailable(reloaded, small, 6L);
                assertTrue(reloaded.contents().getLong("revision") > before.getLong("revision"));
            }
        }
    }

    @Test
    void absorbedCreditsAndNewTypesWorkBeyondTheFormerCapacity() {
        BigNumber huge = BigNumber.scientific("1", "100000000000");
        for (DysonStorageCellInventory.Kind kind : DysonStorageCellInventory.Kind.values()) {
            AEKey existing = largeKey(kind);
            AEKey missing = smallKey(kind);
            for (boolean bulk : new boolean[] {false, true}) {
                Map<ResourceLocation, BigNumber> entries = new LinkedHashMap<>();
                entries.put(existing.getId(), huge);
                for (int index = 1; index < 300; index++) {
                    entries.put(ResourceLocation.parse("test:resource_" + index), BigNumber.valueOf(1L));
                }
                Fixture fixture = new Fixture(kind, bulk, entries);
                CompoundTag before = fixture.contents().copy();
                assertEquals(1L, fixture.cell.insert(missing, 1L, Actionable.SIMULATE, SOURCE));
                assertEquals(before, fixture.contents());
                assertEquals(1L, fixture.cell.insert(missing, 1L, Actionable.MODULATE, SOURCE));

                Fixture reloaded = transfer(fixture, existing, 1L, false, 1L, huge);

                assertEquals(301, reloaded.cell.getStoredTypeCount());
                assertBalance(reloaded.cell, missing, BigNumber.valueOf(1L));
            }
        }
    }

    private static Fixture transfer(Fixture fixture, AEKey key, long requested, boolean debit,
                                    long delivered, BigNumber expectedBalance) {
        CompoundTag before = fixture.contents().copy();
        BigNumber balanceBefore = balance(fixture.cell, key);
        BigNumber totalBefore = fixture.cell.getTotalAmount();
        long advertised = available(fixture.cell, key);
        assertEquals(delivered, debit
                ? fixture.network.extract(key, requested, Actionable.SIMULATE, SOURCE)
                : fixture.network.insert(key, requested, Actionable.SIMULATE, SOURCE));
        assertEquals(before, fixture.contents());
        assertBalance(fixture.cell, key, balanceBefore);
        assertEquals(0, totalBefore.compareTo(fixture.cell.getTotalAmount()));
        assertAvailable(fixture, key, advertised);

        assertEquals(delivered, debit
                ? fixture.network.extract(key, requested, Actionable.MODULATE, SOURCE)
                : fixture.network.insert(key, requested, Actionable.MODULATE, SOURCE));
        assertTrue(fixture.contents().getLong("revision") > before.getLong("revision"));
        assertBalance(fixture.cell, key, expectedBalance);
        long expectedVisible = expectedBalance.quoteChunk(MiningPortMEStorage.OPERATIONAL_WINDOW);
        assertAvailable(fixture, key, expectedVisible);
        Fixture reloaded = fixture.reloaded();
        assertBalance(reloaded.cell, key, expectedBalance);
        assertAvailable(reloaded, key, expectedVisible);
        assertEquals(fixture.cell.getStoredTypeCount(), reloaded.cell.getStoredTypeCount());
        assertEquals(0, fixture.cell.getTotalAmount().compareTo(reloaded.cell.getTotalAmount()));
        return reloaded;
    }

    private static void assertAvailable(Fixture fixture, AEKey key, long expected) {
        for (MEStorage view : new MEStorage[] {fixture.cell, fixture.mount, fixture.network}) {
            assertEquals(expected, available(view, key));
        }
    }

    private static long available(MEStorage storage, AEKey key) {
        KeyCounter counter = new KeyCounter();
        storage.getAvailableStacks(counter);
        return counter.get(key);
    }

    private static BigNumber balance(DysonStorageCellInventory cell, AEKey key) {
        return cell.exactEntries().stream().filter(entry -> entry.id().equals(key.getId()))
                .map(DysonStorageCellInventory.ExactEntry::amount)
                .findFirst().orElseGet(() -> BigNumber.valueOf(0L));
    }

    private static void assertBalance(DysonStorageCellInventory cell, AEKey key, BigNumber expected) {
        assertEquals(0, expected.compareTo(balance(cell, key)), key.getId().toString());
    }

    private static AEKey largeKey(DysonStorageCellInventory.Kind kind) {
        return kind == DysonStorageCellInventory.Kind.ITEM
                ? AEItemKey.of(Items.IRON_INGOT) : AEFluidKey.of(Fluids.WATER);
    }

    private static AEKey smallKey(DysonStorageCellInventory.Kind kind) {
        return kind == DysonStorageCellInventory.Kind.ITEM
                ? AEItemKey.of(Items.GOLD_INGOT) : AEFluidKey.of(Fluids.LAVA);
    }

    private static final class Fixture {
        private final ItemStack stack;
        private final DysonStorageCellInventory cell;
        private final DriveWatcher mount;
        private final NetworkStorage network = new NetworkStorage();

        private Fixture(DysonStorageCellInventory.Kind kind, boolean bulk,
                        Map<ResourceLocation, BigNumber> entries) {
            this(kind, bulk, stack(entries));
        }

        private Fixture(DysonStorageCellInventory.Kind kind, boolean bulk, ItemStack stack) {
            this.stack = stack;
            cell = new DysonStorageCellInventory(stack, null, kind, bulk, CONTENTS);
            mount = new DriveWatcher(cell, () -> {});
            network.mount(0, mount);
        }

        private static ItemStack stack(Map<ResourceLocation, BigNumber> entries) {
            CompoundTag contents = new CompoundTag();
            DysonStorageCellInventory.saveEntries(contents, entries);
            ItemStack stack = new ItemStack(Items.STONE);
            stack.set(CONTENTS, contents);
            return stack;
        }

        private CompoundTag contents() {
            return stack.get(CONTENTS);
        }

        private Fixture reloaded() {
            ItemStack restored = stack.copy();
            restored.set(CONTENTS, contents().copy());
            return new Fixture(cell.kind(), cell.isBulk(), restored);
        }
    }
}
