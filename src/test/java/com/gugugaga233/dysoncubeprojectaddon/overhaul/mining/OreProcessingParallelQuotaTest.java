package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingParallelQuota.Phase;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import sonar.fluxnetworks.api.energy.BigNumber;

class OreProcessingParallelQuotaTest {
    private static final Runnable UNCHANGED = () -> {};

    @Test
    void missingLegacyFieldCreatesAnIdentityWithoutChangingTheOwnerOrAdvancingTheClock() throws Exception {
        CompoundTag owner = new CompoundTag();
        owner.putString("unrelated", "preserved");
        CompoundTag before = owner.copy();
        var quota = OreProcessingParallelQuota.read(owner);
        assertNotNull(quota.identity());
        assertNotEquals(quota.identity(), new OreProcessingParallelQuota().identity());
        assertEquals(before, owner);
        CompoundTag initial = save(quota);
        assertAmount(10, quota.remaining(Long.MAX_VALUE, number(10)));
        assertEquals(initial, save(quota));
        assertNotNull(quota.reserve(5, number(2), number(10), UNCHANGED));
        var restored = roundTrip(quota);
        assertEquals(quota.identity(), restored.identity());
        assertEquals(quota.pending(), restored.pending());
        assertAmount(8, restored.remaining(5, number(10)));
    }

    @Test
    void queriesLeaveStoredUsedAndTheAcceptedTimeUnchanged() {
        var quota = new OreProcessingParallelQuota();
        assertTrue(quota.consumeAutomatic(10, number(3), number(10), UNCHANGED));
        UUID pending = quota.reserve(10, number(4), number(10), UNCHANGED);
        CompoundTag before = save(quota);
        assertAmount(3, quota.remaining(10, number(10)));
        assertAmount(6, quota.remaining(100, number(10)));
        assertAmount(0, quota.remaining(9, number(10)));
        assertEquals(before, save(quota));
        assertTrue(quota.refund(pending, UNCHANGED));
        assertAmount(7, quota.remaining(10, number(10)));
        assertNotNull(quota.reserve(11, number(1), number(10), UNCHANGED));
    }

    @Test
    void reservationsShareOneBudgetAndTerminalStatesAreMutuallyExclusive() {
        var quota = new OreProcessingParallelQuota();
        var notifications = new AtomicInteger();
        UUID first = quota.reserve(10, number(3), number(10), notifications::incrementAndGet);
        UUID second = quota.reserve(10, number(4), number(10), notifications::incrementAndGet);
        assertNotNull(first);
        assertNotNull(second);
        assertNotEquals(first, second);
        assertAmount(3, quota.remaining(10, number(10)));
        assertTrue(quota.complete(first, 10, notifications::incrementAndGet));
        assertAmount(3, quota.remaining(10, number(10)));
        assertTrue(quota.refund(second, notifications::incrementAndGet));
        assertAmount(7, quota.remaining(10, number(10)));
        assertTrue(quota.complete(first, 100, notifications::incrementAndGet));
        assertTrue(quota.refund(second, notifications::incrementAndGet));
        assertEquals(6, notifications.get());
        assertAmount(7, quota.remaining(10, number(10)));
        assertFalse(quota.refund(first, notifications::incrementAndGet));
        assertFalse(quota.complete(second, 10, notifications::incrementAndGet));
        assertEquals(6, notifications.get());
        assertEquals(Phase.COMPLETED, quota.receipt(first).phase());
        assertEquals(Phase.REFUNDED, quota.receipt(second).phase());
    }

    @Test
    void pendingSurvivesTicksAndReloadAndCompletionChargesTheActualCompletionTick() throws Exception {
        var quota = new OreProcessingParallelQuota();
        assertTrue(quota.consumeAutomatic(10, number(3), number(10), UNCHANGED));
        UUID request = quota.reserve(10, number(4), number(10), UNCHANGED);
        var restored = roundTrip(quota);
        assertAmount(3, restored.remaining(10, number(10)));
        assertAmount(6, restored.remaining(11, number(10)));
        assertTrue(restored.complete(request, 11, UNCHANGED));
        assertTrue(restored.pending().isEmpty());
        assertAmount(6, restored.remaining(11, number(10)));
        assertTrue(restored.consumeAutomatic(11, number(6), number(10), UNCHANGED));
        assertAmount(0, restored.remaining(11, number(10)));
        var completed = roundTrip(restored);
        assertAmount(0, completed.remaining(11, number(10)));
        assertTrue(completed.complete(request, 12, UNCHANGED));
        assertAmount(0, completed.remaining(11, number(10)));
        assertAmount(10, completed.remaining(12, number(10)));
    }

    @Test
    void sameTickReloadAndUpgradeChangesDoNotResetUsedAndCapacityDropsDoNotDiscardPending() throws Exception {
        var quota = new OreProcessingParallelQuota();
        assertTrue(quota.consumeAutomatic(40, number(6), number(10), UNCHANGED));
        var restored = roundTrip(quota);
        assertAmount(14, restored.remaining(40, number(20)));
        UUID request = restored.reserve(40, number(14), number(20), UNCHANGED);
        assertNotNull(request);
        assertAmount(0, restored.remaining(40, number(20)));
        assertAmount(0, restored.remaining(41, number(10)));
        assertTrue(restored.complete(request, 41, UNCHANGED));
        var completed = roundTrip(restored);
        assertAmount(6, completed.remaining(41, number(20)));
        assertAmount(0, completed.remaining(41, number(10)));
        assertAmount(20, completed.remaining(42, number(20)));
    }

    @Test
    void backwardsTimeRejectsNewChargesAndCompletionButStillAllowsRefundAndTerminalRetries() {
        var quota = new OreProcessingParallelQuota();
        UUID completed = quota.reserve(20, number(2), number(10), UNCHANGED);
        assertTrue(quota.complete(completed, 20, UNCHANGED));
        UUID pending = quota.reserve(20, number(3), number(10), UNCHANGED);
        CompoundTag before = save(quota);
        var notifications = new AtomicInteger();
        assertAmount(0, quota.remaining(19, number(100)));
        assertNull(quota.reserve(19, number(1), number(100), notifications::incrementAndGet));
        assertFalse(quota.consumeAutomatic(19, number(1), number(100), notifications::incrementAndGet));
        assertFalse(quota.complete(pending, 19, notifications::incrementAndGet));
        assertEquals(before, save(quota));
        assertEquals(0, notifications.get());
        assertTrue(quota.refund(pending, notifications::incrementAndGet));
        assertTrue(quota.complete(completed, 19, notifications::incrementAndGet));
        assertEquals(2, notifications.get());
        assertAmount(8, quota.remaining(20, number(10)));
    }

    @ParameterizedTest
    @ValueSource(longs = {Long.MIN_VALUE, -1L, 0L, Long.MAX_VALUE})
    void firstAcceptedTimeUsesNoSentinelOrArithmeticOnTheClock(long gameTime) throws Exception {
        var quota = new OreProcessingParallelQuota();
        UUID request = quota.reserve(gameTime, number(4), number(10), UNCHANGED);
        assertNotNull(request);
        assertTrue(quota.complete(request, gameTime, UNCHANGED));
        assertAmount(6, roundTrip(quota).remaining(gameTime, number(10)));
    }

    @Test
    void unknownForeignAndNullIdsCannotReconstructAReservationOrChangeItsBudget() {
        var quota = new OreProcessingParallelQuota();
        var foreign = new OreProcessingParallelQuota();
        UUID foreignId = foreign.reserve(10, number(4), number(10), UNCHANGED);
        CompoundTag before = save(quota);
        var notifications = new AtomicInteger();
        for (UUID id : new UUID[]{null, UUID.randomUUID(), foreignId}) {
            assertFalse(quota.complete(id, 100, notifications::incrementAndGet));
            assertFalse(quota.refund(id, notifications::incrementAndGet));
            assertNull(quota.receipt(id));
        }
        assertEquals(0, notifications.get());
        assertEquals(before, save(quota));
        assertNotNull(quota.reserve(5, number(10), number(10), UNCHANGED));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "0.5", "1.5", "11"})
    void invalidOrUnaffordableAmountsDoNotReserveChargeNotifyOrAdvanceTime(String encoded) {
        var quota = new OreProcessingParallelQuota();
        var notifications = new AtomicInteger();
        CompoundTag before = save(quota);
        BigNumber amount = new BigNumber(encoded);
        assertNull(quota.reserve(100, amount, number(10), notifications::incrementAndGet));
        assertFalse(quota.consumeAutomatic(100, amount, number(10), notifications::incrementAndGet));
        assertEquals(before, save(quota));
        assertEquals(0, notifications.get());
        assertNotNull(quota.reserve(5, number(10), number(10), UNCHANGED));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "0.5", "1.5"})
    void invalidOrEmptyCapacityRejectsBothConsumersWithoutMutation(String encoded) {
        var quota = new OreProcessingParallelQuota();
        CompoundTag before = save(quota);
        var notifications = new AtomicInteger();
        BigNumber capacity = new BigNumber(encoded);
        assertAmount(0, quota.remaining(100, capacity));
        assertNull(quota.reserve(100, number(1), capacity, notifications::incrementAndGet));
        assertFalse(quota.consumeAutomatic(100, number(1), capacity, notifications::incrementAndGet));
        assertEquals(before, save(quota));
        assertEquals(0, notifications.get());
    }

    @Test
    void nullAmountsCapacitiesAndCallbacksAreRejectedBeforeAnyMutation() {
        var quota = new OreProcessingParallelQuota();
        CompoundTag before = save(quota);
        assertAmount(0, quota.remaining(10, null));
        assertNull(quota.reserve(10, null, number(10), UNCHANGED));
        assertNull(quota.reserve(10, number(1), null, UNCHANGED));
        assertNull(quota.reserve(10, number(1), number(10), null));
        assertFalse(quota.consumeAutomatic(10, null, number(10), UNCHANGED));
        assertFalse(quota.consumeAutomatic(10, number(1), null, UNCHANGED));
        assertFalse(quota.consumeAutomatic(10, number(1), number(10), null));
        assertEquals(before, save(quota));
        UUID request = quota.reserve(10, number(4), number(10), UNCHANGED);
        CompoundTag reserved = save(quota);
        assertFalse(quota.complete(request, 10, null));
        assertFalse(quota.refund(request, null));
        assertEquals(reserved, save(quota));
    }

    @Test
    void inputsRemainingAndReceiptViewsCannotMutateTheStoredQuota() {
        var quota = new OreProcessingParallelQuota();
        BigNumber amount = number(4);
        BigNumber capacity = number(10);
        UUID request = quota.reserve(10, amount, capacity, UNCHANGED);
        assertAmount(4, amount);
        assertAmount(10, capacity);
        CompoundTag before = save(quota);
        amount.add(number(100));
        capacity.add(number(100));
        quota.remaining(10, number(10)).add(number(100));
        quota.receipt(request).amount().toFluxValue().add(number(100));
        assertThrows(UnsupportedOperationException.class, () -> quota.pending().clear());
        assertEquals(before, save(quota));
        assertAmount(6, quota.remaining(10, number(10)));
    }

    @Test
    void quantitiesBeyondLongAndHugeExponentsStayExactAcrossBothConsumersAndBinaryReload() throws Exception {
        var quota = new OreProcessingParallelQuota();
        BigNumber amount = BigNumber.scientific("1", "100000000000");
        BigNumber capacity = BigNumber.scientific("3", "100000000000");
        UUID request = quota.reserve(10, amount, capacity, UNCHANGED);
        assertNotNull(request);
        assertAmount(BigNumber.scientific("2", "100000000000"), quota.remaining(10, capacity));
        var restored = roundTrip(quota);
        assertEquals(quota.identity(), restored.identity());
        assertEquals(quota.receipt(request), restored.receipt(request));
        assertTrue(restored.complete(request, 11, UNCHANGED));
        assertTrue(restored.consumeAutomatic(11, BigNumber.scientific("2", "100000000000"), capacity, UNCHANGED));
        assertAmount(0, roundTrip(restored).remaining(11, capacity));
        assertAmount(capacity, restored.remaining(12, capacity));
    }

    @Test
    void refundingADominantPendingAmountRecomputesHeldSoAbsorbedSmallRequestsSurvive() throws Exception {
        var quota = new OreProcessingParallelQuota();
        BigNumber huge = BigNumber.scientific("1", "100000000000");
        BigNumber capacity = BigNumber.scientific("3", "100000000000");
        UUID dominant = quota.reserve(10, huge, capacity, UNCHANGED);
        UUID small = quota.reserve(10, number(1), capacity, UNCHANGED);
        assertNotNull(dominant);
        assertNotNull(small);
        var restored = roundTrip(quota);
        assertTrue(restored.refund(dominant, UNCHANGED));
        assertAmount(9, restored.remaining(10, number(10)));
        assertEquals(Phase.PENDING, restored.receipt(small).phase());
        assertTrue(restored.complete(small, 11, UNCHANGED));
        assertAmount(9, restored.remaining(11, number(10)));
    }

    @Test
    void automaticSuccessChargesDirectlyAndRepeatedTicksAndRequestsShareTheSameBudget() throws Exception {
        var quota = new OreProcessingParallelQuota();
        var notifications = new AtomicInteger();
        assertTrue(quota.consumeAutomatic(10, number(4), number(10), notifications::incrementAndGet));
        assertTrue(quota.pending().isEmpty());
        assertEquals(0, save(quota).getCompound(OreProcessingParallelQuota.NBT_KEY)
                .getList("finished", Tag.TAG_COMPOUND).size());
        assertTrue(quota.consumeAutomatic(10, number(4), number(10), notifications::incrementAndGet));
        assertFalse(quota.consumeAutomatic(10, number(4), number(10), notifications::incrementAndGet));
        UUID request = quota.reserve(10, number(2), number(10), notifications::incrementAndGet);
        assertNotNull(request);
        assertFalse(quota.consumeAutomatic(10, number(1), number(10), notifications::incrementAndGet));
        assertTrue(quota.complete(request, 10, notifications::incrementAndGet));
        assertEquals(4, notifications.get());
        var restored = roundTrip(quota);
        assertAmount(0, restored.remaining(10, number(10)));
        assertTrue(restored.consumeAutomatic(11, number(10), number(10), UNCHANGED));
        assertAmount(0, restored.remaining(11, number(10)));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void completedNotificationFailureRetriesInMemoryAndAfterBinaryReloadWithoutChargingAgain(boolean saveBeforeFailure)
            throws Exception {
        var quota = new OreProcessingParallelQuota();
        UUID request = quota.reserve(10, number(4), number(10), UNCHANGED);
        CompoundTag written = new CompoundTag();
        RuntimeException failure = new IllegalStateException("save notification failed");
        assertSame(failure, assertThrows(IllegalStateException.class, () -> quota.complete(request, 11, () -> {
            if (saveBeforeFailure) quota.write(written);
            throw failure;
        })));
        assertEquals(Phase.COMPLETED, quota.receipt(request).phase());
        assertAmount(6, quota.remaining(11, number(10)));
        CompoundTag beforeRetry = save(quota);
        var notifications = new AtomicInteger();
        assertTrue(quota.complete(request, 100, notifications::incrementAndGet));
        assertEquals(beforeRetry, save(quota));
        if (!saveBeforeFailure) quota.write(written);
        var restored = OreProcessingParallelQuota.read(binary(written));
        CompoundTag retried = new CompoundTag();
        assertTrue(restored.complete(request, 9, () -> {
            notifications.incrementAndGet();
            restored.write(retried);
        }));
        assertEquals(2, notifications.get());
        assertEquals(beforeRetry, retried);
        assertAmount(6, restored.remaining(11, number(10)));
        assertFalse(restored.refund(request, notifications::incrementAndGet));
        assertEquals(2, notifications.get());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void refundedNotificationFailureRetriesAfterReloadWithoutRestoringOldUsedOrPermittingCompletion(boolean saveBeforeFailure)
            throws Exception {
        var quota = new OreProcessingParallelQuota();
        assertTrue(quota.consumeAutomatic(10, number(3), number(10), UNCHANGED));
        UUID request = quota.reserve(10, number(4), number(10), UNCHANGED);
        CompoundTag written = new CompoundTag();
        RuntimeException failure = new IllegalStateException("save notification failed");
        assertSame(failure, assertThrows(IllegalStateException.class, () -> quota.refund(request, () -> {
            if (saveBeforeFailure) quota.write(written);
            throw failure;
        })));
        assertAmount(7, quota.remaining(10, number(10)));
        CompoundTag beforeRetry = save(quota);
        var notifications = new AtomicInteger();
        assertTrue(quota.refund(request, notifications::incrementAndGet));
        assertEquals(beforeRetry, save(quota));
        if (!saveBeforeFailure) quota.write(written);
        var restored = OreProcessingParallelQuota.read(binary(written));
        CompoundTag retried = new CompoundTag();
        assertTrue(restored.refund(request, () -> {
            notifications.incrementAndGet();
            restored.write(retried);
        }));
        assertEquals(2, notifications.get());
        assertEquals(beforeRetry, retried);
        assertAmount(7, restored.remaining(10, number(10)));
        assertFalse(restored.complete(request, 11, notifications::incrementAndGet));
        assertEquals(2, notifications.get());
    }

    @Test
    void failedReservationNotificationLeavesAnOwnedPendingReceiptAvailableForRecovery() throws Exception {
        var quota = new OreProcessingParallelQuota();
        UUID request = UUID.randomUUID();
        CompoundTag written = new CompoundTag();
        RuntimeException failure = new IllegalStateException("save notification failed");
        assertSame(failure, assertThrows(IllegalStateException.class,
                () -> quota.reserve(request, 10, number(4), number(10), () -> {
                    quota.write(written);
                    throw failure;
                })));
        assertEquals(1, quota.pending().size());
        assertEquals(request, quota.pending().get(0).id());
        assertAmount(6, quota.remaining(10, number(10)));
        var restored = OreProcessingParallelQuota.read(binary(written));
        assertEquals(quota.pending(), restored.pending());
        var notifications = new AtomicInteger();
        assertTrue(restored.reserve(request, 10, number(4), number(10), notifications::incrementAndGet));
        assertEquals(1, notifications.get());
        assertEquals(1, restored.pending().size());
        assertAmount(6, restored.remaining(10, number(10)));
        assertTrue(restored.refund(request, UNCHANGED));
        assertTrue(restored.refund(request, UNCHANGED));
        assertAmount(10, restored.remaining(10, number(10)));
        assertFalse(restored.complete(request, 11, UNCHANGED));
    }

    @Test
    void knownIdsRejectConflictingAmountsAndFinishedReplaysButAllowPendingSaveRetries() throws Exception {
        var quota = new OreProcessingParallelQuota();
        UUID request = UUID.randomUUID();
        var notifications = new AtomicInteger();
        assertFalse(quota.reserve(null, 10, number(4), number(10), notifications::incrementAndGet));
        assertTrue(quota.reserve(request, 10, number(4), number(10), notifications::incrementAndGet));
        assertFalse(quota.reserve(request, 10, number(3), number(10), notifications::incrementAndGet));
        assertEquals(1, notifications.get());
        assertTrue(quota.reserve(request, 9, number(4), number(1), notifications::incrementAndGet));
        assertEquals(2, notifications.get());
        assertAmount(6, quota.remaining(10, number(10)));
        assertTrue(quota.complete(request, 10, UNCHANGED));
        var completed = roundTrip(quota);
        assertFalse(completed.reserve(request, 11, number(4), number(10), notifications::incrementAndGet));
        assertEquals(2, notifications.get());
        UUID refund = UUID.randomUUID();
        assertTrue(completed.reserve(refund, 11, number(4), number(10), UNCHANGED));
        assertTrue(completed.refund(refund, UNCHANGED));
        assertFalse(roundTrip(completed).reserve(refund, 11, number(4), number(10), UNCHANGED));
    }

    @Test
    void failedAutomaticNotificationKeepsTheChargeWithoutCreatingAnUnownedPendingRequest() throws Exception {
        var quota = new OreProcessingParallelQuota();
        CompoundTag written = new CompoundTag();
        RuntimeException failure = new IllegalStateException("save notification failed");
        assertSame(failure, assertThrows(IllegalStateException.class,
                () -> quota.consumeAutomatic(10, number(10), number(10), () -> {
                    quota.write(written);
                    throw failure;
                })));
        assertTrue(quota.pending().isEmpty());
        assertAmount(0, quota.remaining(10, number(10)));
        var restored = OreProcessingParallelQuota.read(binary(written));
        assertAmount(0, restored.remaining(10, number(10)));
        var notifications = new AtomicInteger();
        assertFalse(restored.consumeAutomatic(10, number(10), number(10), notifications::incrementAndGet));
        assertEquals(0, notifications.get());
        assertTrue(restored.pending().isEmpty());
    }

    @Test
    void pendingLimitRejectsAnotherReservationWithoutDroppingExistingRequestsOrBlockingAutomaticCapacity() throws Exception {
        var quota = new OreProcessingParallelQuota();
        UUID first = null;
        for (int index = 0; index < OreProcessingParallelQuota.MAX_PENDING; index++) {
            UUID request = quota.reserve(10, number(1), number(4096), UNCHANGED);
            assertNotNull(request);
            if (index == 0) first = request;
        }
        var restored = roundTrip(quota);
        assertEquals(OreProcessingParallelQuota.MAX_PENDING, restored.pending().size());
        assertNotNull(restored.receipt(first));
        CompoundTag before = save(restored);
        assertNull(restored.reserve(11, number(1), number(4096), UNCHANGED));
        assertEquals(before, save(restored));
        assertTrue(restored.consumeAutomatic(10, number(1), number(4096), UNCHANGED));
        assertAmount(3071, restored.remaining(10, number(4096)));
        assertTrue(restored.refund(first, UNCHANGED));
        assertNotNull(restored.reserve(10, number(1), number(4096), UNCHANGED));
        assertEquals(OreProcessingParallelQuota.MAX_PENDING, restored.pending().size());
    }

    @Test
    void finishedHistoryUsesSettlementOrderAndDoesNotTrimPendingOrRefreshOrderForRetries() throws Exception {
        var quota = new OreProcessingParallelQuota();
        UUID oldPending = quota.reserve(10, number(1), number(10), UNCHANGED);
        UUID survivingPending = quota.reserve(10, number(1), number(10), UNCHANGED);
        UUID oldestFinished = null;
        UUID latestFinished = null;
        for (int index = 0; index <= OreProcessingParallelQuota.MAX_FINISHED; index++) {
            UUID request = quota.reserve(10, number(1), number(10), UNCHANGED);
            assertNotNull(request);
            assertTrue(quota.refund(request, UNCHANGED));
            if (index == 0) oldestFinished = request;
            if (index == 1) assertTrue(quota.refund(oldestFinished, UNCHANGED));
            latestFinished = request;
        }
        var restored = roundTrip(quota);
        assertNull(restored.receipt(oldestFinished));
        assertNotNull(restored.receipt(latestFinished));
        assertEquals(2, restored.pending().size());
        assertFalse(restored.refund(oldestFinished, UNCHANGED));
        assertFalse(restored.complete(oldestFinished, 10, UNCHANGED));
        assertTrue(restored.complete(oldPending, 10, UNCHANGED));
        assertEquals(Phase.COMPLETED, restored.receipt(oldPending).phase());
        assertEquals(Phase.PENDING, restored.receipt(survivingPending).phase());
        ListTag finished = save(restored).getCompound(OreProcessingParallelQuota.NBT_KEY)
                .getList("finished", Tag.TAG_COMPOUND);
        assertEquals(OreProcessingParallelQuota.MAX_FINISHED, finished.size());
        assertEquals(oldPending, finished.getCompound(finished.size() - 1).getUUID("id"));
        assertAmount(8, restored.remaining(10, number(10)));
        assertTrue(restored.refund(survivingPending, UNCHANGED));
        assertAmount(9, restored.remaining(10, number(10)));
    }

    @Test
    void strictAmountsAcceptSupportedLegacyNumericEncodingsWithoutRequiringIdenticalFormatting() throws Exception {
        var quota = new OreProcessingParallelQuota();
        assertTrue(quota.consumeAutomatic(10, number(5), number(20), UNCHANGED));
        UUID request = quota.reserve(10, number(3), number(20), UNCHANGED);
        CompoundTag owner = save(quota);
        CompoundTag tag = owner.getCompound(OreProcessingParallelQuota.NBT_KEY);
        CompoundTag amount = tag.getList("pending", Tag.TAG_COMPOUND).getCompound(0).getCompound("amount");
        amount.putString("coefficient", "3.00");
        for (CompoundTag encoded : new CompoundTag[]{tag.getCompound("used"), amount}) {
            for (String key : new String[]{"mCount", "kCount", "digitsCount", "maxCounterCount", "maxPlus1Count", "maxPlus2Count"}) {
                encoded.remove(key);
            }
        }
        var restored = OreProcessingParallelQuota.read(binary(owner));
        assertEquals(quota.identity(), restored.identity());
        assertEquals(quota.receipt(request), restored.receipt(request));
        assertAmount(12, restored.remaining(10, number(20)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"empty", "type", "versionMissing", "versionType", "versionFuture", "extra",
            "identityMissing", "identityType", "identityZero", "periodMissing", "periodType", "periodFlag", "clockMissing", "clockType",
            "usedMissing", "usedType", "usedEmpty", "usedNegative", "usedFractional", "usedUnknown", "usedBrokenCount",
            "pendingMissing", "pendingType", "pendingElementType", "finishedMissing", "finishedType", "finishedElementType",
            "entryEmpty", "entryExtra", "idMissing", "idType", "idZero", "amountMissing", "amountEmpty", "amountZero",
            "amountNegative", "amountFractional", "amountUnknown", "amountBrokenCount", "phaseMissing", "phaseUnknown",
            "pendingFinishedPhase", "finishedPendingPhase", "duplicatePending", "duplicateFinished", "duplicateAcross",
            "pendingOverflow", "finishedOverflow", "uninitializedWithActivity"})
    void badUnknownAndExplicitlyEmptyLogsRemainRawAndDisableEveryOperation(String fault) throws Exception {
        var original = new OreProcessingParallelQuota();
        UUID pendingId = original.reserve(10, number(4), number(20), UNCHANGED);
        UUID completedId = original.reserve(10, number(3), number(20), UNCHANGED);
        assertTrue(original.complete(completedId, 10, UNCHANGED));
        UUID refundedId = original.reserve(10, number(2), number(20), UNCHANGED);
        assertTrue(original.refund(refundedId, UNCHANGED));
        CompoundTag owner = save(original);
        owner.putString("unrelated", "preserved");
        CompoundTag tag = owner.getCompound(OreProcessingParallelQuota.NBT_KEY);
        ListTag pending = tag.getList("pending", Tag.TAG_COMPOUND);
        ListTag finished = tag.getList("finished", Tag.TAG_COMPOUND);
        CompoundTag entry = pending.getCompound(0);
        switch (fault) {
            case "empty" -> owner.put(OreProcessingParallelQuota.NBT_KEY, new CompoundTag());
            case "type" -> owner.putString(OreProcessingParallelQuota.NBT_KEY, "unknown format");
            case "versionMissing" -> tag.remove("version");
            case "versionType" -> tag.putString("version", "1");
            case "versionFuture" -> tag.putInt("version", 2);
            case "extra" -> tag.putBoolean("unknown", true);
            case "identityMissing" -> tag.remove("identity");
            case "identityType" -> tag.putString("identity", original.identity().toString());
            case "identityZero" -> tag.putUUID("identity", new UUID(0L, 0L));
            case "periodMissing" -> tag.remove("hasPeriod");
            case "periodType" -> tag.putInt("hasPeriod", 1);
            case "periodFlag" -> tag.putByte("hasPeriod", (byte) 2);
            case "clockMissing" -> tag.remove("gameTime");
            case "clockType" -> tag.putInt("gameTime", 10);
            case "usedMissing" -> tag.remove("used");
            case "usedType" -> tag.putString("used", "3");
            case "usedEmpty" -> tag.put("used", new CompoundTag());
            case "usedNegative" -> tag.getCompound("used").putString("coefficient", "-3");
            case "usedFractional" -> tag.put("used", new BigNumber("0.5").toTag());
            case "usedUnknown" -> tag.getCompound("used").putBoolean("unknown", true);
            case "usedBrokenCount" -> tag.getCompound("used").putInt("mCount", 1);
            case "pendingMissing" -> tag.remove("pending");
            case "pendingType" -> tag.put("pending", new CompoundTag());
            case "pendingElementType" -> tag.put("pending", strings());
            case "finishedMissing" -> tag.remove("finished");
            case "finishedType" -> tag.put("finished", new CompoundTag());
            case "finishedElementType" -> tag.put("finished", strings());
            case "entryEmpty" -> pending.set(0, new CompoundTag());
            case "entryExtra" -> entry.putBoolean("unknown", true);
            case "idMissing" -> entry.remove("id");
            case "idType" -> entry.putString("id", pendingId.toString());
            case "idZero" -> entry.putUUID("id", new UUID(0L, 0L));
            case "amountMissing" -> entry.remove("amount");
            case "amountEmpty" -> entry.put("amount", new CompoundTag());
            case "amountZero" -> entry.put("amount", number(0).toTag());
            case "amountNegative" -> entry.getCompound("amount").putString("coefficient", "-4");
            case "amountFractional" -> entry.put("amount", new BigNumber("0.5").toTag());
            case "amountUnknown" -> entry.getCompound("amount").putBoolean("unknown", true);
            case "amountBrokenCount" -> entry.getCompound("amount").putInt("mCount", 1);
            case "phaseMissing" -> entry.remove("phase");
            case "phaseUnknown" -> entry.putString("phase", "FUTURE_PHASE");
            case "pendingFinishedPhase" -> entry.putString("phase", Phase.COMPLETED.name());
            case "finishedPendingPhase" -> finished.getCompound(0).putString("phase", Phase.PENDING.name());
            case "duplicatePending" -> pending.add(entry.copy());
            case "duplicateFinished" -> finished.add(finished.getCompound(0).copy());
            case "duplicateAcross" -> finished.getCompound(0).putUUID("id", pendingId);
            case "pendingOverflow" -> {
                while (pending.size() <= OreProcessingParallelQuota.MAX_PENDING) {
                    CompoundTag extraEntry = entry.copy();
                    extraEntry.putUUID("id", UUID.randomUUID());
                    pending.add(extraEntry);
                }
            }
            case "finishedOverflow" -> {
                while (finished.size() <= OreProcessingParallelQuota.MAX_FINISHED) {
                    CompoundTag extraEntry = finished.getCompound(0).copy();
                    extraEntry.putUUID("id", UUID.randomUUID());
                    finished.add(extraEntry);
                }
            }
            case "uninitializedWithActivity" -> tag.putBoolean("hasPeriod", false);
            default -> throw new AssertionError(fault);
        }
        owner = binary(owner);
        var restored = OreProcessingParallelQuota.read(owner);
        assertNull(restored.identity());
        assertTrue(restored.pending().isEmpty());
        var notifications = new AtomicInteger();
        assertAmount(0, restored.remaining(10, number(100)));
        assertAmount(0, restored.remaining(100, number(100)));
        assertNull(restored.reserve(100, number(1), number(100), notifications::incrementAndGet));
        assertFalse(restored.consumeAutomatic(100, number(1), number(100), notifications::incrementAndGet));
        for (UUID id : new UUID[]{pendingId, completedId, refundedId, UUID.randomUUID()}) {
            assertNull(restored.receipt(id));
            assertFalse(restored.complete(id, 100, notifications::incrementAndGet));
            assertFalse(restored.refund(id, notifications::incrementAndGet));
        }
        assertEquals(0, notifications.get());
        CompoundTag saved = owner.copy();
        saved.remove(OreProcessingParallelQuota.NBT_KEY);
        restored.write(saved);
        assertEquals(owner, saved);
        var twice = OreProcessingParallelQuota.read(binary(saved));
        assertNull(twice.identity());
        CompoundTag savedAgain = saved.copy();
        twice.write(savedAgain);
        assertEquals(owner, savedAgain);
    }

    @Test
    void unreadableRawTagIsCopiedOnReadAndEveryWrite() {
        CompoundTag owner = new CompoundTag();
        CompoundTag raw = new CompoundTag();
        raw.putString("future", "must survive");
        owner.put(OreProcessingParallelQuota.NBT_KEY, raw);
        CompoundTag expected = owner.copy();
        var quota = OreProcessingParallelQuota.read(owner);
        raw.putString("future", "mutated input");
        CompoundTag first = save(quota);
        assertEquals(expected, first);
        first.getCompound(OreProcessingParallelQuota.NBT_KEY).putString("future", "mutated output");
        assertEquals(expected, save(quota));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void protectedSettlementSurvivesFailedNotificationAndHistoryUntilReleased(boolean complete) throws Exception {
        var quota = new OreProcessingParallelQuota();
        UUID id = UUID.randomUUID();
        UUID pendingId = quota.reserve(10, number(1), number(10_000), UNCHANGED);
        assertTrue(quota.reserve(id, 10, number(1), number(10_000), UNCHANGED));
        assertTrue(quota.protect(id));
        RuntimeException failure = new IllegalStateException("owner notification failed");
        Runnable failing = () -> { throw failure; };
        assertSame(failure, assertThrows(IllegalStateException.class, () -> {
            if (complete) quota.complete(id, 10, failing);
            else quota.refund(id, failing);
        }));
        var restored = roundTrip(quota);
        for (int index = 0; index <= OreProcessingParallelQuota.MAX_FINISHED; index++) {
            UUID unrelated = restored.reserve(10, number(1), number(10_000), UNCHANGED);
            assertNotNull(unrelated);
            assertTrue(restored.refund(unrelated, UNCHANGED));
        }
        var afterHistory = roundTrip(restored);
        assertEquals(complete ? Phase.COMPLETED : Phase.REFUNDED, afterHistory.receipt(id).phase());
        assertEquals(Phase.PENDING, afterHistory.receipt(pendingId).phase());
        assertTrue(complete ? afterHistory.complete(id, 10, UNCHANGED) : afterHistory.refund(id, UNCHANGED));
        assertFalse(complete ? afterHistory.refund(id, UNCHANGED) : afterHistory.complete(id, 10, UNCHANGED));
        assertAmount(complete ? 9998 : 9999, afterHistory.remaining(10, number(10_000)));
        assertEquals(OreProcessingParallelQuota.MAX_FINISHED + 1, save(afterHistory)
                .getCompound(OreProcessingParallelQuota.NBT_KEY).getList("finished", Tag.TAG_COMPOUND).size());
        assertTrue(afterHistory.release(id));
        assertTrue(afterHistory.release(id));
        assertNull(afterHistory.receipt(id));
        assertFalse(save(afterHistory).getCompound(OreProcessingParallelQuota.NBT_KEY).contains("protected"));
        assertEquals(Phase.PENDING, roundTrip(afterHistory).receipt(pendingId).phase());
    }

    @Test
    void protectionBeforeReservationPersistsWithoutInitializingTheClockOrChangingLegacyFields() throws Exception {
        var quota = new OreProcessingParallelQuota();
        CompoundTag legacy = save(quota);
        UUID id = UUID.randomUUID();
        assertTrue(quota.protect(id));
        assertTrue(quota.protect(id));
        var restored = roundTrip(quota);
        assertEquals(quota.identity(), restored.identity());
        assertNull(restored.receipt(id));
        assertFalse(save(restored).getCompound(OreProcessingParallelQuota.NBT_KEY).getBoolean("hasPeriod"));
        assertTrue(restored.reserve(id, 10, number(1), number(10), UNCHANGED));
        assertTrue(restored.release(id));
        assertEquals(Phase.PENDING, restored.receipt(id).phase());
        assertTrue(restored.protect(id));
        assertTrue(restored.complete(id, 10, UNCHANGED));
        assertEquals(1, save(restored).getCompound(OreProcessingParallelQuota.NBT_KEY)
                .getList("protected", Tag.TAG_COMPOUND).size());
        assertTrue(quota.release(id));
        assertEquals(legacy, save(quota));
    }

    @Test
    void boundedProtectionsPermitAllThreeReceiptBudgetsWithoutAllowingOverflowOnReload() throws Exception {
        var quota = new OreProcessingParallelQuota();
        UUID first = null;
        for (int index = 0; index < OreProcessingParallelQuota.MAX_PENDING; index++) {
            UUID id = quota.reserve(10, number(1), number(10_000), UNCHANGED);
            if (first == null) first = id;
            assertTrue(quota.complete(id, 10, UNCHANGED));
            assertTrue(quota.protect(id));
        }
        assertTrue(quota.protect(first));
        UUID excess = UUID.randomUUID();
        assertFalse(quota.protect(excess));
        for (int index = 0; index < OreProcessingParallelQuota.MAX_FINISHED; index++) {
            UUID id = quota.reserve(10, number(1), number(10_000), UNCHANGED);
            assertTrue(quota.complete(id, 10, UNCHANGED));
        }
        for (int index = 0; index < OreProcessingParallelQuota.MAX_PENDING; index++) {
            assertNotNull(quota.reserve(10, number(1), number(10_000), UNCHANGED));
        }
        var restored = roundTrip(quota);
        CompoundTag saved = save(restored);
        CompoundTag encoded = saved.getCompound(OreProcessingParallelQuota.NBT_KEY);
        assertEquals(2048, encoded.getList("finished", Tag.TAG_COMPOUND).size());
        assertEquals(1024, restored.pending().size());
        assertFalse(restored.protect(excess));
        assertFalse(restored.reserve(excess, 10, number(1), number(10_000), UNCHANGED));
        CompoundTag missingProtection = saved.copy();
        missingProtection.getCompound(OreProcessingParallelQuota.NBT_KEY).getList("protected", Tag.TAG_COMPOUND).remove(0);
        var isolated = OreProcessingParallelQuota.read(binary(missingProtection));
        assertNull(isolated.identity());
        assertEquals(missingProtection, save(isolated));
        assertTrue(restored.release(first));
        assertNull(restored.receipt(first));
        assertTrue(restored.protect(excess));
        assertEquals(2047, save(restored).getCompound(OreProcessingParallelQuota.NBT_KEY)
                .getList("finished", Tag.TAG_COMPOUND).size());
    }

    @ParameterizedTest
    @ValueSource(strings = {"type", "element", "id_missing", "id_type", "id_length", "zero", "duplicate", "extra", "overflow"})
    void malformedProtectionRemainsRawAndDisablesTheWholeQuota(String fault) throws Exception {
        var quota = new OreProcessingParallelQuota();
        UUID id = quota.reserve(10, number(1), number(10), UNCHANGED);
        assertTrue(quota.protect(id));
        CompoundTag saved = save(quota);
        CompoundTag encoded = saved.getCompound(OreProcessingParallelQuota.NBT_KEY);
        ListTag protectedEntries = encoded.getList("protected", Tag.TAG_COMPOUND);
        CompoundTag entry = protectedEntries.getCompound(0);
        switch (fault) {
            case "type" -> encoded.putString("protected", "broken");
            case "element" -> encoded.put("protected", strings());
            case "id_missing" -> entry.remove("id");
            case "id_type" -> entry.putString("id", id.toString());
            case "id_length" -> entry.putIntArray("id", new int[]{1, 2, 3});
            case "zero" -> entry.putUUID("id", new UUID(0L, 0L));
            case "duplicate" -> protectedEntries.add(entry.copy());
            case "extra" -> entry.putBoolean("unknown", true);
            case "overflow" -> {
                while (protectedEntries.size() <= OreProcessingParallelQuota.MAX_PENDING) {
                    CompoundTag extra = new CompoundTag();
                    extra.putUUID("id", UUID.randomUUID());
                    protectedEntries.add(extra);
                }
            }
            default -> throw new AssertionError(fault);
        }
        CompoundTag raw = binary(saved);
        var restored = OreProcessingParallelQuota.read(raw);
        raw.getCompound(OreProcessingParallelQuota.NBT_KEY).putString("mutated", "caller input");
        assertNull(restored.identity());
        assertFalse(restored.protect(id));
        assertFalse(restored.release(id));
        assertFalse(restored.reserve(id, 10, number(1), number(10), UNCHANGED));
        assertFalse(restored.complete(id, 10, UNCHANGED));
        assertFalse(restored.refund(id, UNCHANGED));
        assertAmount(0, restored.remaining(10, number(10)));
        assertEquals(saved, save(restored));
        CompoundTag firstWrite = save(restored);
        firstWrite.getCompound(OreProcessingParallelQuota.NBT_KEY).putString("mutated", "caller output");
        assertEquals(saved, save(OreProcessingParallelQuota.read(binary(save(restored)))));
    }

    @Test
    void nullAndZeroIdsCannotProtectReleaseReserveOrSettle() {
        var quota = new OreProcessingParallelQuota();
        CompoundTag before = save(quota);
        for (UUID id : new UUID[]{null, new UUID(0L, 0L)}) {
            assertFalse(quota.protect(id));
            assertFalse(quota.release(id));
            assertFalse(quota.reserve(id, 10, number(1), number(10), UNCHANGED));
            assertFalse(quota.complete(id, 10, UNCHANGED));
            assertFalse(quota.refund(id, UNCHANGED));
        }
        assertTrue(quota.release(UUID.randomUUID()));
        assertEquals(before, save(quota));
    }

    private static BigNumber number(long amount) {
        return BigNumber.valueOf(amount);
    }

    private static ListTag strings() {
        ListTag entries = new ListTag();
        entries.add(StringTag.valueOf("unrecognized"));
        return entries;
    }

    private static CompoundTag save(OreProcessingParallelQuota quota) {
        CompoundTag owner = new CompoundTag();
        quota.write(owner);
        return owner;
    }

    private static OreProcessingParallelQuota roundTrip(OreProcessingParallelQuota quota) throws Exception {
        return OreProcessingParallelQuota.read(binary(save(quota)));
    }

    private static CompoundTag binary(CompoundTag tag) throws Exception {
        var bytes = new ByteArrayOutputStream();
        NbtIo.write(tag, new DataOutputStream(bytes));
        return NbtIo.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
    }

    private static void assertAmount(long expected, BigNumber actual) {
        assertAmount(number(expected), actual);
    }

    private static void assertAmount(BigNumber expected, BigNumber actual) {
        assertEquals(0, expected.compareTo(actual));
    }
}
