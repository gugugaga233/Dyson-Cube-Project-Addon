package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.api.stacks.KeyCounter;
import appeng.api.storage.cells.CellState;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeAll;
import sonar.fluxnetworks.api.energy.BigNumber;

class DysonCellPersistenceSafetyTest {
    private static final ResourceLocation IRON = ResourceLocation.parse("minecraft:iron_ingot");
    private static final ResourceLocation GOLD = ResourceLocation.parse("minecraft:gold_ingot");

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void unreadableRowsSurviveBatchWritesAndReloadWithoutReplacingTheirQuantity() {
        CompoundTag missing = row(GOLD);
        CompoundTag wrongType = row(GOLD);
        wrongType.putString("amount", "unreadable");
        CompoundTag malformed = row(GOLD);
        CompoundTag amount = new CompoundTag();
        amount.putInt("compactAbsoluteIntegerVersion", 1);
        amount.putInt("highestPosition", 0);
        amount.putByteArray("digits", new byte[0]);
        malformed.put("amount", amount);
        CompoundTag unknown = row(ResourceLocation.parse("other:unknown"));
        unknown.put("key", StringTag.valueOf("future-key-format"));
        for (CompoundTag opaque : List.of(missing, wrongType, malformed, unknown)) {
            ItemStack stack = stackWith(opaque);
            DysonStorageCellInventory cell = DysonBatchTestSupport.cell(stack);
            assertEquals(12L, cell.getExactAmount(IRON).quoteChunk(100));
            cell.beginBatch();
            assertTrue(cell.tryApplyExactTransaction(Map.of(IRON, BigNumber.valueOf(2)),
                    Map.of(ResourceLocation.parse("minecraft:diamond"), BigNumber.valueOf(3))));
            cell.endBatch();
            assertTrue(stack.get(DysonBatchTestSupport.CONTENTS).getList("entries", Tag.TAG_COMPOUND)
                    .contains(opaque));
            DysonStorageCellInventory reloaded = DysonBatchTestSupport.cell(stack);
            assertEquals(10L, reloaded.getExactAmount(IRON).quoteChunk(100));
            assertEquals(3L, reloaded.getExactAmount(ResourceLocation.parse("minecraft:diamond")).quoteChunk(100));
            assertTrue(stack.get(DysonBatchTestSupport.CONTENTS).getList("entries", Tag.TAG_COMPOUND)
                    .contains(opaque));
            if (opaque == missing || opaque == wrongType || opaque == malformed) {
                assertTrue(reloaded.insertExact(GOLD, BigNumber.valueOf(1), false).isZero());
            }
        }
    }

    @Test
    void corruptRootAndMissingAuthoritativeEntriesNeverBecomeWritableEmptyStorage() {
        CompoundTag wrongList = new CompoundTag();
        wrongList.putString("entries", "not-a-list");
        CompoundTag wrongElements = new CompoundTag();
        ListTag strings = new ListTag();
        strings.add(StringTag.valueOf("not-an-entry"));
        wrongElements.put("entries", strings);
        CompoundTag missing = new CompoundTag();
        missing.putInt("typeCount", 2);
        for (CompoundTag root : List.of(wrongList, wrongElements, missing)) {
            for (DysonStorageCellInventory.Kind kind : DysonStorageCellInventory.Kind.values()) {
                for (boolean bulk : new boolean[] {false, true}) {
                    ItemStack stack = new ItemStack(Items.STONE);
                    stack.set(DysonBatchTestSupport.CONTENTS, root.copy());
                    DysonStorageCellInventory cell = assertDoesNotThrow(() -> new DysonStorageCellInventory(
                            stack, null, kind, bulk, DysonBatchTestSupport.CONTENTS));
                    assertTrue(cell.isQuarantined());
                    assertFalse(cell.isNetworkSummary());
                    assertEquals(CellState.TYPES_FULL, cell.getStatus());
                    assertEquals("?", cell.getTotalDisplay());
                    KeyCounter available = new KeyCounter();
                    assertDoesNotThrow(() -> cell.getAvailableStacks(available));
                    assertTrue(available.isEmpty());
                    assertTrue(cell.exactEntries().isEmpty());
                    assertTrue(cell.insertExact(IRON, BigNumber.valueOf(1), false).isZero());
                    assertTrue(cell.extractExact(IRON, BigNumber.valueOf(1), false).isZero());
                    assertFalse(cell.replaceExactAmounts(Map.of(IRON, BigNumber.valueOf(1))));
                    assertFalse(cell.tryApplyExactTransaction(Map.of(), Map.of(IRON, BigNumber.valueOf(1))));
                    assertDoesNotThrow(cell::batchIdentity);
                    assertDoesNotThrow(cell::persist);
                    assertDoesNotThrow(() -> cell.retainAppliedTransactions(java.util.Set.of()));
                    DysonBulkStorageCellInventory adapter = assertDoesNotThrow(() ->
                            new DysonBulkStorageCellInventory(stack, kind, DysonBatchTestSupport.CONTENTS));
                    assertTrue(adapter.isQuarantined());
                    assertTrue(adapter.insertExact(IRON, BigNumber.valueOf(1), false).isZero());
                    assertEquals(root, stack.get(DysonBatchTestSupport.CONTENTS));
                }
            }
        }
    }

    @Test
    void truncatedRowsCannotPassTheSavedTypeCountCheck() {
        CompoundTag contents = new CompoundTag();
        DysonStorageCellInventory.saveEntries(contents, Map.of(IRON, BigNumber.valueOf(1)));
        contents.putInt("typeCount", 2);
        ItemStack stack = new ItemStack(Items.STONE);
        stack.set(DysonBatchTestSupport.CONTENTS, contents);
        DysonStorageCellInventory cell = assertDoesNotThrow(() -> DysonBatchTestSupport.cell(stack));
        assertTrue(cell.isQuarantined());
        assertDoesNotThrow(cell::persist);
        assertEquals(contents, stack.get(DysonBatchTestSupport.CONTENTS));
        assertEquals(1, contents.getList("entries", Tag.TAG_COMPOUND).size());
    }

    @Test
    void unreadableRebindQuarantinesIncomingWithoutWritingEitherStackAndCanReturnToOriginal() {
        ItemStack original = stackWith(row(GOLD));
        DysonStorageCellInventory cell = DysonBatchTestSupport.cell(original);
        ItemStack incoming = new ItemStack(Items.CHEST);
        CompoundTag damaged = new CompoundTag();
        damaged.putString("entries", "damaged");
        incoming.set(DysonBatchTestSupport.CONTENTS, damaged);
        assertDoesNotThrow(() -> cell.rebindStack(incoming, true));
        assertTrue(cell.isQuarantined());
        assertTrue(cell.insertExact(IRON, BigNumber.valueOf(1), false).isZero());
        assertDoesNotThrow(cell::persist);
        assertEquals(12L, DysonBatchTestSupport.cell(original).getExactAmount(IRON).quoteChunk(100));
        assertDoesNotThrow(() -> cell.rebindStack(original, true));
        assertFalse(cell.isQuarantined());
        assertEquals(1L, cell.insertExact(IRON, BigNumber.valueOf(1), false).quoteChunk(10));
        assertEquals(13L, DysonBatchTestSupport.cell(original).getExactAmount(IRON).quoteChunk(100));
        assertEquals(damaged, incoming.get(DysonBatchTestSupport.CONTENTS));
    }

    @Test
    void staleReadFailureCannotOverwriteChangedComponent() {
        ItemStack stack = stackWith(row(GOLD));
        DysonStorageCellInventory cell = DysonBatchTestSupport.cell(stack);
        CompoundTag damaged = new CompoundTag();
        damaged.putLong("revision", 2);
        damaged.putString("entries", "damaged");
        stack.set(DysonBatchTestSupport.CONTENTS, damaged);
        assertDoesNotThrow(cell::persist);
        assertTrue(cell.isQuarantined());
        assertTrue(cell.getExactAmount(IRON).isZero());
        assertEquals(damaged, stack.get(DysonBatchTestSupport.CONTENTS));
    }

    @Test
    void rebindDuringBatchDoesNotMovePendingDeltasToAnotherCell() {
        ItemStack original = new ItemStack(Items.STONE);
        DysonStorageCellInventory cell = DysonBatchTestSupport.cell(original);
        cell.beginBatch();
        cell.insertExact(IRON, BigNumber.valueOf(5), false);
        ItemStack incoming = new ItemStack(Items.CHEST);
        assertThrows(IllegalStateException.class, () -> cell.rebindStack(incoming, true));
        cell.endBatch();
        assertEquals(5L, DysonBatchTestSupport.cell(original).getExactAmount(IRON).quoteChunk(10));
        assertFalse(incoming.has(DysonBatchTestSupport.CONTENTS));
    }

    @Test
    void staleBatchDebitIsAppliedOnceWhenAnotherViewUpdatesTheSameCell() {
        ItemStack stack = new ItemStack(Items.STONE);
        DysonStorageCellInventory staleView = DysonBatchTestSupport.cell(stack);
        staleView.insertExact(IRON, BigNumber.valueOf(20), false);

        staleView.beginBatch();
        assertEquals(5L, staleView.extractExact(IRON, BigNumber.valueOf(5), false).quoteChunk(10));

        DysonStorageCellInventory currentView = DysonBatchTestSupport.cell(stack);
        assertEquals(7L, currentView.insertExact(GOLD, BigNumber.valueOf(7), false).quoteChunk(10));
        staleView.endBatch();

        DysonStorageCellInventory reloaded = DysonBatchTestSupport.cell(stack);
        assertEquals(15L, reloaded.getExactAmount(IRON).quoteChunk(20));
        assertEquals(7L, reloaded.getExactAmount(GOLD).quoteChunk(10));
    }

    @Test
    void clientSummaryCannotBePromotedToAnAuthoritativeEmptyLedger() {
        ItemStack stack = new ItemStack(Items.STONE);
        CompoundTag summary = new CompoundTag();
        summary.putBoolean("networkSummary", true);
        summary.putInt("typeCount", 300);
        summary.putString("totalDisplay", "1E100");
        stack.set(DysonBatchTestSupport.CONTENTS, summary);
        DysonStorageCellInventory cell = DysonBatchTestSupport.cell(stack);
        assertEquals(300, cell.getStoredTypeCount());
        assertTrue(cell.isNetworkSummary());
        assertFalse(cell.isQuarantined());
        assertEquals("1E100", cell.getTotalDisplay());
        assertTrue(cell.insertExact(IRON, BigNumber.valueOf(1), false).isZero());
        assertFalse(cell.tryApplyExactTransaction(Map.of(), Map.of(IRON, BigNumber.valueOf(1))));
        assertDoesNotThrow(cell::persist);
        assertDoesNotThrow(cell::batchIdentity);
        Map<ResourceLocation, BigNumber> target = new java.util.LinkedHashMap<>();
        assertThrows(IllegalStateException.class, () -> DysonStorageCellInventory.loadEntries(summary, target));
        assertTrue(target.isEmpty());
        assertEquals(summary, stack.get(DysonBatchTestSupport.CONTENTS));
    }

    @Test
    void summaryReplacingAFullComponentCannotBeOverwrittenByReceiptMaintenance() {
        ItemStack stack = stackWith(row(GOLD));
        DysonStorageCellInventory cell = DysonBatchTestSupport.cell(stack);
        CompoundTag summary = new CompoundTag();
        summary.putBoolean("networkSummary", true);
        summary.putInt("typeCount", 2);
        summary.putString("totalDisplay", "12");
        stack.set(DysonBatchTestSupport.CONTENTS, summary);
        cell.retainAppliedTransactions(java.util.Set.of(java.util.UUID.randomUUID()));
        assertEquals(summary, stack.get(DysonBatchTestSupport.CONTENTS));
        assertDoesNotThrow(cell::persist);
        assertTrue(cell.isNetworkSummary());
        assertFalse(cell.isQuarantined());
        assertTrue(cell.exactEntries().isEmpty());
        assertEquals(2, cell.getStoredTypeCount());
    }

    @Test
    void removingPreviouslyLoadedComponentCannotSilentlyCreateAnEmptyLedger() {
        ItemStack stack = stackWith(row(GOLD));
        DysonStorageCellInventory cell = DysonBatchTestSupport.cell(stack);
        stack.remove(DysonBatchTestSupport.CONTENTS);
        assertDoesNotThrow(cell::persist);
        assertTrue(cell.isQuarantined());
        assertFalse(stack.has(DysonBatchTestSupport.CONTENTS));
    }

    @Test
    void replacingLoadedContentsWithAnUnmarkedEmptyCompoundCannotEraseTheLedger() {
        for (CompoundTag replacement : List.of(new CompoundTag(), kindOnly())) {
            ItemStack stack = stackWith(row(GOLD));
            DysonStorageCellInventory cell = DysonBatchTestSupport.cell(stack);
            stack.set(DysonBatchTestSupport.CONTENTS, replacement);
            assertDoesNotThrow(() -> cell.rebindStack(stack, true));
            assertDoesNotThrow(cell::persist);
            assertTrue(cell.isQuarantined());
            assertEquals(replacement, stack.get(DysonBatchTestSupport.CONTENTS));
        }
    }

    @Test
    void ambiguousDuplicateIdIsRetainedButNotExposedAsAnAvailablePartialBalance() {
        ItemStack stack = stackWith(row(IRON));
        DysonStorageCellInventory cell = DysonBatchTestSupport.cell(stack);
        assertTrue(cell.getExactAmount(IRON).isZero());
        assertTrue(cell.exactEntries().isEmpty());
        KeyCounter available = new KeyCounter();
        cell.getAvailableStacks(available);
        assertTrue(available.isEmpty());
        assertTrue(cell.insertExact(IRON, BigNumber.valueOf(1), false).isZero());
        cell.insertExact(GOLD, BigNumber.valueOf(1), false);
        ListTag rows = stack.get(DysonBatchTestSupport.CONTENTS).getList("entries", Tag.TAG_COMPOUND);
        assertEquals(3, rows.size());
        assertTrue(rows.contains(row(IRON)));
        assertTrue(DysonBatchTestSupport.cell(stack).getExactAmount(IRON).isZero());
    }

    @Test
    void pendingBatchCannotOverwriteCorruptionAndCanResumeOnlyAfterAuthoritativeContentsReturn() {
        ItemStack stack = new ItemStack(Items.STONE);
        DysonStorageCellInventory cell = DysonBatchTestSupport.cell(stack);
        cell.persist();
        CompoundTag authoritative = stack.get(DysonBatchTestSupport.CONTENTS).copy();
        cell.beginBatch();
        assertEquals(5L, cell.insertExact(IRON, BigNumber.valueOf(5), false).quoteChunk(10));
        CompoundTag damaged = new CompoundTag();
        damaged.putString("entries", "damaged");
        stack.set(DysonBatchTestSupport.CONTENTS, damaged);
        assertDoesNotThrow(cell::endBatch);
        assertTrue(cell.isQuarantined());
        assertEquals(damaged, stack.get(DysonBatchTestSupport.CONTENTS));
        ItemStack incoming = new ItemStack(Items.CHEST);
        assertDoesNotThrow(() -> cell.rebindStack(incoming, true));
        assertTrue(cell.isQuarantined());
        assertFalse(incoming.has(DysonBatchTestSupport.CONTENTS));
        stack.set(DysonBatchTestSupport.CONTENTS, authoritative);
        assertDoesNotThrow(cell::persist);
        assertFalse(cell.isQuarantined());
        assertEquals(5L, cell.getExactAmount(IRON).quoteChunk(10));
        assertEquals(5L, DysonBatchTestSupport.cell(stack).getExactAmount(IRON).quoteChunk(10));
        assertFalse(incoming.has(DysonBatchTestSupport.CONTENTS));
    }

    @Test
    void summaryRebindNeverRewritesEitherStackForAnyCellModeOrContentsChangedHint() {
        for (DysonStorageCellInventory.Kind kind : DysonStorageCellInventory.Kind.values()) {
            for (boolean bulk : new boolean[] {false, true}) {
                for (boolean contentsChanged : new boolean[] {false, true}) {
                    ResourceLocation id = kind == DysonStorageCellInventory.Kind.ITEM
                            ? IRON : ResourceLocation.parse("minecraft:water");
                    ItemStack original = new ItemStack(Items.STONE);
                    DysonStorageCellInventory cell = new DysonStorageCellInventory(
                            original, null, kind, bulk, DysonBatchTestSupport.CONTENTS);
                    cell.insertExact(id, BigNumber.valueOf(12), false);
                    CompoundTag authoritative = original.get(DysonBatchTestSupport.CONTENTS).copy();
                    ItemStack incoming = new ItemStack(Items.CHEST);
                    CompoundTag summary = new CompoundTag();
                    summary.putBoolean("networkSummary", true);
                    summary.putInt("typeCount", 300);
                    summary.putString("totalDisplay", "1E100");
                    incoming.set(DysonBatchTestSupport.CONTENTS, summary.copy());
                    assertDoesNotThrow(() -> cell.rebindStack(incoming, contentsChanged));
                    assertTrue(cell.isNetworkSummary());
                    assertFalse(cell.isQuarantined());
                    assertEquals(300, cell.getStoredTypeCount());
                    cell.beginBatch();
                    assertTrue(cell.insertExact(id, BigNumber.valueOf(1), false).isZero());
                    cell.endBatch();
                    assertDoesNotThrow(cell::persist);
                    cell.batchIdentity();
                    cell.retainAppliedTransactions(java.util.Set.of(java.util.UUID.randomUUID()));
                    assertEquals(summary, incoming.get(DysonBatchTestSupport.CONTENTS));
                    assertEquals(authoritative, original.get(DysonBatchTestSupport.CONTENTS));
                }
            }
        }
    }

    @Test
    void summaryAppearingDuringAnAcceptedBatchRemainsUnchangedAndCannotBeTransferred() {
        ItemStack stack = new ItemStack(Items.STONE);
        DysonStorageCellInventory cell = DysonBatchTestSupport.cell(stack);
        cell.insertExact(IRON, BigNumber.valueOf(12), false);
        cell.beginBatch();
        cell.insertExact(IRON, BigNumber.valueOf(5), false);
        CompoundTag summary = new CompoundTag();
        summary.putBoolean("networkSummary", true);
        summary.putInt("typeCount", 1);
        summary.putString("totalDisplay", "17");
        stack.set(DysonBatchTestSupport.CONTENTS, summary.copy());
        assertDoesNotThrow(cell::endBatch);
        assertTrue(cell.isQuarantined());
        assertTrue(cell.isNetworkSummary());
        assertTrue(cell.exactEntries().isEmpty());
        assertTrue(cell.extractExactForDysonTransfer(IRON, BigNumber.valueOf(1), false).isZero());
        assertDoesNotThrow(cell::persist);
        assertEquals(summary, stack.get(DysonBatchTestSupport.CONTENTS));
    }

    private static CompoundTag kindOnly() {
        CompoundTag contents = new CompoundTag();
        contents.putString("kind", "item");
        return contents;
    }

    private static CompoundTag row(ResourceLocation id) {
        CompoundTag row = new CompoundTag();
        row.putString("id", id.toString());
        return row;
    }

    private static ItemStack stackWith(CompoundTag opaque) {
        CompoundTag root = new CompoundTag();
        DysonStorageCellInventory.saveEntries(root, Map.of(IRON, BigNumber.valueOf(12)));
        root.getList("entries", Tag.TAG_COMPOUND).add(opaque.copy());
        ItemStack stack = new ItemStack(Items.STONE);
        stack.set(DysonBatchTestSupport.CONTENTS, root);
        return stack;
    }
}
