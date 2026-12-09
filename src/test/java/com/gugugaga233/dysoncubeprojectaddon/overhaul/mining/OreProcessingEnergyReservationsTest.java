package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingEnergyReservations.Account;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingEnergyReservations.Blocked;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingEnergyReservations.Kind;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingEnergyReservations.Phase;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingEnergyReservations.Snapshot;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingEnergyReservations.Source;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingInputTransactions.Action;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingInputTransactions.Receipt;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.util.LinkedHashMap;
import java.util.List;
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
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import sonar.fluxnetworks.api.energy.BigNumber;

class OreProcessingEnergyReservationsTest {
    @ParameterizedTest
    @CsvSource({"false,false", "false,true", "true,false", "true,true"})
    void settledAllocationsDoNotBlockRemainingAccountsAfterReload(boolean complete, boolean evicted) throws Exception {
        var fixture = new Fixture(4, 6);
        UUID request = fixture.prepare(BigNumber.valueOf(10));
        assertTrue(fixture.apply(request, Action.DEBIT).reserved());
        Action action = complete ? Action.COMPLETE : Action.REFUND;
        Phase finalPhase = complete ? Phase.COMPLETED : Phase.REFUNDED;
        var finalStep = complete ? OreProcessingEnergyReservations.Step.COMPLETED
                : OreProcessingEnergyReservations.Step.REFUNDED;
        int settledIndex = complete ? 0 : 1;
        Source settledSource = fixture.journal.get(request).allocations().get(settledIndex).source();
        fixture.changed = () -> {
            if (fixture.journal.get(request).allocations().get(settledIndex).step() == finalStep) {
                throw new IllegalStateException("saved allocation notification failed");
            }
        };
        assertThrows(IllegalStateException.class, () -> fixture.apply(request, action));
        assertEquals(complete ? Phase.COMPLETING : Phase.REFUNDING, fixture.journal.get(request).phase());
        fixture.reload();
        fixture.changed = () -> fixture.notifications++;
        if (evicted) {
            MemoryAccount settled = fixture.sources[settledIndex];
            if (complete) settled.balance.add(BigNumber.valueOf(1));
            for (int index = 0; index < OreProcessingInputTransactions.MAX_FINISHED; index++) {
                UUID unrelated = UUID.randomUUID();
                assertTrue(settled.apply(unrelated, BigNumber.valueOf(1), Action.DEBIT));
                assertTrue(settled.apply(unrelated, BigNumber.valueOf(1), Action.REFUND));
            }
            assertNull(settled.receipt(request));
            fixture.reload();
        } else {
            assertNotNull(fixture.active.remove(settledSource));
        }
        var result = fixture.apply(request, action);
        assertEquals(Blocked.NONE, result.blocked());
        assertEquals(finalPhase, result.phase());
        assertAmount(complete ? evicted ? 1 : 0 : 4, fixture.sources[0].balance);
        assertAmount(complete ? 0 : 6, fixture.sources[1].balance);
        assertEquals(finalPhase, fixture.apply(request, action).phase());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void missingAnUnacknowledgedSourceStillBlocksSettlementUntilItsReceiptCanBeChecked(boolean complete) throws Exception {
        var fixture = new Fixture(4, 6);
        UUID request = fixture.prepare(BigNumber.valueOf(10));
        assertTrue(fixture.apply(request, Action.DEBIT).reserved());
        Action action = complete ? Action.COMPLETE : Action.REFUND;
        int settlingIndex = complete ? 0 : 1;
        fixture.sources[settlingIndex].failAfterApply = true;
        assertThrows(IllegalStateException.class, () -> fixture.apply(request, action));
        fixture.reload();
        Source original = fixture.journal.get(request).allocations().get(settlingIndex).source();
        MemoryAccount offline = fixture.active.remove(original);
        assertNotNull(offline);
        assertEquals(Blocked.SOURCE_UNAVAILABLE, fixture.apply(request, action).blocked());
        fixture.active.put(original, offline);
        assertEquals(complete ? Phase.COMPLETED : Phase.REFUNDED, fixture.apply(request, action).phase());
        assertAmount(complete ? 0 : 4, fixture.sources[0].balance);
        assertAmount(complete ? 0 : 6, fixture.sources[1].balance);
    }

    @Test
    void aCallerOwnedRequestCanRetryPreparationAfterNotificationFailureWithoutRebindingSources() throws Exception {
        var fixture = new Fixture(4, 3, 5);
        UUID request = UUID.randomUUID();
        fixture.changed = () -> { throw new IllegalStateException("owner save notification"); };
        assertThrows(IllegalStateException.class, () -> fixture.journal.prepare(request,
                BigNumber.valueOf(10), fixture.snapshots(), fixture.changed));
        var original = fixture.journal.get(request);
        assertNotNull(original);
        fixture.journal = OreProcessingEnergyReservations.read(binary(fixture.save()));
        fixture.changed = () -> { fixture.notifications++; };
        assertTrue(fixture.journal.prepare(request, BigNumber.valueOf(10), List.of(), fixture.changed));
        assertEquals(original, fixture.journal.get(request));
        assertEquals(1, fixture.journal.pending().size());
        assertEquals(1, fixture.notifications);
        assertFalse(fixture.journal.prepare(request, BigNumber.valueOf(9), fixture.snapshots(), fixture.changed));
        assertFalse(fixture.journal.prepare(null, BigNumber.valueOf(10), fixture.snapshots(), fixture.changed));
        assertFalse(fixture.journal.prepare(request, BigNumber.valueOf(10), fixture.snapshots(), null));
        assertTrue(fixture.apply(request, Action.DEBIT).reserved());
        assertAmount(0, fixture.sources[0].balance);
        assertAmount(0, fixture.sources[1].balance);
        assertAmount(2, fixture.sources[2].balance);
        assertTrue(fixture.journal.prepare(request, BigNumber.valueOf(10), List.of(), fixture.changed));
        assertEquals(Phase.REFUNDED, fixture.apply(request, Action.REFUND).phase());
        assertFalse(fixture.journal.prepare(request, BigNumber.valueOf(10), fixture.snapshots(), fixture.changed));
        assertAmount(4, fixture.sources[0].balance);
        assertAmount(3, fixture.sources[1].balance);
        assertAmount(5, fixture.sources[2].balance);
    }

    @Test
    void preparesWithoutChargingThenUsesTheOriginalOrderedSourcesOnce() throws Exception {
        var fixture = new Fixture(4, 3, 5);
        UUID id = fixture.prepare(BigNumber.valueOf(10));
        assertNotNull(id);
        assertAmount(4, fixture.sources[0].balance);
        assertAmount(3, fixture.sources[1].balance);
        assertAmount(5, fixture.sources[2].balance);
        assertEquals(List.of(CraftingQuantity.of(4), CraftingQuantity.of(3), CraftingQuantity.of(3)),
                fixture.journal.get(id).allocations().stream().map(OreProcessingEnergyReservations.Allocation::amount).toList());
        assertTrue(fixture.apply(id, Action.DEBIT).reserved());
        assertTrue(fixture.apply(id, Action.DEBIT).reserved());
        assertAmount(0, fixture.sources[0].balance);
        assertAmount(0, fixture.sources[1].balance);
        assertAmount(2, fixture.sources[2].balance);
        fixture.reload();
        assertTrue(fixture.apply(id, Action.DEBIT).reserved());
        assertEquals(Phase.COMPLETED, fixture.apply(id, Action.COMPLETE).phase());
        fixture.reload();
        assertEquals(Blocked.NONE, fixture.apply(id, Action.COMPLETE).blocked());
        assertEquals(Blocked.INVALID_TRANSITION, fixture.apply(id, Action.REFUND).blocked());
        assertEquals(Blocked.INVALID_TRANSITION, fixture.apply(id, Action.DEBIT).blocked());
        assertTrue(fixture.journal.pending().isEmpty());
        assertAmount(2, fixture.sources[2].balance);
    }

    @Test
    void failedSecondChargeRefundsOnlyThisRequestsFirstChargeAndNeverTouchesLaterSources() {
        var fixture = new Fixture(4, 3, 5);
        UUID id = fixture.prepare(BigNumber.valueOf(10));
        fixture.sources[0].balance.add(BigNumber.valueOf(20));
        fixture.sources[1].balance = new BigNumber(0);
        var result = fixture.apply(id, Action.DEBIT);
        assertEquals(Phase.REFUNDED, result.phase());
        assertEquals(Blocked.NONE, result.blocked());
        assertAmount(24, fixture.sources[0].balance);
        assertAmount(0, fixture.sources[1].balance);
        assertAmount(5, fixture.sources[2].balance);
        assertNull(fixture.sources[2].receipt(id));
        assertFalse(fixture.apply(id, Action.DEBIT).reserved());
    }

    @Test
    void unavailableOriginalSourceCannotBeRefundedIntoItsReplacement() throws Exception {
        var fixture = new Fixture(4, 3, 5);
        UUID id = fixture.prepare(BigNumber.valueOf(10));
        assertTrue(fixture.apply(id, Action.DEBIT).reserved());
        Source original = fixture.snapshots().getFirst().source();
        fixture.active.remove(original);
        var replacement = new MemoryAccount(BigNumber.valueOf(99));
        Source replaced = new Source(original.kind(), original.dimension(), original.position(), original.sphere(), replacement.identity());
        fixture.active.put(replaced, replacement);
        assertEquals(Blocked.SOURCE_UNAVAILABLE, fixture.apply(id, Action.DEBIT).blocked());
        var pending = fixture.apply(id, Action.REFUND);
        assertEquals(Phase.REFUNDING, pending.phase());
        assertEquals(Blocked.SOURCE_UNAVAILABLE, pending.blocked());
        assertAmount(99, replacement.balance);
        fixture.journal = OreProcessingEnergyReservations.read(binary(fixture.save()));
        fixture.active.put(original, fixture.sources[0]);
        assertEquals(Phase.REFUNDED, fixture.apply(id, Action.REFUND).phase());
        assertAmount(4, fixture.sources[0].balance);
        assertAmount(3, fixture.sources[1].balance);
        assertAmount(5, fixture.sources[2].balance);
        assertAmount(99, replacement.balance);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void interruptedSourceNotificationResumesFromTheReceiptAfterBinaryReload(boolean cancel) throws Exception {
        var fixture = new Fixture(4, 3, 5);
        UUID id = fixture.prepare(BigNumber.valueOf(10));
        fixture.sources[1].failAfterApply = true;
        assertThrows(IllegalStateException.class, () -> fixture.apply(id, Action.DEBIT));
        assertAmount(0, fixture.sources[0].balance);
        assertAmount(0, fixture.sources[1].balance);
        assertAmount(5, fixture.sources[2].balance);
        fixture.reload();
        var result = fixture.apply(id, cancel ? Action.REFUND : Action.DEBIT);
        assertEquals(cancel ? Phase.REFUNDED : Phase.RESERVED, result.phase());
        assertEquals(Blocked.NONE, result.blocked());
        assertAmount(cancel ? 4 : 0, fixture.sources[0].balance);
        assertAmount(cancel ? 3 : 0, fixture.sources[1].balance);
        assertAmount(cancel ? 5 : 2, fixture.sources[2].balance);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void aFailedOwnerFinalNotificationCanBeRetriedWithoutDoubleSettlement(boolean complete) {
        var fixture = new Fixture(20);
        UUID id = fixture.prepare(BigNumber.valueOf(7));
        assertTrue(fixture.apply(id, Action.DEBIT).reserved());
        Phase terminal = complete ? Phase.COMPLETED : Phase.REFUNDED;
        Action action = complete ? Action.COMPLETE : Action.REFUND;
        fixture.changed = () -> {
            fixture.notifications++;
            if (fixture.journal.get(id).phase() == terminal) throw new IllegalStateException("owner save notification");
        };
        assertThrows(IllegalStateException.class, () -> fixture.apply(id, action));
        assertEquals(terminal, fixture.journal.get(id).phase());
        int before = fixture.notifications;
        fixture.changed = () -> fixture.notifications++;
        assertEquals(Blocked.NONE, fixture.apply(id, action).blocked());
        assertTrue(fixture.notifications > before);
        assertAmount(complete ? 13 : 20, fixture.sources[0].balance);
    }

    @Test
    void fractionalSourcesTogetherPayOneWholeFeeWithoutRoundingEachAllocation() throws Exception {
        var fixture = new Fixture();
        fixture.sources = new MemoryAccount[]{new MemoryAccount(new BigNumber(0.5)), new MemoryAccount(new BigNumber(0.5))};
        fixture.rebind();
        UUID id = fixture.prepare(BigNumber.valueOf(1));
        assertNotNull(id);
        assertTrue(fixture.apply(id, Action.DEBIT).reserved());
        fixture.reload();
        assertEquals(Phase.REFUNDED, fixture.apply(id, Action.REFUND).phase());
        assertEquals(0, new BigNumber(0.5).compareTo(fixture.sources[0].balance));
        assertEquals(0, new BigNumber(0.5).compareTo(fixture.sources[1].balance));
    }

    @Test
    void zeroCostAndHugeAbsorbedPaymentsDoNotUseFiniteChunks() throws Exception {
        var fixture = new Fixture();
        UUID free = fixture.prepare(BigNumber.valueOf(0));
        assertTrue(fixture.apply(free, Action.DEBIT).reserved());
        assertEquals(Phase.COMPLETED, fixture.apply(free, Action.COMPLETE).phase());
        BigNumber huge = BigNumber.scientific("3", "100000000000");
        fixture.sources = new MemoryAccount[]{new MemoryAccount(huge)};
        fixture.rebind();
        UUID absorbed = fixture.prepare(BigNumber.valueOf(1));
        assertTrue(fixture.apply(absorbed, Action.DEBIT).reserved());
        assertEquals(0, huge.compareTo(fixture.sources[0].balance));
        UUID batch = fixture.prepare(BigNumber.scientific("1", "100000000000"));
        assertTrue(fixture.apply(batch, Action.DEBIT).reserved());
        fixture.reload();
        assertEquals(Phase.COMPLETED, fixture.apply(batch, Action.COMPLETE).phase());
        assertEquals(0, BigNumber.scientific("2", "100000000000").compareTo(fixture.sources[0].balance));
    }

    @Test
    void unknownRequestsAndDuplicateSourceAccountsAreRejectedBeforeCharging() {
        var fixture = new Fixture(20);
        for (Action action : Action.values()) {
            assertEquals(Blocked.UNKNOWN_REQUEST, fixture.apply(UUID.randomUUID(), action).blocked());
        }
        Snapshot snapshot = fixture.snapshots().getFirst();
        assertNull(fixture.journal.prepare(BigNumber.valueOf(30), List.of(snapshot, snapshot), fixture.changed));
        assertNull(fixture.prepare(BigNumber.valueOf(21)));
        assertNull(fixture.prepare(new BigNumber(1.5)));
        assertTrue(fixture.journal.pending().isEmpty());
        assertAmount(20, fixture.sources[0].balance);
    }

    @Test
    void unfinishedReservationsAreNeverTrimmedAndEvictedFinishedIdsCannotBeResubmitted() throws Exception {
        var fixture = new Fixture(10_000);
        UUID pending = fixture.prepare(BigNumber.valueOf(1));
        assertTrue(fixture.apply(pending, Action.DEBIT).reserved());
        UUID firstFinished = null;
        for (int index = 0; index <= OreProcessingEnergyReservations.MAX_FINISHED; index++) {
            UUID id = fixture.prepare(BigNumber.valueOf(1));
            if (firstFinished == null) firstFinished = id;
            assertTrue(fixture.apply(id, Action.DEBIT).reserved());
            assertEquals(Phase.COMPLETED, fixture.apply(id, Action.COMPLETE).phase());
        }
        fixture.reload();
        assertNull(fixture.journal.get(firstFinished));
        assertEquals(Blocked.UNKNOWN_REQUEST, fixture.apply(firstFinished, Action.DEBIT).blocked());
        assertNotNull(fixture.journal.get(pending));
        assertEquals(Phase.REFUNDED, fixture.apply(pending, Action.REFUND).phase());
        assertAmount(10_000 - OreProcessingEnergyReservations.MAX_FINISHED - 1, fixture.sources[0].balance);
    }

    @Test
    void pendingBudgetRejectsNewWorkWithoutTrimmingExistingObligations() throws Exception {
        var fixture = new Fixture(10_000);
        UUID first = null;
        for (int index = 0; index < OreProcessingEnergyReservations.MAX_PENDING; index++) {
            UUID id = fixture.prepare(BigNumber.valueOf(1));
            assertNotNull(id);
            if (first == null) first = id;
        }
        assertNull(fixture.prepare(BigNumber.valueOf(1)));
        fixture.reload();
        assertNotNull(fixture.journal.get(first));
        assertEquals(Phase.REFUNDED, fixture.apply(first, Action.REFUND).phase());
        assertNotNull(fixture.prepare(BigNumber.valueOf(1)));
        assertAmount(10_000, fixture.sources[0].balance);
    }

    @ParameterizedTest
    @ValueSource(strings = {"empty", "type", "version", "amount", "phase", "duplicate", "dimension", "account", "step", "source",
            "zero_id", "zero_account"})
    void malformedReservationMetadataIsPreservedAndCannotAuthorizeCharges(String fault) throws Exception {
        var fixture = new Fixture(20);
        UUID id = fixture.prepare(BigNumber.valueOf(7));
        var owner = fixture.save();
        var tag = owner.getCompound(OreProcessingEnergyReservations.NBT_KEY);
        var entries = tag.getList("reservations", Tag.TAG_COMPOUND);
        var entry = entries.getCompound(0);
        var source = entry.getList("allocations", Tag.TAG_COMPOUND).getCompound(0);
        switch (fault) {
            case "empty" -> owner.put(OreProcessingEnergyReservations.NBT_KEY, new CompoundTag());
            case "type" -> owner.put(OreProcessingEnergyReservations.NBT_KEY, StringTag.valueOf("unreadable"));
            case "version" -> tag.putInt("version", 2);
            case "amount" -> entry.getCompound("amount").putBoolean("unknown", true);
            case "phase" -> entry.putString("phase", "COMPLETED");
            case "duplicate" -> entries.add(entry.copy());
            case "dimension" -> source.putString("dimension", "minecraft:");
            case "account" -> source.putString("account", UUID.randomUUID().toString());
            case "step" -> source.putString("step", "COMPLETED");
            case "source" -> source.putString("kind", "UNKNOWN");
            case "zero_id" -> entry.putUUID("id", new UUID(0L, 0L));
            case "zero_account" -> source.putUUID("account", new UUID(0L, 0L));
            default -> throw new AssertionError(fault);
        }
        fixture.journal = OreProcessingEnergyReservations.read(binary(owner));
        for (Action action : Action.values()) assertEquals(Blocked.UNREADABLE, fixture.apply(id, action).blocked());
        assertNull(fixture.prepare(BigNumber.valueOf(7)));
        assertNull(fixture.journal.get(id));
        assertEquals(owner, fixture.save());
        assertAmount(20, fixture.sources[0].balance);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void protectedOwnerSettlementSurvivesHistoryAndReloadUntilReleased(boolean complete) throws Exception {
        var fixture = new Fixture();
        UUID id = fixture.prepare(BigNumber.valueOf(0));
        UUID pending = fixture.prepare(BigNumber.valueOf(0));
        assertTrue(fixture.journal.protect(id));
        Action action = complete ? Action.COMPLETE : Action.REFUND;
        Phase terminal = complete ? Phase.COMPLETED : Phase.REFUNDED;
        assertTrue(fixture.apply(id, Action.DEBIT).reserved());
        fixture.changed = () -> {
            if (fixture.journal.get(id).phase() == terminal) throw new IllegalStateException("owner notification failed");
        };
        assertThrows(IllegalStateException.class, () -> fixture.apply(id, action));
        fixture.reload();
        fixture.changed = () -> fixture.notifications++;
        for (int index = 0; index <= OreProcessingEnergyReservations.MAX_FINISHED; index++) {
            UUID unrelated = fixture.prepare(BigNumber.valueOf(0));
            assertTrue(fixture.apply(unrelated, Action.DEBIT).reserved());
            assertEquals(Phase.COMPLETED, fixture.apply(unrelated, Action.COMPLETE).phase());
        }
        fixture.reload();
        assertEquals(terminal, fixture.journal.get(id).phase());
        assertEquals(Phase.PREPARED, fixture.journal.get(pending).phase());
        assertEquals(Blocked.NONE, fixture.apply(id, action).blocked());
        assertEquals(Blocked.INVALID_TRANSITION, fixture.apply(id, complete ? Action.REFUND : Action.COMPLETE).blocked());
        assertEquals(OreProcessingEnergyReservations.MAX_FINISHED + 2,
                fixture.save().getCompound(OreProcessingEnergyReservations.NBT_KEY).getList("reservations", Tag.TAG_COMPOUND).size());
        assertTrue(fixture.journal.release(id));
        assertTrue(fixture.journal.release(id));
        assertNull(fixture.journal.get(id));
        assertFalse(fixture.save().getCompound(OreProcessingEnergyReservations.NBT_KEY).contains("protected"));
        fixture.reload();
        assertEquals(Phase.PREPARED, fixture.journal.get(pending).phase());
    }

    @Test
    void protectionBeforePreparationSurvivesBinaryReloadAndKeepsTheLegacyFormatWhenReleased() throws Exception {
        var fixture = new Fixture();
        CompoundTag legacy = fixture.save();
        UUID id = UUID.randomUUID();
        assertTrue(fixture.journal.protect(id));
        assertTrue(fixture.journal.protect(id));
        fixture.reload();
        assertNull(fixture.journal.get(id));
        assertTrue(fixture.journal.protect(id));
        assertTrue(fixture.journal.prepare(id, BigNumber.valueOf(0), List.of(), fixture.changed));
        assertTrue(fixture.journal.release(id));
        assertEquals(Phase.PREPARED, fixture.journal.get(id).phase());
        assertTrue(fixture.journal.protect(id));
        assertTrue(fixture.apply(id, Action.DEBIT).reserved());
        assertEquals(Phase.COMPLETED, fixture.apply(id, Action.COMPLETE).phase());
        assertEquals(1, fixture.save().getCompound(OreProcessingEnergyReservations.NBT_KEY)
                .getList("protected", Tag.TAG_COMPOUND).size());
        var empty = new OreProcessingEnergyReservations();
        assertTrue(empty.protect(id));
        assertTrue(empty.release(id));
        assertEquals(legacy, save(empty));
    }

    @Test
    void boundedProtectionsPermitAllThreeReservationBudgetsAndRejectAnUnprotectedOverflowOnReload() throws Exception {
        var fixture = new Fixture();
        UUID first = null;
        for (int index = 0; index < OreProcessingEnergyReservations.MAX_PENDING; index++) {
            UUID id = fixture.prepare(BigNumber.valueOf(0));
            if (first == null) first = id;
            assertTrue(fixture.apply(id, Action.DEBIT).reserved());
            assertEquals(Phase.COMPLETED, fixture.apply(id, Action.COMPLETE).phase());
            assertTrue(fixture.journal.protect(id));
        }
        assertTrue(fixture.journal.protect(first));
        UUID excess = UUID.randomUUID();
        assertFalse(fixture.journal.protect(excess));
        for (int index = 0; index < OreProcessingEnergyReservations.MAX_FINISHED; index++) {
            UUID id = fixture.prepare(BigNumber.valueOf(0));
            assertTrue(fixture.apply(id, Action.DEBIT).reserved());
            assertEquals(Phase.COMPLETED, fixture.apply(id, Action.COMPLETE).phase());
        }
        for (int index = 0; index < OreProcessingEnergyReservations.MAX_PENDING; index++) {
            assertNotNull(fixture.prepare(BigNumber.valueOf(0)));
        }
        fixture.reload();
        CompoundTag saved = fixture.save();
        assertEquals(3072, saved.getCompound(OreProcessingEnergyReservations.NBT_KEY)
                .getList("reservations", Tag.TAG_COMPOUND).size());
        assertFalse(fixture.journal.protect(excess));
        assertFalse(fixture.journal.prepare(excess, BigNumber.valueOf(0), List.of(), fixture.changed));
        CompoundTag missingProtection = saved.copy();
        missingProtection.getCompound(OreProcessingEnergyReservations.NBT_KEY)
                .getList("protected", Tag.TAG_COMPOUND).remove(0);
        var isolated = OreProcessingEnergyReservations.read(binary(missingProtection));
        assertEquals(Blocked.UNREADABLE, isolated.apply(excess, Action.COMPLETE, fixture.active::get, fixture.changed).blocked());
        assertEquals(missingProtection, save(isolated));
        assertTrue(fixture.journal.release(first));
        assertNull(fixture.journal.get(first));
        assertTrue(fixture.journal.protect(excess));
        assertEquals(3071, fixture.save().getCompound(OreProcessingEnergyReservations.NBT_KEY)
                .getList("reservations", Tag.TAG_COMPOUND).size());
    }

    @ParameterizedTest
    @ValueSource(strings = {"type", "element", "id_missing", "id_type", "id_length", "zero", "duplicate", "extra", "overflow"})
    void malformedProtectionRemainsRawAndCannotAuthorizeAnyOperation(String fault) throws Exception {
        var fixture = new Fixture(20);
        UUID id = fixture.prepare(BigNumber.valueOf(7));
        assertTrue(fixture.journal.protect(id));
        CompoundTag saved = fixture.save();
        CompoundTag encoded = saved.getCompound(OreProcessingEnergyReservations.NBT_KEY);
        ListTag protectedEntries = encoded.getList("protected", Tag.TAG_COMPOUND);
        CompoundTag entry = protectedEntries.getCompound(0);
        switch (fault) {
            case "type" -> encoded.putString("protected", "broken");
            case "element" -> {
                ListTag wrong = new ListTag();
                wrong.add(StringTag.valueOf("broken"));
                encoded.put("protected", wrong);
            }
            case "id_missing" -> entry.remove("id");
            case "id_type" -> entry.putString("id", id.toString());
            case "id_length" -> entry.putIntArray("id", new int[]{1, 2, 3});
            case "zero" -> entry.putUUID("id", new UUID(0L, 0L));
            case "duplicate" -> protectedEntries.add(entry.copy());
            case "extra" -> entry.putBoolean("unknown", true);
            case "overflow" -> {
                while (protectedEntries.size() <= OreProcessingEnergyReservations.MAX_PENDING) {
                    CompoundTag extra = new CompoundTag();
                    extra.putUUID("id", UUID.randomUUID());
                    protectedEntries.add(extra);
                }
            }
            default -> throw new AssertionError(fault);
        }
        CompoundTag raw = binary(saved);
        fixture.journal = OreProcessingEnergyReservations.read(raw);
        raw.getCompound(OreProcessingEnergyReservations.NBT_KEY).putString("mutated", "caller input");
        assertFalse(fixture.journal.protect(id));
        assertFalse(fixture.journal.release(id));
        for (Action action : Action.values()) assertEquals(Blocked.UNREADABLE, fixture.apply(id, action).blocked());
        assertNull(fixture.prepare(BigNumber.valueOf(7)));
        assertEquals(saved, fixture.save());
        CompoundTag firstWrite = fixture.save();
        firstWrite.getCompound(OreProcessingEnergyReservations.NBT_KEY).putString("mutated", "caller output");
        fixture.reload();
        assertEquals(saved, fixture.save());
        assertAmount(20, fixture.sources[0].balance);
    }

    @Test
    void nullAndZeroIdsCannotProtectReleasePrepareOrSettle() {
        var fixture = new Fixture();
        CompoundTag before = fixture.save();
        for (UUID id : new UUID[]{null, new UUID(0L, 0L)}) {
            assertFalse(fixture.journal.protect(id));
            assertFalse(fixture.journal.release(id));
            assertFalse(fixture.journal.prepare(id, BigNumber.valueOf(0), List.of(), fixture.changed));
            for (Action action : Action.values()) assertEquals(Blocked.UNKNOWN_REQUEST, fixture.apply(id, action).blocked());
        }
        assertTrue(fixture.journal.release(UUID.randomUUID()));
        assertEquals(before, fixture.save());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void sourceReceiptIsProtectedBeforeItsTerminalNotificationAndSurvivesHistoryUntilOwnerConfirmation(boolean complete)
            throws Exception {
        var journal = new OreProcessingEnergyReservations();
        var account = new ProtectedAccount();
        UUID id = journal.prepare(BigNumber.valueOf(7), List.of(account.snapshot()), () -> {});
        assertTrue(journal.apply(id, Action.DEBIT, source -> account, () -> {}).reserved());
        Action action = complete ? Action.COMPLETE : Action.REFUND;
        account.failAfterSettlement = true;
        assertSame(account.failure, assertThrows(IllegalStateException.class,
                () -> journal.apply(id, action, source -> account, () -> {})));
        assertEquals(1, account.journal.save().getList("protected", Tag.TAG_COMPOUND).size());
        assertEquals(0, account.releases);
        var restored = OreProcessingEnergyReservations.read(binary(save(journal)));
        account.reload();
        assertFalse(restored.retryReleases(source -> account, () -> {}));
        assertEquals(0, account.releases);
        account.churn();
        account.reload();
        assertNotNull(account.receipt(id));
        account.failAfterSettlement = false;
        assertEquals(Blocked.NONE, restored.apply(id, action, source -> account, () -> {}).blocked());
        assertEquals(complete ? Phase.COMPLETED : Phase.REFUNDED, restored.get(id).phase());
        assertEquals(1, account.releases);
        assertNull(account.receipt(id));
        assertFalse(account.journal.save().contains("protected"));
        assertAmount(complete ? 3 : 10, account.inventory.get(ProtectedAccount.ENERGY));
    }

    @ParameterizedTest
    @CsvSource({"false,false", "false,true", "true,false", "true,true"})
    void aConfirmedOwnerStepReleasesProtectionOnRetryEvenIfTheSourceWasTemporarilyOffline(boolean complete, boolean offline)
            throws Exception {
        var journal = new OreProcessingEnergyReservations();
        var account = new ProtectedAccount();
        UUID id = journal.prepare(BigNumber.valueOf(7), List.of(account.snapshot()), () -> {});
        assertTrue(journal.apply(id, Action.DEBIT, source -> account, () -> {}).reserved());
        Action action = complete ? Action.COMPLETE : Action.REFUND;
        var terminalStep = complete ? OreProcessingEnergyReservations.Step.COMPLETED : OreProcessingEnergyReservations.Step.REFUNDED;
        assertThrows(IllegalStateException.class, () -> journal.apply(id, action, source -> account, () -> {
            if (journal.get(id).allocations().getFirst().step() == terminalStep) throw account.failure;
        }));
        assertEquals(0, account.releases);
        var restored = OreProcessingEnergyReservations.read(binary(save(journal)));
        account.reload();
        account.churn();
        assertNotNull(account.receipt(id));
        assertEquals(Blocked.NONE, restored.apply(id, action, source -> offline ? null : account, () -> {}).blocked());
        assertEquals(complete ? Phase.COMPLETED : Phase.REFUNDED, restored.get(id).phase());
        assertEquals(Blocked.NONE, restored.apply(id, action, source -> account, () -> {}).blocked());
        assertFalse(account.journal.save().contains("protected"));
        assertNull(account.receipt(id));
        assertAmount(complete ? 3 : 10, account.inventory.get(ProtectedAccount.ENERGY));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void aSourceProtectionFailureBlocksTerminalSideEffectsUntilCapacityIsReleased(boolean complete) {
        var journal = new OreProcessingEnergyReservations();
        var account = new ProtectedAccount();
        UUID id = journal.prepare(BigNumber.valueOf(7), List.of(account.snapshot()), () -> {});
        assertTrue(journal.apply(id, Action.DEBIT, source -> account, () -> {}).reserved());
        UUID first = null;
        for (int index = 0; index < OreProcessingInputTransactions.MAX_PENDING; index++) {
            UUID unrelated = UUID.randomUUID();
            if (first == null) first = unrelated;
            assertTrue(account.protect(unrelated));
        }
        Action action = complete ? Action.COMPLETE : Action.REFUND;
        assertEquals(Blocked.RECEIPT_CONFLICT, journal.apply(id, action, source -> account, () -> {}).blocked());
        assertEquals(OreProcessingInputTransactions.State.DEBITED, account.receipt(id).state());
        assertAmount(3, account.inventory.get(ProtectedAccount.ENERGY));
        assertTrue(account.release(first));
        assertEquals(Blocked.NONE, journal.apply(id, action, source -> account, () -> {}).blocked());
        assertAmount(complete ? 3 : 10, account.inventory.get(ProtectedAccount.ENERGY));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void releaseNotificationFailureKeepsTheConfirmedStepAndRetriesWithoutDoubleSettlement(boolean complete) {
        var journal = new OreProcessingEnergyReservations();
        var account = new ProtectedAccount();
        UUID id = journal.prepare(BigNumber.valueOf(7), List.of(account.snapshot()), () -> {});
        assertTrue(journal.apply(id, Action.DEBIT, source -> account, () -> {}).reserved());
        Action action = complete ? Action.COMPLETE : Action.REFUND;
        account.failRelease = true;
        assertSame(account.failure, assertThrows(IllegalStateException.class,
                () -> journal.apply(id, action, source -> account, () -> {})));
        account.failRelease = false;
        assertEquals(Blocked.NONE, journal.apply(id, action, source -> account, () -> {}).blocked());
        assertFalse(account.journal.save().contains("protected"));
        assertAmount(complete ? 3 : 10, account.inventory.get(ProtectedAccount.ENERGY));
    }

    @Test
    void legacyAccountMocksRetainSuccessfulDefaultProtectionAndRelease() {
        Account legacy = new Account() {
            @Override public Receipt receipt(UUID transaction) { return null; }
            @Override public boolean apply(UUID transaction, BigNumber amount, Action action) { return false; }
        };
        UUID id = UUID.randomUUID();
        assertTrue(legacy.protect(id));
        assertTrue(legacy.release(id));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void releaseIntentIsPersistedBeforeAProtectionNotificationCanFail(boolean complete) throws Exception {
        var journal = new OreProcessingEnergyReservations();
        var account = new ProtectedAccount();
        UUID id = journal.prepare(BigNumber.valueOf(7), List.of(account.snapshot()), () -> {});
        assertTrue(journal.apply(id, Action.DEBIT, source -> account, () -> {}).reserved());
        account.failProtect = true;
        Action action = complete ? Action.COMPLETE : Action.REFUND;
        CompoundTag written = new CompoundTag();
        assertSame(account.failure, assertThrows(IllegalStateException.class,
                () -> journal.apply(id, action, source -> account, () -> journal.write(written))));
        var restored = OreProcessingEnergyReservations.read(binary(written));
        account.reload();
        assertEquals(1, restored.pendingReleases().size());
        assertEquals(OreProcessingInputTransactions.State.DEBITED, account.receipt(id).state());
        assertFalse(restored.retryReleases(source -> account, () -> {}));
        assertEquals(0, account.releases);
        assertTrue(account.journal.save().contains("protected"));
        account.failProtect = false;
        assertEquals(Blocked.NONE, restored.apply(id, action, source -> account, () -> {}).blocked());
        assertTrue(restored.pendingReleases().isEmpty());
        assertFalse(account.journal.save().contains("protected"));
        assertAmount(complete ? 3 : 10, account.inventory.get(ProtectedAccount.ENERGY));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void offlineConfirmedSourcesKeepTheirReleaseReferenceAfterOuterReleaseHistoryAndBinaryReload(boolean complete)
            throws Exception {
        var journal = new OreProcessingEnergyReservations();
        var first = new ProtectedAccount();
        var second = new ProtectedAccount();
        List<Snapshot> snapshots = List.of(first.snapshot(), second.snapshot());
        Map<Source, ProtectedAccount> active = new LinkedHashMap<>();
        active.put(snapshots.get(0).source(), first);
        active.put(snapshots.get(1).source(), second);
        UUID id = journal.prepare(BigNumber.valueOf(14), snapshots, () -> {});
        assertTrue(journal.protect(id));
        assertTrue(journal.apply(id, Action.DEBIT, active::get, () -> {}).reserved());
        Action action = complete ? Action.COMPLETE : Action.REFUND;
        int settledIndex = complete ? 0 : 1;
        var finalStep = complete ? OreProcessingEnergyReservations.Step.COMPLETED : OreProcessingEnergyReservations.Step.REFUNDED;
        assertThrows(IllegalStateException.class, () -> journal.apply(id, action, active::get, () -> {
            if (journal.get(id).allocations().get(settledIndex).step() == finalStep) {
                throw new IllegalStateException("owner step notification failed");
            }
        }));
        Source offlineSource = snapshots.get(settledIndex).source();
        ProtectedAccount offlineAccount = active.remove(offlineSource);
        assertNotNull(offlineAccount);
        var restored = OreProcessingEnergyReservations.read(binary(save(journal)));
        first.reload();
        second.reload();
        assertEquals(Blocked.NONE, restored.apply(id, action, active::get, () -> {}).blocked());
        assertEquals(complete ? Phase.COMPLETED : Phase.REFUNDED, restored.get(id).phase());
        assertTrue(restored.release(id));
        assertFalse(save(restored).getCompound(OreProcessingEnergyReservations.NBT_KEY).contains("protected"));
        for (int index = 0; index <= OreProcessingEnergyReservations.MAX_FINISHED; index++) {
            UUID unrelated = restored.prepare(BigNumber.valueOf(0), List.of(), () -> {});
            assertNotNull(unrelated);
            assertTrue(restored.apply(unrelated, Action.DEBIT, active::get, () -> {}).reserved());
            assertEquals(Phase.COMPLETED, restored.apply(unrelated, Action.COMPLETE, active::get, () -> {}).phase());
        }
        var afterHistory = OreProcessingEnergyReservations.read(binary(save(restored)));
        assertNotNull(afterHistory.get(id));
        assertEquals(List.of(afterHistory.get(id)), afterHistory.pendingReleases());
        assertThrows(UnsupportedOperationException.class, () -> afterHistory.pendingReleases().clear());
        assertEquals(OreProcessingEnergyReservations.MAX_FINISHED + 1,
                save(afterHistory).getCompound(OreProcessingEnergyReservations.NBT_KEY)
                        .getList("reservations", Tag.TAG_COMPOUND).size());
        assertFalse(afterHistory.retryReleases(active::get, () -> {}));
        assertNotNull(afterHistory.get(id));
        active.put(offlineSource, offlineAccount);
        assertTrue(afterHistory.retryReleases(active::get, () -> {}));
        assertTrue(afterHistory.pendingReleases().isEmpty());
        assertNull(afterHistory.get(id));
        assertFalse(offlineAccount.journal.save().contains("protected"));
        assertFalse(save(afterHistory).getCompound(OreProcessingEnergyReservations.NBT_KEY).contains("pendingReleases"));
        assertAmount(complete ? 0 : 10, first.inventory.getOrDefault(ProtectedAccount.ENERGY, BigNumber.valueOf(0)));
        assertAmount(complete ? 6 : 10, second.inventory.get(ProtectedAccount.ENERGY));
    }

    @Test
    void releaseReferencesShareTheProtectionBudgetAndCannotBeDiscardedByAnOuterRelease() throws Exception {
        var journal = new OreProcessingEnergyReservations();
        var account = new ProtectedAccount();
        account.rejectRelease = true;
        UUID first = null;
        for (int index = 0; index < OreProcessingEnergyReservations.MAX_PENDING; index++) {
            UUID id = journal.prepare(BigNumber.valueOf(1), List.of(account.snapshot()), () -> {});
            if (first == null) first = id;
            assertTrue(journal.apply(id, Action.DEBIT, source -> account, () -> {}).reserved());
            assertEquals(Phase.REFUNDED, journal.apply(id, Action.REFUND, source -> account, () -> {}).phase());
        }
        assertEquals(OreProcessingEnergyReservations.MAX_PENDING, journal.pendingReleases().size());
        assertTrue(journal.protect(first));
        assertTrue(journal.release(first));
        assertFalse(journal.protect(UUID.randomUUID()));
        UUID excess = journal.prepare(BigNumber.valueOf(1), List.of(account.snapshot()), () -> {});
        assertNotNull(excess);
        assertTrue(journal.apply(excess, Action.DEBIT, source -> account, () -> {}).reserved());
        assertEquals(Blocked.RECEIPT_CONFLICT, journal.apply(excess, Action.REFUND, source -> account, () -> {}).blocked());
        assertEquals(OreProcessingInputTransactions.State.DEBITED, account.receipt(excess).state());
        var restored = OreProcessingEnergyReservations.read(binary(save(journal)));
        account.reload();
        assertEquals(OreProcessingEnergyReservations.MAX_PENDING, restored.pendingReleases().size());
        assertFalse(restored.retryReleases(source -> account, () -> {}));
        assertFalse(restored.protect(excess));
        account.rejectRelease = false;
        int beforeRelease = account.releases;
        assertThrows(IllegalStateException.class, () -> restored.retryReleases(source -> account, () -> {
            throw account.failure;
        }));
        assertEquals(beforeRelease, account.releases);
        assertTrue(restored.retryReleases(source -> account, () -> {}));
        assertTrue(restored.pendingReleases().isEmpty());
        assertTrue(restored.protect(excess));
        assertEquals(Blocked.NONE, restored.apply(excess, Action.REFUND, source -> account, () -> {}).blocked());
        assertAmount(10, account.inventory.get(ProtectedAccount.ENERGY));
    }

    @ParameterizedTest
    @ValueSource(strings = {"type", "element", "id_missing", "id_type", "id_length", "id_zero", "id_unknown",
            "duplicate_request", "extra", "accounts_type", "accounts_empty", "account_type", "account_length",
            "account_zero", "account_unknown", "duplicate_account", "account_extra", "skipped_account",
            "overflow", "accounts_overflow", "union_overflow"})
    void malformedReleaseReferencesStayRawAndCannotTriggerSourceAccess(String fault) throws Exception {
        var journal = new OreProcessingEnergyReservations();
        var account = new ProtectedAccount();
        account.rejectRelease = true;
        UUID id = journal.prepare(BigNumber.valueOf(1), List.of(account.snapshot()), () -> {});
        assertTrue(journal.apply(id, Action.DEBIT, source -> account, () -> {}).reserved());
        assertEquals(Phase.COMPLETED, journal.apply(id, Action.COMPLETE, source -> account, () -> {}).phase());
        CompoundTag saved = save(journal);
        CompoundTag encoded = saved.getCompound(OreProcessingEnergyReservations.NBT_KEY);
        ListTag releases = encoded.getList("pendingReleases", Tag.TAG_COMPOUND);
        CompoundTag entry = releases.getCompound(0);
        ListTag accounts = entry.getList("accounts", Tag.TAG_COMPOUND);
        CompoundTag source = accounts.getCompound(0);
        switch (fault) {
            case "type" -> encoded.putString("pendingReleases", "broken");
            case "element" -> {
                ListTag wrong = new ListTag();
                wrong.add(StringTag.valueOf("broken"));
                encoded.put("pendingReleases", wrong);
            }
            case "id_missing" -> entry.remove("id");
            case "id_type" -> entry.putString("id", id.toString());
            case "id_length" -> entry.putIntArray("id", new int[]{1, 2, 3});
            case "id_zero" -> entry.putUUID("id", new UUID(0L, 0L));
            case "id_unknown" -> entry.putUUID("id", UUID.randomUUID());
            case "duplicate_request" -> releases.add(entry.copy());
            case "extra" -> entry.putBoolean("unknown", true);
            case "accounts_type" -> entry.putString("accounts", "broken");
            case "accounts_empty" -> entry.put("accounts", new ListTag());
            case "account_type" -> source.putString("id", account.identity.toString());
            case "account_length" -> source.putIntArray("id", new int[]{1, 2, 3});
            case "account_zero" -> source.putUUID("id", new UUID(0L, 0L));
            case "account_unknown" -> source.putUUID("id", UUID.randomUUID());
            case "duplicate_account" -> accounts.add(source.copy());
            case "account_extra" -> source.putBoolean("unknown", true);
            case "skipped_account" -> {
                CompoundTag reservation = encoded.getList("reservations", Tag.TAG_COMPOUND).getCompound(0);
                reservation.putString("phase", Phase.REFUNDED.name());
                reservation.getList("allocations", Tag.TAG_COMPOUND).getCompound(0)
                        .putString("step", OreProcessingEnergyReservations.Step.SKIPPED.name());
            }
            case "overflow" -> {
                while (releases.size() <= OreProcessingEnergyReservations.MAX_PENDING) {
                    CompoundTag extra = entry.copy();
                    extra.putUUID("id", UUID.randomUUID());
                    releases.add(extra);
                }
            }
            case "accounts_overflow" -> {
                while (accounts.size() <= OreProcessingEnergyReservations.MAX_SOURCES) {
                    CompoundTag extra = new CompoundTag();
                    extra.putUUID("id", UUID.randomUUID());
                    accounts.add(extra);
                }
            }
            case "union_overflow" -> {
                ListTag protectedEntries = new ListTag();
                for (int index = 0; index < OreProcessingEnergyReservations.MAX_PENDING; index++) {
                    CompoundTag extra = new CompoundTag();
                    extra.putUUID("id", UUID.randomUUID());
                    protectedEntries.add(extra);
                }
                encoded.put("protected", protectedEntries);
            }
            default -> throw new AssertionError(fault);
        }
        var restored = OreProcessingEnergyReservations.read(binary(saved));
        assertTrue(restored.pendingReleases().isEmpty());
        assertFalse(restored.retryReleases(original -> { throw new AssertionError("unreadable resolver"); },
                () -> { throw new AssertionError("unreadable notification"); }));
        assertEquals(Blocked.UNREADABLE, restored.apply(id, Action.COMPLETE, original -> account, () -> {}).blocked());
        assertFalse(restored.protect(id));
        assertFalse(restored.release(id));
        assertEquals(saved, save(restored));
        assertEquals(saved, save(OreProcessingEnergyReservations.read(binary(save(restored)))));
    }

    private static CompoundTag save(OreProcessingEnergyReservations journal) {
        var owner = new CompoundTag();
        journal.write(owner);
        return owner;
    }

    private static CompoundTag binary(CompoundTag tag) throws Exception {
        var bytes = new ByteArrayOutputStream();
        NbtIo.write(tag, new DataOutputStream(bytes));
        return NbtIo.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
    }

    private static void assertAmount(long expected, BigNumber actual) {
        assertEquals(0, BigNumber.valueOf(expected).compareTo(actual));
    }

    private static final class Fixture {
        private OreProcessingEnergyReservations journal = new OreProcessingEnergyReservations();
        private MemoryAccount[] sources;
        private final Map<Source, MemoryAccount> active = new LinkedHashMap<>();
        private int notifications;
        private Runnable changed = () -> notifications++;

        private Fixture(long... balances) {
            sources = java.util.Arrays.stream(balances).mapToObj(balance -> new MemoryAccount(BigNumber.valueOf(balance)))
                    .toArray(MemoryAccount[]::new);
            rebind();
        }
        private void rebind() {
            active.clear();
            for (int index = 0; index < sources.length; index++) {
                active.put(new Source(Kind.PORT, ResourceLocation.withDefaultNamespace("overworld"), index,
                        "", sources[index].identity()), sources[index]);
            }
        }
        private List<Snapshot> snapshots() {
            return active.entrySet().stream().map(entry -> new Snapshot(entry.getKey(), CraftingQuantity.from(entry.getValue().balance))).toList();
        }
        private UUID prepare(BigNumber amount) { return journal.prepare(amount, snapshots(), changed); }
        private OreProcessingEnergyReservations.Result apply(UUID id, Action action) { return journal.apply(id, action, active::get, changed); }
        private CompoundTag save() {
            var owner = new CompoundTag();
            journal.write(owner);
            return owner;
        }
        private void reload() throws Exception {
            journal = OreProcessingEnergyReservations.read(binary(save()));
            for (int index = 0; index < sources.length; index++) sources[index] = MemoryAccount.read(binary(sources[index].save()));
            rebind();
        }
    }

    private static final class ProtectedAccount implements Account {
        private static final ResourceLocation ENERGY = ResourceLocation.parse("dysoncubeproject_addon:processing_energy_fe");
        private final UUID identity = UUID.randomUUID();
        private final Map<ResourceLocation, BigNumber> inventory = new LinkedHashMap<>();
        private final RuntimeException failure = new IllegalStateException("source notification failed");
        private OreProcessingInputTransactions journal = new OreProcessingInputTransactions(false);
        private boolean failAfterSettlement;
        private boolean failProtect;
        private boolean failRelease;
        private boolean rejectRelease;
        private int releases;

        private ProtectedAccount() { inventory.put(ENERGY, BigNumber.valueOf(10)); }
        private Snapshot snapshot() {
            return new Snapshot(new Source(Kind.PORT, ResourceLocation.withDefaultNamespace("overworld"), 0L, "", identity),
                    CraftingQuantity.from(inventory.get(ENERGY)));
        }
        @Override public Receipt receipt(UUID transaction) { return journal.get(transaction); }
        @Override public boolean protect(UUID transaction) {
            if (!journal.protect(transaction)) return false;
            if (failProtect) throw failure;
            return true;
        }
        @Override public boolean release(UUID transaction) {
            if (failRelease) throw failure;
            releases++;
            return !rejectRelease && journal.release(transaction);
        }
        @Override public boolean apply(UUID transaction, BigNumber amount, Action action) {
            if (!journal.apply(inventory, transaction, ENERGY, amount, action)) return false;
            if (action != Action.DEBIT && failAfterSettlement) throw failure;
            return true;
        }
        private void reload() throws Exception {
            journal = OreProcessingInputTransactions.load(binary(journal.save()), false);
        }
        private void churn() {
            for (int index = 0; index <= OreProcessingInputTransactions.MAX_FINISHED; index++) {
                UUID unrelated = UUID.randomUUID();
                assertTrue(journal.apply(inventory, unrelated, ENERGY, BigNumber.valueOf(1), Action.DEBIT));
                assertTrue(journal.apply(inventory, unrelated, ENERGY, BigNumber.valueOf(1), Action.REFUND));
            }
        }
    }

    private static final class MemoryAccount implements Account {
        private OreProcessingEnergyTransactions transactions = new OreProcessingEnergyTransactions();
        private BigNumber balance;
        private boolean failAfterApply;

        private MemoryAccount(BigNumber balance) { this.balance = balance.deepCopy(); }
        private UUID identity() { return transactions.identity(); }
        @Override public Receipt receipt(UUID transaction) { return transactions.receipt(transaction); }
        @Override public boolean apply(UUID transaction, BigNumber amount, Action action) {
            var result = transactions.apply(balance, identity(), transaction, amount, action);
            if (!result.accepted()) return false;
            balance = result.remaining();
            if (failAfterApply) throw new IllegalStateException("source notification failed");
            return true;
        }
        private CompoundTag save() {
            var owner = new CompoundTag();
            owner.put("balance", balance.toTag());
            transactions.write(owner);
            return owner;
        }
        private static MemoryAccount read(CompoundTag tag) {
            var account = new MemoryAccount(BigNumber.fromTag(tag.getCompound("balance")));
            account.transactions = OreProcessingEnergyTransactions.read(tag);
            return account;
        }
    }
}
