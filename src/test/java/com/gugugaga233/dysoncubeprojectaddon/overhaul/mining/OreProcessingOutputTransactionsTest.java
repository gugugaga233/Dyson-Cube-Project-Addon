package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingOutputTransactions.Receipt;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingOutputTransactions.State;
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
import org.junit.jupiter.params.provider.ValueSource;
import sonar.fluxnetworks.api.energy.BigNumber;

class OreProcessingOutputTransactionsTest {
    private static final ResourceLocation IRON = ResourceLocation.parse("minecraft:iron_ingot");
    private static final ResourceLocation GOLD = ResourceLocation.parse("minecraft:gold_ingot");

    @Test
    void creditRetryAndCompletionAreIdempotentAndVerifyReceiptIdentity() {
        var journal = new OreProcessingOutputTransactions();
        Map<ResourceLocation, BigNumber> inventory = inventory(IRON, 20);
        UUID id = UUID.randomUUID();
        BigNumber amount = BigNumber.valueOf(7);

        assertTrue(journal.credit(inventory, id, IRON, amount));
        assertEquals(27, inventory.get(IRON).getEnergyStoredLong());
        assertTrue(journal.credit(inventory, id, IRON, amount));
        assertEquals(27, inventory.get(IRON).getEnergyStoredLong());
        assertEquals(State.APPLIED, journal.get(id).state());
        assertFalse(journal.credit(inventory, id, GOLD, amount));
        assertFalse(journal.credit(inventory, id, IRON, BigNumber.valueOf(8)));
        assertEquals(27, inventory.get(IRON).getEnergyStoredLong());

        assertTrue(journal.complete(id, IRON, amount));
        assertTrue(journal.complete(id, IRON, amount));
        assertTrue(journal.credit(inventory, id, IRON, amount));
        assertFalse(journal.complete(id, GOLD, amount));
        assertFalse(journal.complete(id, IRON, BigNumber.valueOf(8)));
        assertEquals(27, inventory.get(IRON).getEnergyStoredLong());
        assertEquals(State.COMPLETED, journal.get(id).state());
    }

    @Test
    void permitsFluxAbsorptionAndRestoresTheAppliedReceipt() throws Exception {
        var journal = new OreProcessingOutputTransactions();
        BigNumber huge = BigNumber.scientific("1", "100000000000");
        Map<ResourceLocation, BigNumber> inventory = new LinkedHashMap<>();
        inventory.put(IRON, huge.deepCopy());
        UUID id = UUID.randomUUID();

        assertTrue(journal.credit(inventory, id, IRON, BigNumber.valueOf(1)));
        assertEquals(0, huge.compareTo(inventory.get(IRON)));
        assertEquals(State.APPLIED, journal.get(id).state());

        var restored = OreProcessingOutputTransactions.load(roundTrip(journal.save()));
        assertEquals(journal.get(id), restored.get(id));
        assertTrue(restored.credit(inventory, id, IRON, BigNumber.valueOf(1)));
        assertEquals(0, huge.compareTo(inventory.get(IRON)));
        assertTrue(restored.complete(id, IRON, BigNumber.valueOf(1)));
        assertEquals(State.COMPLETED, restored.get(id).state());
    }

    @Test
    void pendingReceiptsSurviveFinishedHistoryAndFreeCapacityOnlyWhenCompleted() {
        var journal = new OreProcessingOutputTransactions();
        Map<ResourceLocation, BigNumber> inventory = inventory(IRON, 4096);
        UUID pendingId = UUID.randomUUID();
        assertTrue(journal.credit(inventory, pendingId, IRON, BigNumber.valueOf(1)));

        for (int index = 0; index < OreProcessingOutputTransactions.MAX_FINISHED; index++) {
            UUID id = UUID.randomUUID();
            assertTrue(journal.credit(inventory, id, IRON, BigNumber.valueOf(1)));
            assertTrue(journal.complete(id, IRON, BigNumber.valueOf(1)));
        }
        var restored = OreProcessingOutputTransactions.load(journal.save());
        assertEquals(State.APPLIED, restored.get(pendingId).state());
        assertTrue(restored.credit(inventory, pendingId, IRON, BigNumber.valueOf(1)));

        var full = new OreProcessingOutputTransactions();
        Map<ResourceLocation, BigNumber> fullInventory = inventory(IRON, 4096);
        UUID firstPending = null;
        for (int index = 0; index < OreProcessingOutputTransactions.MAX_PENDING; index++) {
            UUID id = UUID.randomUUID();
            if (firstPending == null) firstPending = id;
            assertTrue(full.credit(fullInventory, id, IRON, BigNumber.valueOf(1)));
        }
        UUID excess = UUID.randomUUID();
        assertFalse(full.credit(fullInventory, excess, IRON, BigNumber.valueOf(1)));
        assertNull(full.get(excess));
        assertTrue(full.complete(firstPending, IRON, BigNumber.valueOf(1)));
        assertTrue(full.credit(fullInventory, excess, IRON, BigNumber.valueOf(1)));
    }

    @Test
    void trimsCompletedHistoryInSettlementOrderWithoutDroppingNewlySettledWork() {
        var journal = new OreProcessingOutputTransactions();
        Map<ResourceLocation, BigNumber> inventory = inventory(IRON, 4096);
        UUID lateCompletion = UUID.randomUUID();
        assertTrue(journal.credit(inventory, lateCompletion, IRON, BigNumber.valueOf(1)));

        UUID oldestCompleted = null;
        UUID newestCompleted = null;
        for (int index = 0; index < OreProcessingOutputTransactions.MAX_FINISHED; index++) {
            UUID id = UUID.randomUUID();
            if (oldestCompleted == null) oldestCompleted = id;
            newestCompleted = id;
            assertTrue(journal.credit(inventory, id, IRON, BigNumber.valueOf(1)));
            assertTrue(journal.complete(id, IRON, BigNumber.valueOf(1)));
        }
        assertTrue(journal.complete(lateCompletion, IRON, BigNumber.valueOf(1)));

        assertNull(journal.get(oldestCompleted));
        assertEquals(State.COMPLETED, journal.get(newestCompleted).state());
        assertEquals(State.COMPLETED, journal.get(lateCompletion).state());
        assertEquals(OreProcessingOutputTransactions.MAX_FINISHED,
                journal.save().getList("receipts", Tag.TAG_COMPOUND).size());
    }

    @ParameterizedTest
    @ValueSource(strings = {"null_id", "null_item", "empty_item", "null_amount", "zero", "negative", "fraction"})
    void invalidCreditsDoNotMutateInventoryOrCreateReceipts(String fault) {
        var journal = new OreProcessingOutputTransactions();
        Map<ResourceLocation, BigNumber> inventory = inventory(IRON, 20);
        UUID id = UUID.randomUUID();
        ResourceLocation item = IRON;
        BigNumber amount = BigNumber.valueOf(1);
        switch (fault) {
            case "null_id" -> id = null;
            case "null_item" -> item = null;
            case "empty_item" -> item = ResourceLocation.parse("minecraft:");
            case "null_amount" -> amount = null;
            case "zero" -> amount = BigNumber.valueOf(0);
            case "negative" -> amount = BigNumber.valueOf(-1);
            case "fraction" -> amount = new BigNumber(1.5);
            default -> throw new AssertionError(fault);
        }

        assertFalse(journal.credit(inventory, id, item, amount));
        assertEquals(20, inventory.get(IRON).getEnergyStoredLong());
        assertTrue(journal.save().getList("receipts", Tag.TAG_COMPOUND).isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"version", "root_extra", "wrong_list", "state", "duplicate",
            "entry_extra", "amount_empty", "amount_extra", "fraction", "zero", "negative", "item", "zero_id"})
    void strictLoadRejectsUnknownCorruptAndDuplicateReceipts(String fault) {
        var journal = new OreProcessingOutputTransactions();
        UUID id = UUID.randomUUID();
        assertTrue(journal.credit(inventory(IRON, 20), id, IRON, BigNumber.valueOf(7)));
        CompoundTag saved = journal.save();
        ListTagFixture fixture = new ListTagFixture(saved);
        CompoundTag entry = fixture.entry();
        switch (fault) {
            case "version" -> saved.putInt("version", 2);
            case "root_extra" -> saved.putInt("unknown", 1);
            case "wrong_list" -> saved.put("receipts", StringTag.valueOf("not a list"));
            case "state" -> entry.putString("state", "UNKNOWN");
            case "duplicate" -> fixture.entries().add(entry.copy());
            case "entry_extra" -> entry.putString("unknown", "value");
            case "amount_empty" -> entry.put("amount", new CompoundTag());
            case "amount_extra" -> entry.getCompound("amount").putLong("unknown", 1);
            case "fraction" -> entry.put("amount", new BigNumber(1.5).toTag());
            case "zero" -> entry.put("amount", BigNumber.valueOf(0).toTag());
            case "negative" -> entry.put("amount", BigNumber.valueOf(-1).toTag());
            case "item" -> entry.putString("item", "minecraft:");
            case "zero_id" -> entry.putUUID("id", new UUID(0L, 0L));
            default -> throw new AssertionError(fault);
        }

        assertThrows(RuntimeException.class, () -> OreProcessingOutputTransactions.load(saved));
    }

    @Test
    void loadRejectsExcessPendingReceipts() {
        var journal = new OreProcessingOutputTransactions();
        Map<ResourceLocation, BigNumber> inventory = inventory(IRON, 2048);
        for (int index = 0; index < OreProcessingOutputTransactions.MAX_PENDING; index++) {
            assertTrue(journal.credit(inventory, UUID.randomUUID(), IRON, BigNumber.valueOf(1)));
        }
        CompoundTag saved = journal.save();
        CompoundTag extra = saved.getList("receipts", Tag.TAG_COMPOUND).getCompound(0).copy();
        extra.putUUID("id", UUID.randomUUID());
        saved.getList("receipts", Tag.TAG_COMPOUND).add(extra);

        assertThrows(RuntimeException.class, () -> OreProcessingOutputTransactions.load(saved));
    }

    @Test
    void emptyAndMissingJournalsAreRejected() {
        assertThrows(RuntimeException.class,
                () -> OreProcessingOutputTransactions.load(new CompoundTag()));
    }

    private static Map<ResourceLocation, BigNumber> inventory(ResourceLocation item, long amount) {
        Map<ResourceLocation, BigNumber> inventory = new LinkedHashMap<>();
        inventory.put(item, BigNumber.valueOf(amount));
        return inventory;
    }

    private static CompoundTag roundTrip(CompoundTag tag) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        NbtIo.write(tag, new DataOutputStream(bytes));
        return NbtIo.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
    }

    @Test
    void protectedCompletedCreditSurvivesHistoryAndReloadUntilReleasedWithoutDoubleCredit() throws Exception {
        var journal = new OreProcessingOutputTransactions();
        var inventory = inventory(IRON, 20);
        UUID id = UUID.randomUUID();
        UUID pending = UUID.randomUUID();
        assertTrue(journal.credit(inventory, pending, IRON, BigNumber.valueOf(1)));
        assertTrue(journal.credit(inventory, id, IRON, BigNumber.valueOf(1)));
        assertTrue(journal.protect(id));
        assertTrue(journal.complete(id, IRON, BigNumber.valueOf(1)));
        for (int index = 0; index <= OreProcessingOutputTransactions.MAX_FINISHED; index++) {
            UUID unrelated = UUID.randomUUID();
            assertTrue(journal.credit(inventory, unrelated, IRON, BigNumber.valueOf(1)));
            assertTrue(journal.complete(unrelated, IRON, BigNumber.valueOf(1)));
        }
        var restored = OreProcessingOutputTransactions.load(roundTrip(journal.save()));
        assertEquals(State.COMPLETED, restored.get(id).state());
        assertEquals(State.APPLIED, restored.get(pending).state());
        BigNumber before = inventory.get(IRON).deepCopy();
        assertTrue(restored.credit(inventory, id, IRON, BigNumber.valueOf(1)));
        assertTrue(restored.complete(id, IRON, BigNumber.valueOf(1)));
        assertFalse(restored.complete(id, GOLD, BigNumber.valueOf(1)));
        assertEquals(0, before.compareTo(inventory.get(IRON)));
        assertEquals(OreProcessingOutputTransactions.MAX_FINISHED + 2,
                restored.save().getList("receipts", Tag.TAG_COMPOUND).size());
        assertTrue(restored.release(id));
        assertTrue(restored.release(id));
        assertNull(restored.get(id));
        assertFalse(restored.save().contains("protected"));
        assertEquals(State.APPLIED, OreProcessingOutputTransactions.load(roundTrip(restored.save())).get(pending).state());
    }

    @Test
    void aProtectionCanPrecedeTheReceiptAndSurviveBinaryReload() throws Exception {
        var journal = new OreProcessingOutputTransactions();
        CompoundTag legacy = journal.save();
        UUID id = UUID.randomUUID();
        assertTrue(journal.protect(id));
        assertTrue(journal.protect(id));
        var restored = OreProcessingOutputTransactions.load(roundTrip(journal.save()));
        assertNull(restored.get(id));
        assertTrue(restored.protect(id));
        assertTrue(restored.credit(inventory(IRON, 20), id, IRON, BigNumber.valueOf(1)));
        assertTrue(restored.release(id));
        assertEquals(State.APPLIED, restored.get(id).state());
        assertTrue(restored.protect(id));
        assertTrue(restored.complete(id, IRON, BigNumber.valueOf(1)));
        assertEquals(1, restored.save().getList("protected", Tag.TAG_COMPOUND).size());
        assertTrue(restored.release(id));
        assertEquals(2, restored.save().getAllKeys().size());
        assertTrue(journal.release(id));
        assertEquals(legacy, journal.save());
    }

    @Test
    void boundedProtectionsPermitAllThreeReceiptBudgetsAndCanBeReusedAfterRelease() throws Exception {
        var journal = new OreProcessingOutputTransactions();
        var inventory = inventory(IRON, 20);
        UUID first = null;
        for (int index = 0; index < OreProcessingOutputTransactions.MAX_PENDING; index++) {
            UUID id = UUID.randomUUID();
            if (first == null) first = id;
            assertTrue(journal.credit(inventory, id, IRON, BigNumber.valueOf(1)));
            assertTrue(journal.complete(id, IRON, BigNumber.valueOf(1)));
            assertTrue(journal.protect(id));
        }
        assertTrue(journal.protect(first));
        UUID excess = UUID.randomUUID();
        assertFalse(journal.protect(excess));
        for (int index = 0; index < OreProcessingOutputTransactions.MAX_FINISHED; index++) {
            UUID id = UUID.randomUUID();
            assertTrue(journal.credit(inventory, id, IRON, BigNumber.valueOf(1)));
            assertTrue(journal.complete(id, IRON, BigNumber.valueOf(1)));
        }
        for (int index = 0; index < OreProcessingOutputTransactions.MAX_PENDING; index++) {
            assertTrue(journal.credit(inventory, UUID.randomUUID(), IRON, BigNumber.valueOf(1)));
        }
        CompoundTag saved = roundTrip(journal.save());
        assertEquals(3072, saved.getList("receipts", Tag.TAG_COMPOUND).size());
        var restored = OreProcessingOutputTransactions.load(saved);
        assertFalse(restored.protect(excess));
        assertFalse(restored.credit(inventory, excess, IRON, BigNumber.valueOf(1)));
        CompoundTag missingProtection = saved.copy();
        missingProtection.getList("protected", Tag.TAG_COMPOUND).remove(0);
        assertThrows(RuntimeException.class, () -> OreProcessingOutputTransactions.load(missingProtection));
        assertTrue(restored.release(first));
        assertNull(restored.get(first));
        assertTrue(restored.protect(excess));
        assertEquals(3071, restored.save().getList("receipts", Tag.TAG_COMPOUND).size());
    }

    @ParameterizedTest
    @ValueSource(strings = {"type", "element", "id_missing", "id_type", "id_length", "zero", "duplicate", "extra", "overflow"})
    void malformedProtectionIsRejectedWithoutMutatingTheCallersTag(String fault) throws Exception {
        var journal = new OreProcessingOutputTransactions();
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
                while (protectedEntries.size() <= OreProcessingOutputTransactions.MAX_PENDING) {
                    CompoundTag extra = new CompoundTag();
                    extra.putUUID("id", UUID.randomUUID());
                    protectedEntries.add(extra);
                }
            }
            default -> throw new AssertionError(fault);
        }
        CompoundTag raw = roundTrip(saved);
        CompoundTag before = raw.copy();
        assertThrows(RuntimeException.class, () -> OreProcessingOutputTransactions.load(raw));
        assertEquals(before, raw);
    }

    @Test
    void nullAndZeroIdsCannotProtectReleaseCreditOrComplete() {
        var journal = new OreProcessingOutputTransactions();
        var inventory = inventory(IRON, 20);
        CompoundTag before = journal.save();
        for (UUID id : new UUID[]{null, new UUID(0L, 0L)}) {
            assertFalse(journal.protect(id));
            assertFalse(journal.release(id));
            assertFalse(journal.credit(inventory, id, IRON, BigNumber.valueOf(1)));
            assertFalse(journal.complete(id, IRON, BigNumber.valueOf(1)));
        }
        assertTrue(journal.release(UUID.randomUUID()));
        assertEquals(before, journal.save());
        assertEquals(20, inventory.get(IRON).getEnergyStoredLong());
    }

    private record ListTagFixture(CompoundTag saved) {
        net.minecraft.nbt.ListTag entries() {
            return saved.getList("receipts", Tag.TAG_COMPOUND);
        }

        CompoundTag entry() {
            return entries().getCompound(0);
        }
    }
}
