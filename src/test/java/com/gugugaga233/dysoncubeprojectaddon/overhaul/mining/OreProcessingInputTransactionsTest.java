package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingInputTransactions.Action;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingInputTransactions.State;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import sonar.fluxnetworks.api.energy.BigNumber;

class OreProcessingInputTransactionsTest {
    private static final ResourceLocation IRON = ResourceLocation.parse("minecraft:iron_ore");
    private static final ResourceLocation GOLD = ResourceLocation.parse("minecraft:gold_ore");

    @Test
    void debitRetryRefundAndTerminalTransitionsNeverApplyTwice() {
        var journal = new OreProcessingInputTransactions();
        var inventory = inventory(20);
        UUID transactionId = UUID.randomUUID();
        BigNumber amount = BigNumber.valueOf(7);
        assertTrue(journal.apply(inventory, transactionId, IRON, amount, Action.DEBIT));
        assertAmount(13, inventory.get(IRON));
        assertEquals(State.DEBITED, journal.get(transactionId).state());
        assertTrue(journal.apply(inventory, transactionId, IRON, amount, Action.DEBIT));
        assertAmount(13, inventory.get(IRON));
        inventory.get(IRON).add(BigNumber.valueOf(5));
        assertTrue(journal.apply(inventory, transactionId, IRON, amount, Action.REFUND));
        assertAmount(25, inventory.get(IRON));
        assertTrue(journal.apply(inventory, transactionId, IRON, amount, Action.REFUND));
        assertAmount(25, inventory.get(IRON));
        assertFalse(journal.apply(inventory, transactionId, IRON, amount, Action.DEBIT));
        assertFalse(journal.apply(inventory, transactionId, IRON, amount, Action.COMPLETE));
    }

    @Test
    void completedReceiptRemembersItsPayloadAndRejectsRefundOrDifferentWork() {
        var journal = new OreProcessingInputTransactions();
        var inventory = inventory(20);
        UUID transactionId = UUID.randomUUID();
        assertTrue(journal.apply(inventory, transactionId, IRON, BigNumber.valueOf(7), Action.DEBIT));
        assertTrue(journal.apply(inventory, transactionId, IRON, BigNumber.valueOf(7), Action.COMPLETE));
        assertTrue(journal.apply(inventory, transactionId, IRON, BigNumber.valueOf(7), Action.COMPLETE));
        assertTrue(journal.apply(inventory, transactionId, IRON, BigNumber.valueOf(7), Action.DEBIT));
        assertFalse(journal.apply(inventory, transactionId, IRON, BigNumber.valueOf(7), Action.REFUND));
        for (Action action : Action.values()) {
            assertFalse(journal.apply(inventory, transactionId, GOLD, BigNumber.valueOf(7), action));
            assertFalse(journal.apply(inventory, transactionId, IRON, BigNumber.valueOf(8), action));
        }
        assertAmount(13, inventory.get(IRON));
    }

    @ParameterizedTest
    @ValueSource(longs = {-1, 0, 21})
    void invalidOrMissingInputDoesNotCreateAnyReceipt(long amount) {
        var journal = new OreProcessingInputTransactions();
        var inventory = inventory(20);
        UUID transactionId = UUID.randomUUID();
        assertFalse(journal.apply(inventory, transactionId, IRON, BigNumber.valueOf(amount), Action.DEBIT));
        assertNull(journal.get(transactionId));
        assertAmount(20, inventory.get(IRON));
        assertFalse(journal.apply(inventory, transactionId, IRON, BigNumber.valueOf(1), Action.REFUND));
        assertFalse(journal.apply(inventory, transactionId, IRON, BigNumber.valueOf(1), Action.COMPLETE));
    }

    @Test
    void fractionalAndIncompleteRequestsDoNotMutateInventory() {
        var journal = new OreProcessingInputTransactions();
        var inventory = inventory(20);
        UUID transactionId = UUID.randomUUID();
        assertFalse(journal.apply(inventory, transactionId, IRON, new BigNumber(1.5), Action.DEBIT));
        assertFalse(journal.apply(inventory, null, IRON, BigNumber.valueOf(1), Action.DEBIT));
        assertFalse(journal.apply(inventory, transactionId, null, BigNumber.valueOf(1), Action.DEBIT));
        assertFalse(journal.apply(inventory, transactionId, IRON, null, Action.DEBIT));
        assertFalse(journal.apply(inventory, transactionId, IRON, BigNumber.valueOf(1), null));
        assertFalse(journal.apply(inventory, transactionId, ResourceLocation.parse("minecraft:"),
                BigNumber.valueOf(1), Action.DEBIT));
        assertAmount(20, inventory.get(IRON));
    }

    @Test
    void persistedReceiptHandlesHugeAndAbsorbedDebitsWithoutFiniteNarrowing() throws Exception {
        for (BigNumber amount : new BigNumber[]{BigNumber.valueOf(1), BigNumber.scientific("1", "100000000000")}) {
            var journal = new OreProcessingInputTransactions();
            Map<ResourceLocation, BigNumber> inventory = new LinkedHashMap<>();
            BigNumber initial = BigNumber.scientific("3", "100000000000");
            inventory.put(IRON, initial);
            UUID transactionId = UUID.randomUUID();
            assertTrue(journal.apply(inventory, transactionId, IRON, amount, Action.DEBIT));
            BigNumber debited = inventory.get(IRON).deepCopy();
            var bytes = new ByteArrayOutputStream();
            NbtIo.write(journal.save(), new DataOutputStream(bytes));
            var restored = OreProcessingInputTransactions.load(NbtIo.read(
                    new DataInputStream(new ByteArrayInputStream(bytes.toByteArray()))));
            assertEquals(journal.get(transactionId), restored.get(transactionId));
            assertTrue(restored.apply(inventory, transactionId, IRON, amount, Action.DEBIT));
            assertEquals(0, debited.compareTo(inventory.get(IRON)));
            assertTrue(restored.apply(inventory, transactionId, IRON, amount, Action.REFUND));
            assertEquals(0, initial.compareTo(inventory.get(IRON)));
        }
    }

    @Test
    void anOutstandingDebitSurvivesMoreThanTheFinishedHistoryLimit() {
        var journal = new OreProcessingInputTransactions();
        var inventory = inventory(10_000);
        UUID pendingId = UUID.randomUUID();
        assertTrue(journal.apply(inventory, pendingId, IRON, BigNumber.valueOf(1), Action.DEBIT));
        for (int index = 0; index <= OreProcessingInputTransactions.MAX_FINISHED; index++) {
            UUID transactionId = UUID.randomUUID();
            assertTrue(journal.apply(inventory, transactionId, IRON, BigNumber.valueOf(1), Action.DEBIT));
            assertTrue(journal.apply(inventory, transactionId, IRON, BigNumber.valueOf(1), Action.COMPLETE));
        }
        var restored = OreProcessingInputTransactions.load(journal.save());
        assertNotNull(restored.get(pendingId));
        assertEquals(State.DEBITED, restored.get(pendingId).state());
        assertTrue(restored.apply(inventory, pendingId, IRON, BigNumber.valueOf(1), Action.DEBIT));
        assertAmount(10_000 - OreProcessingInputTransactions.MAX_FINISHED - 2, inventory.get(IRON));
    }

    @ParameterizedTest
    @EnumSource(value = Action.class, names = {"REFUND", "COMPLETE"})
    void theMostRecentlySettledPendingReceiptCannotBeTrimmedBeforeReload(Action settlement) {
        var journal = new OreProcessingInputTransactions();
        var inventory = inventory(10_000);
        UUID pendingId = UUID.randomUUID();
        assertTrue(journal.apply(inventory, pendingId, IRON, BigNumber.valueOf(1), Action.DEBIT));
        for (int index = 0; index < OreProcessingInputTransactions.MAX_FINISHED; index++) {
            UUID transactionId = UUID.randomUUID();
            assertTrue(journal.apply(inventory, transactionId, IRON, BigNumber.valueOf(1), Action.DEBIT));
            assertTrue(journal.apply(inventory, transactionId, IRON, BigNumber.valueOf(1), Action.COMPLETE));
        }
        assertTrue(journal.apply(inventory, pendingId, IRON, BigNumber.valueOf(1), settlement));
        State terminalState = settlement == Action.REFUND ? State.REFUNDED : State.COMPLETED;
        assertEquals(terminalState, journal.get(pendingId).state());
        var restored = OreProcessingInputTransactions.load(journal.save());
        assertTrue(restored.apply(inventory, pendingId, IRON, BigNumber.valueOf(1), settlement));
        assertFalse(restored.apply(inventory, pendingId, GOLD, BigNumber.valueOf(1), settlement));
        assertEquals(terminalState, restored.get(pendingId).state());
        assertAmount(settlement == Action.REFUND ? 10_000 - OreProcessingInputTransactions.MAX_FINISHED
                : 10_000 - OreProcessingInputTransactions.MAX_FINISHED - 1, inventory.get(IRON));
    }

    @Test
    void pendingBudgetRejectsNewWorkWithoutDiscardingOldObligations() {
        var journal = new OreProcessingInputTransactions();
        var inventory = inventory(10_000);
        UUID first = null;
        for (int index = 0; index < OreProcessingInputTransactions.MAX_PENDING; index++) {
            UUID transactionId = UUID.randomUUID();
            if (first == null) first = transactionId;
            assertTrue(journal.apply(inventory, transactionId, IRON, BigNumber.valueOf(1), Action.DEBIT));
        }
        UUID excess = UUID.randomUUID();
        assertFalse(journal.apply(inventory, excess, IRON, BigNumber.valueOf(1), Action.DEBIT));
        assertNull(journal.get(excess));
        assertNotNull(OreProcessingInputTransactions.load(journal.save()).get(first));
        assertTrue(journal.apply(inventory, first, IRON, BigNumber.valueOf(1), Action.REFUND));
        assertTrue(journal.apply(inventory, excess, IRON, BigNumber.valueOf(1), Action.DEBIT));
    }

    @ParameterizedTest
    @ValueSource(strings = {"version", "state", "duplicate", "amount", "extra", "fraction", "input", "list", "zero_id"})
    void malformedReceiptDataIsRejectedRatherThanSilentlyLosingDebitHistory(String fault) {
        var journal = new OreProcessingInputTransactions();
        journal.apply(inventory(20), UUID.randomUUID(), IRON, BigNumber.valueOf(7), Action.DEBIT);
        CompoundTag saved = journal.save();
        var entries = saved.getList("receipts", Tag.TAG_COMPOUND);
        var entry = entries.getCompound(0);
        switch (fault) {
            case "version" -> saved.putInt("version", 2);
            case "state" -> entry.putString("state", "UNKNOWN");
            case "duplicate" -> entries.add(entry.copy());
            case "amount" -> entry.put("amount", new CompoundTag());
            case "extra" -> entry.getCompound("amount").putLong("unknown", 7);
            case "fraction" -> entry.put("amount", new BigNumber(1.5).toTag());
            case "input" -> entry.putString("input", "minecraft:");
            case "list" -> saved.put("receipts", StringTag.valueOf("not a list"));
            case "zero_id" -> entry.putUUID("id", new UUID(0L, 0L));
            default -> throw new AssertionError(fault);
        }
        assertThrows(RuntimeException.class, () -> OreProcessingInputTransactions.load(saved));
    }

    @Test
    void anExplicitlyEmptyJournalIsNotMistakenForLegacyDataWithoutReceipts() {
        assertThrows(RuntimeException.class, () -> OreProcessingInputTransactions.load(new CompoundTag()));
    }

    @ParameterizedTest
    @EnumSource(value = Action.class, names = {"REFUND", "COMPLETE"})
    void protectedSettlementSurvivesHistoryAndReloadUntilItsOwnerReleasesIt(Action settlement) throws Exception {
        var journal = new OreProcessingInputTransactions();
        var inventory = inventory(10_000);
        UUID id = UUID.randomUUID();
        UUID pendingId = UUID.randomUUID();
        assertTrue(journal.apply(inventory, pendingId, IRON, BigNumber.valueOf(1), Action.DEBIT));
        assertTrue(journal.apply(inventory, id, IRON, BigNumber.valueOf(1), Action.DEBIT));
        assertTrue(journal.protect(id));
        assertTrue(journal.apply(inventory, id, IRON, BigNumber.valueOf(1), settlement));
        for (int index = 0; index <= OreProcessingInputTransactions.MAX_FINISHED; index++) {
            UUID unrelated = UUID.randomUUID();
            assertTrue(journal.apply(inventory, unrelated, IRON, BigNumber.valueOf(1), Action.DEBIT));
            assertTrue(journal.apply(inventory, unrelated, IRON, BigNumber.valueOf(1), Action.COMPLETE));
        }
        var restored = OreProcessingInputTransactions.load(binary(journal.save()));
        assertEquals(State.DEBITED, restored.get(pendingId).state());
        assertEquals(journal.get(id), restored.get(id));
        BigNumber beforeRetry = inventory.get(IRON).deepCopy();
        assertTrue(restored.apply(inventory, id, IRON, BigNumber.valueOf(1), settlement));
        assertFalse(restored.apply(inventory, id, GOLD, BigNumber.valueOf(1), settlement));
        assertEquals(0, beforeRetry.compareTo(inventory.get(IRON)));
        assertEquals(OreProcessingInputTransactions.MAX_FINISHED + 2,
                restored.save().getList("receipts", Tag.TAG_COMPOUND).size());
        assertTrue(restored.release(id));
        assertTrue(restored.release(id));
        assertNull(restored.get(id));
        assertFalse(restored.save().contains("protected"));
        assertEquals(State.DEBITED, OreProcessingInputTransactions.load(binary(restored.save())).get(pendingId).state());
    }

    @Test
    void protectionWithoutAReceiptSurvivesBinaryReloadAndCanBeReleasedWithoutCreatingWork() throws Exception {
        var journal = new OreProcessingInputTransactions();
        CompoundTag legacy = journal.save();
        UUID id = UUID.randomUUID();
        assertTrue(journal.protect(id));
        assertTrue(journal.protect(id));
        var restored = OreProcessingInputTransactions.load(binary(journal.save()));
        assertNull(restored.get(id));
        assertTrue(restored.protect(id));
        var inventory = inventory(10);
        assertTrue(restored.apply(inventory, id, IRON, BigNumber.valueOf(1), Action.DEBIT));
        assertTrue(restored.release(id));
        assertEquals(State.DEBITED, restored.get(id).state());
        assertTrue(restored.protect(id));
        assertTrue(restored.apply(inventory, id, IRON, BigNumber.valueOf(1), Action.COMPLETE));
        assertEquals(1, restored.save().getList("protected", Tag.TAG_COMPOUND).size());
        assertTrue(restored.release(id));
        assertEquals(2, restored.save().getAllKeys().size());
        assertTrue(journal.release(id));
        assertEquals(legacy, journal.save());
    }

    @Test
    void protectionBudgetIsIndependentOfAllThreeReceiptBudgetsAndRefusesOverflow() throws Exception {
        var journal = new OreProcessingInputTransactions();
        var inventory = inventory(10_000);
        UUID first = null;
        for (int index = 0; index < OreProcessingInputTransactions.MAX_PENDING; index++) {
            UUID id = UUID.randomUUID();
            if (first == null) first = id;
            assertTrue(journal.apply(inventory, id, IRON, BigNumber.valueOf(1), Action.DEBIT));
            assertTrue(journal.apply(inventory, id, IRON, BigNumber.valueOf(1), Action.COMPLETE));
            assertTrue(journal.protect(id));
        }
        assertTrue(journal.protect(first));
        UUID excess = UUID.randomUUID();
        assertFalse(journal.protect(excess));
        for (int index = 0; index < OreProcessingInputTransactions.MAX_FINISHED; index++) {
            UUID id = UUID.randomUUID();
            assertTrue(journal.apply(inventory, id, IRON, BigNumber.valueOf(1), Action.DEBIT));
            assertTrue(journal.apply(inventory, id, IRON, BigNumber.valueOf(1), Action.COMPLETE));
        }
        for (int index = 0; index < OreProcessingInputTransactions.MAX_PENDING; index++) {
            assertTrue(journal.apply(inventory, UUID.randomUUID(), IRON, BigNumber.valueOf(1), Action.DEBIT));
        }
        CompoundTag saved = binary(journal.save());
        assertEquals(3072, saved.getList("receipts", Tag.TAG_COMPOUND).size());
        var restored = OreProcessingInputTransactions.load(saved);
        assertFalse(restored.protect(excess));
        assertFalse(restored.apply(inventory, excess, IRON, BigNumber.valueOf(1), Action.DEBIT));
        CompoundTag missingProtection = saved.copy();
        missingProtection.getList("protected", Tag.TAG_COMPOUND).remove(0);
        assertThrows(RuntimeException.class, () -> OreProcessingInputTransactions.load(missingProtection));
        assertTrue(restored.release(first));
        assertNull(restored.get(first));
        assertTrue(restored.protect(excess));
        assertEquals(3071, restored.save().getList("receipts", Tag.TAG_COMPOUND).size());
    }

    @ParameterizedTest
    @ValueSource(strings = {"type", "element", "id_missing", "id_type", "id_length", "zero", "duplicate", "extra", "overflow"})
    void malformedProtectionIsRejectedWithoutMutatingTheCallersTag(String fault) throws Exception {
        var journal = new OreProcessingInputTransactions();
        assertTrue(journal.protect(UUID.randomUUID()));
        CompoundTag saved = journal.save();
        ListTag protectedEntries = saved.getList("protected", Tag.TAG_COMPOUND);
        CompoundTag entry = protectedEntries.getCompound(0);
        switch (fault) {
            case "type" -> saved.putString("protected", "broken");
            case "element" -> {
                ListTag wrong = new ListTag();
                wrong.add(StringTag.valueOf("broken"));
                saved.put("protected", wrong);
            }
            case "id_missing" -> entry.remove("id");
            case "id_type" -> entry.putString("id", UUID.randomUUID().toString());
            case "id_length" -> entry.putIntArray("id", new int[]{1, 2, 3});
            case "zero" -> entry.putUUID("id", new UUID(0L, 0L));
            case "duplicate" -> protectedEntries.add(entry.copy());
            case "extra" -> entry.putBoolean("unknown", true);
            case "overflow" -> {
                while (protectedEntries.size() <= OreProcessingInputTransactions.MAX_PENDING) {
                    CompoundTag extra = new CompoundTag();
                    extra.putUUID("id", UUID.randomUUID());
                    protectedEntries.add(extra);
                }
            }
            default -> throw new AssertionError(fault);
        }
        CompoundTag raw = binary(saved);
        CompoundTag before = raw.copy();
        assertThrows(RuntimeException.class, () -> OreProcessingInputTransactions.load(raw));
        assertEquals(before, raw);
    }

    @Test
    void nullAndZeroIdsCannotProtectReleaseOrCreateReceipts() {
        var journal = new OreProcessingInputTransactions();
        var inventory = inventory(10);
        CompoundTag before = journal.save();
        for (UUID id : new UUID[]{null, new UUID(0L, 0L)}) {
            assertFalse(journal.protect(id));
            assertFalse(journal.release(id));
            for (Action action : Action.values()) {
                assertFalse(journal.apply(inventory, id, IRON, BigNumber.valueOf(1), action));
            }
        }
        assertTrue(journal.release(UUID.randomUUID()));
        assertEquals(before, journal.save());
        assertAmount(10, inventory.get(IRON));
    }

    private static CompoundTag binary(CompoundTag tag) throws Exception {
        var bytes = new ByteArrayOutputStream();
        NbtIo.write(tag, new DataOutputStream(bytes));
        return NbtIo.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
    }

    private static Map<ResourceLocation, BigNumber> inventory(long amount) {
        Map<ResourceLocation, BigNumber> inventory = new LinkedHashMap<>();
        inventory.put(IRON, BigNumber.valueOf(amount));
        return inventory;
    }

    private static void assertAmount(long amount, BigNumber actual) {
        assertEquals(0, BigNumber.valueOf(amount).compareTo(actual));
    }
}
