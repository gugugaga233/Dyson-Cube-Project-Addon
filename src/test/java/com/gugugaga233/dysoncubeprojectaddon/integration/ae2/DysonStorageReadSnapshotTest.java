package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.BigNumber;

class DysonStorageReadSnapshotTest {
    private static final ResourceLocation INPUT = ResourceLocation.parse("test:input");
    private static final ResourceLocation OUTPUT = ResourceLocation.parse("test:output");

    @Test
    void allFourModesExposeImmutableReadBalancesWithoutMutatingTheCell() {
        for (var kind : DysonStorageCellInventory.Kind.values()) {
            for (boolean bulk : new boolean[] {false, true}) {
                Fixture fixture = fixture(kind, bulk);
                var snapshot = fixture.inventory().readSnapshot();
                CompoundTag before = fixture.contents().copy();
                BigNumber requested = BigNumber.valueOf(3);

                assertTrue(snapshot.canExtract(INPUT, requested));
                assertFalse(snapshot.canExtract(INPUT, BigNumber.valueOf(11)));
                assertFalse(snapshot.canExtract(OUTPUT, BigNumber.valueOf(1)));
                snapshot.entries().getFirst().amount().add(BigNumber.valueOf(100));
                assertThrows(UnsupportedOperationException.class, () -> snapshot.entries().clear());

                assertTrue(snapshot.belongsTo(fixture.inventory()));
                assertFalse(snapshot.belongsTo(DysonBatchTestSupport.cell()));
                assertEquals(0, BigNumber.valueOf(3).compareTo(requested));
                assertEquals(0, BigNumber.valueOf(10).compareTo(snapshot.entries().getFirst().amount()));
                assertEquals(0, BigNumber.valueOf(10).compareTo(fixture.inventory().getExactAmount(INPUT)));
                assertEquals(before, fixture.contents());
            }
        }
    }

    @Test
    void inPlaceEditsAtTheSameRevisionAreSeenByNewScansAndCannotAuthorizeAStaleCommit() {
        for (var kind : DysonStorageCellInventory.Kind.values()) {
            for (boolean bulk : new boolean[] {false, true}) {
                Fixture fixture = fixture(kind, bulk);
                var before = fixture.inventory().readSnapshot();
                long revision = fixture.contents().getLong("revision");
                DysonStorageCellInventory.saveEntries(fixture.contents(), Map.of(INPUT, BigNumber.valueOf(3)));

                assertEquals(revision, fixture.contents().getLong("revision"));
                assertTrue(before.canExtract(INPUT, BigNumber.valueOf(10)));
                assertFalse(fixture.inventory().readSnapshot().canExtract(INPUT, BigNumber.valueOf(4)));
                assertFalse(fixture.inventory().canApplySingleExactTransfer(INPUT, BigNumber.valueOf(4), true));
                assertFalse(fixture.inventory().tryApplyExactTransaction(UUID.randomUUID(),
                        Map.of(INPUT, BigNumber.valueOf(4)), Map.of(OUTPUT, BigNumber.valueOf(1))));
                assertEquals(0, BigNumber.valueOf(3).compareTo(fixture.inventory().getExactAmount(INPUT)));
                assertEquals(0, fixture.inventory().getExactAmount(OUTPUT).signum());
            }
        }
    }

    @Test
    void replacingAComponentAtTheSameRevisionInvalidatesLiveReadsNotCapturedValues() {
        Fixture fixture = fixture(DysonStorageCellInventory.Kind.ITEM, true);
        var original = fixture.inventory().readSnapshot();
        CompoundTag replacement = fixture.contents().copy();
        DysonStorageCellInventory.saveEntries(replacement, Map.of(INPUT, BigNumber.valueOf(2)));
        fixture.stack().set(DysonBatchTestSupport.CONTENTS, replacement);

        assertTrue(original.canExtract(INPUT, BigNumber.valueOf(10)));
        assertTrue(fixture.inventory().readSnapshot().canExtract(INPUT, BigNumber.valueOf(2)));
        assertFalse(fixture.inventory().canApplySingleExactTransfer(INPUT, BigNumber.valueOf(3), true));
        assertFalse(fixture.inventory().tryApplyExactTransaction(
                Map.of(INPUT, BigNumber.valueOf(3)), Map.of(OUTPUT, BigNumber.valueOf(1))));
        assertEquals(0, fixture.inventory().getExactAmount(OUTPUT).signum());
    }

    @Test
    void unreadableRowsStayOutOfNewReadViewsWithoutDiscardingTheirRawData() {
        for (var kind : DysonStorageCellInventory.Kind.values()) {
            for (boolean bulk : new boolean[] {false, true}) {
                Fixture fixture = fixture(kind, bulk);
                var original = fixture.inventory().readSnapshot();
                ListTag rows = fixture.contents().getList("entries", Tag.TAG_COMPOUND);
                rows.getCompound(0).putString("amount", "broken quantity");
                CompoundTag before = fixture.contents().copy();

                assertTrue(original.canExtract(INPUT, BigNumber.valueOf(1)));
                assertTrue(fixture.inventory().readSnapshot().entries().isEmpty());
                assertFalse(fixture.inventory().canApplySingleExactTransfer(INPUT, BigNumber.valueOf(1), true));
                assertFalse(fixture.inventory().tryApplyExactTransaction(
                        Map.of(INPUT, BigNumber.valueOf(1)), Map.of(OUTPUT, BigNumber.valueOf(1))));
                assertEquals(before, fixture.contents());
                assertEquals(0, fixture.inventory().getExactAmount(OUTPUT).signum());
            }
        }
    }

    @Test
    void summariesCannotReuseAnEarlierReadViewToDebitOrCreateOutput() {
        Fixture fixture = fixture(DysonStorageCellInventory.Kind.ITEM, true);
        var original = fixture.inventory().readSnapshot();
        fixture.contents().remove("entries");
        fixture.contents().putBoolean("networkSummary", true);
        fixture.contents().putInt("typeCount", 1);
        fixture.contents().putString("totalDisplay", "10");
        CompoundTag before = fixture.contents().copy();

        assertTrue(original.canExtract(INPUT, BigNumber.valueOf(10)));
        assertTrue(fixture.inventory().readSnapshot().entries().isEmpty());
        assertFalse(fixture.inventory().tryApplyExactTransaction(
                Map.of(INPUT, BigNumber.valueOf(1)), Map.of(OUTPUT, BigNumber.valueOf(1))));
        assertEquals(before, fixture.contents());
    }

    private static Fixture fixture(DysonStorageCellInventory.Kind kind, boolean bulk) {
        CompoundTag contents = new CompoundTag();
        Map<ResourceLocation, BigNumber> entries = new LinkedHashMap<>();
        entries.put(INPUT, BigNumber.valueOf(10));
        DysonStorageCellInventory.saveEntries(contents, entries);
        contents.putLong("revision", 7);
        ItemStack stack = new ItemStack(Items.STONE);
        stack.set(DysonBatchTestSupport.CONTENTS, contents);
        var inventory = new DysonStorageCellInventory(stack, null, kind, bulk, DysonBatchTestSupport.CONTENTS);
        return new Fixture(stack, contents, inventory);
    }

    private record Fixture(ItemStack stack, CompoundTag contents, DysonStorageCellInventory inventory) {
    }
}
