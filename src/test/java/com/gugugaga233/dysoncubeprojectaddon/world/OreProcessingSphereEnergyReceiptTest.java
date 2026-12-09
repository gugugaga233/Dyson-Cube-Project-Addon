package com.gugugaga233.dysoncubeprojectaddon.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingEnergyTransactions;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.BigNumberNbt;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingInputTransactions.Action;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingInputTransactions.State;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.StringTag;
import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.BigNumber;

class OreProcessingSphereEnergyReceiptTest {
    @Test
    void reloadPreservesTheReceiptAndRefundDoesNotUndoUnrelatedEnergyUse() {
        var sphere = sphere(BigNumber.valueOf(100));
        UUID account = sphere.processingEnergyAccountId();
        UUID transaction = UUID.randomUUID();
        assertTrue(sphere.applyProcessingEnergy(account, transaction, BigNumber.valueOf(30), Action.DEBIT));
        assertAmount(70, sphere.getStoredEnergy());
        assertAmount(0, sphere.getLastConsumedEnergy());
        assertTrue(sphere.applyProcessingEnergy(account, transaction, BigNumber.valueOf(30), Action.DEBIT));
        assertAmount(0, sphere.getLastConsumedEnergy());
        assertAmount(10, sphere.extractEnergy(BigNumber.valueOf(10), false));
        var restored = new DysonSphereStructure();
        restored.deserializeNBT(null, sphere.serializeNBT(null));
        assertEquals(account, restored.processingEnergyAccountId());
        assertTrue(restored.applyProcessingEnergy(account, transaction, BigNumber.valueOf(30), Action.REFUND));
        assertTrue(restored.applyProcessingEnergy(account, transaction, BigNumber.valueOf(30), Action.REFUND));
        assertAmount(90, restored.getStoredEnergy());
        assertAmount(10, restored.getLastConsumedEnergy());
        assertEquals(State.REFUNDED, restored.processingEnergyReceipt(account, transaction).state());
    }

    @Test
    void anAbsorbedDebitIsStillAnAcceptedSingleChargeWithoutLongNarrowing() {
        BigNumber huge = BigNumber.scientific("3", "100000000000");
        var sphere = sphere(huge);
        UUID account = sphere.processingEnergyAccountId();
        UUID transaction = UUID.randomUUID();
        assertTrue(sphere.applyProcessingEnergy(account, transaction, BigNumber.valueOf(1), Action.DEBIT));
        assertEquals(0, huge.compareTo(sphere.getStoredEnergy()));
        assertTrue(sphere.applyProcessingEnergy(account, transaction, BigNumber.valueOf(1), Action.COMPLETE));
        sphere.resetLastConsumedEnergy();
        assertTrue(sphere.applyProcessingEnergy(account, transaction, BigNumber.valueOf(1), Action.DEBIT));
        assertAmount(0, sphere.getLastConsumedEnergy());
        assertFalse(sphere.applyProcessingEnergy(account, transaction, BigNumber.valueOf(1), Action.REFUND));
    }

    @Test
    void replacingASphereAtTheSameKeyNeverRefundsTheReplacement() {
        var data = new DysonSphereProgressSavedData();
        data.getSpheres().put("selected", sphere(BigNumber.valueOf(100)));
        UUID account = data.processingEnergyAccountId("selected");
        UUID transaction = UUID.randomUUID();
        assertTrue(data.applyProcessingEnergy("selected", account, transaction, BigNumber.valueOf(30), Action.DEBIT));
        var replacement = sphere(BigNumber.valueOf(200));
        data.getSpheres().put("selected", replacement);
        data.setDirty(false);
        for (Action action : Action.values()) {
            assertFalse(data.applyProcessingEnergy("selected", account, transaction, BigNumber.valueOf(30), action));
        }
        assertNull(data.processingEnergyReceipt("selected", account, transaction));
        assertNull(data.processingEnergyAccountId("missing"));
        assertAmount(200, replacement.getStoredEnergy());
        assertFalse(data.isDirty());
        assertEquals(1, data.getSpheres().size());
    }

    @Test
    void receiptsAreServerPersistentButExcludedFromBothClientSnapshotVariants() {
        var data = new DysonSphereProgressSavedData();
        data.getSpheres().put("first", sphere(BigNumber.valueOf(100)));
        data.getSpheres().put("second", sphere(BigNumber.valueOf(200)));
        UUID account = data.processingEnergyAccountId("first");
        UUID transaction = UUID.randomUUID();
        assertTrue(data.applyProcessingEnergy("first", account, transaction, BigNumber.valueOf(30), Action.DEBIT));
        CompoundTag persistent = data.save(new CompoundTag(), null);
        var restored = DysonSphereProgressSavedData.load(null, persistent);
        assertEquals(account, restored.processingEnergyAccountId("first"));
        assertEquals(State.DEBITED, restored.processingEnergyReceipt("first", account, transaction).state());
        for (CompoundTag client : new CompoundTag[]{data.saveForClientSync(new CompoundTag(), null),
                data.saveForClientSync(new CompoundTag(), null, "first")}) {
            CompoundTag spheres = client.getCompound("spheres");
            for (String key : spheres.getAllKeys()) {
                assertFalse(spheres.getCompound(key).contains(OreProcessingEnergyTransactions.NBT_KEY));
            }
        }
        assertTrue(data.save(new CompoundTag(), null).getCompound("spheres").getCompound("first")
                .contains(OreProcessingEnergyTransactions.NBT_KEY));
    }

    @Test
    void dirtyNotificationFailureKeepsTheDebitAndCanBeRetriedWithoutChargingTwice() {
        var data = new FailingData();
        var sphere = sphere(BigNumber.valueOf(100));
        data.getSpheres().put("selected", sphere);
        UUID account = sphere.processingEnergyAccountId();
        UUID transaction = UUID.randomUUID();
        data.fail = true;
        assertThrows(IllegalStateException.class, () -> data.applyProcessingEnergy("selected", account, transaction,
                BigNumber.valueOf(30), Action.DEBIT));
        assertAmount(70, sphere.getStoredEnergy());
        assertEquals(State.DEBITED, sphere.processingEnergyReceipt(account, transaction).state());
        data.fail = false;
        assertTrue(data.applyProcessingEnergy("selected", account, transaction, BigNumber.valueOf(30), Action.DEBIT));
        assertTrue(data.isDirty());
        assertAmount(70, sphere.getStoredEnergy());
        assertAmount(0, sphere.getLastConsumedEnergy());
    }

    @Test
    void aBadJournalCannotReplaceAValidEnergyBalanceWithEmptyData() {
        var sphere = sphere(BigNumber.valueOf(100));
        CompoundTag encoded = sphere.serializeNBT(null);
        encoded.put(OreProcessingEnergyTransactions.NBT_KEY, StringTag.valueOf("unknown account"));
        var restored = new DysonSphereStructure();
        restored.deserializeNBT(null, encoded);
        assertNull(restored.processingEnergyAccountId());
        assertFalse(restored.applyProcessingEnergy(UUID.randomUUID(), UUID.randomUUID(), BigNumber.valueOf(30), Action.DEBIT));
        assertAmount(100, restored.getStoredEnergy());
        assertAmount(7, restored.extractEnergy(BigNumber.valueOf(7), false));
        CompoundTag saved = restored.serializeNBT(null);
        assertEquals(encoded.get(OreProcessingEnergyTransactions.NBT_KEY), saved.get(OreProcessingEnergyTransactions.NBT_KEY));
        assertAmount(93, BigNumber.fromTag(saved.getCompound("storedEnergy")));
    }

    @Test
    void aRefundInALaterPeriodCannotEraseUnrelatedConsumption() {
        var sphere = sphere(BigNumber.valueOf(100));
        UUID account = sphere.processingEnergyAccountId();
        UUID transaction = UUID.randomUUID();
        assertTrue(sphere.applyProcessingEnergy(account, transaction, BigNumber.valueOf(30), Action.DEBIT));
        sphere.resetLastConsumedEnergy();
        assertAmount(10, sphere.extractEnergy(BigNumber.valueOf(10), false));
        assertTrue(sphere.applyProcessingEnergy(account, transaction, BigNumber.valueOf(30), Action.REFUND));
        assertAmount(90, sphere.getStoredEnergy());
        assertAmount(10, sphere.getLastConsumedEnergy());
    }

    @Test
    void completionRecordsTheFinalConsumptionOnceInItsActualPeriodAcrossReload() {
        var data = new FailingData();
        var sphere = sphere(BigNumber.valueOf(100));
        data.getSpheres().put("selected", sphere);
        UUID account = sphere.processingEnergyAccountId();
        UUID transaction = UUID.randomUUID();
        assertTrue(data.applyProcessingEnergy("selected", account, transaction, BigNumber.valueOf(30), Action.DEBIT));
        assertAmount(0, sphere.getLastConsumedEnergy());
        sphere.resetLastConsumedEnergy();
        assertAmount(10, sphere.extractEnergy(BigNumber.valueOf(10), false));

        data.fail = true;
        assertThrows(IllegalStateException.class, () -> data.applyProcessingEnergy("selected", account,
                transaction, BigNumber.valueOf(30), Action.COMPLETE));
        assertAmount(40, sphere.getLastConsumedEnergy());
        var restored = new DysonSphereStructure();
        restored.deserializeNBT(null, sphere.serializeNBT(null));

        assertTrue(restored.applyProcessingEnergy(account, transaction, BigNumber.valueOf(30), Action.COMPLETE));
        assertAmount(60, restored.getStoredEnergy());
        assertAmount(40, restored.getLastConsumedEnergy());
        restored.resetLastConsumedEnergy();
        assertTrue(restored.applyProcessingEnergy(account, transaction, BigNumber.valueOf(30), Action.COMPLETE));
        assertAmount(0, restored.getLastConsumedEnergy());
        assertFalse(restored.applyProcessingEnergy(account, transaction, BigNumber.valueOf(30), Action.REFUND));
    }

    @Test
    void aCorruptSphereBalanceIsPreservedAndCannotBeReplacedByRefundedEnergy() {
        var sphere = sphere(BigNumber.valueOf(100));
        UUID account = sphere.processingEnergyAccountId();
        UUID transaction = UUID.randomUUID();
        assertTrue(sphere.applyProcessingEnergy(account, transaction, BigNumber.valueOf(30), Action.DEBIT));
        CompoundTag encoded = sphere.serializeNBT(null);
        encoded.getCompound("storedEnergy").putString("coefficient", "broken");
        var restored = new DysonSphereStructure();
        restored.deserializeNBT(null, encoded);
        assertNull(restored.processingEnergyAccountId());
        for (Action action : Action.values()) assertFalse(restored.applyProcessingEnergy(account, transaction, BigNumber.valueOf(30), action));
        assertEquals(encoded.get("storedEnergy"), restored.serializeNBT(null).get("storedEnergy"));
        assertEquals(encoded.get(OreProcessingEnergyTransactions.NBT_KEY), restored.serializeNBT(null).get(OreProcessingEnergyTransactions.NBT_KEY));
    }

    @Test
    void missingStoredEnergyWithReceiptRemainsAbsentAndCannotSettle() {
        var sphere = sphere(BigNumber.valueOf(100));
        UUID account = sphere.processingEnergyAccountId();
        UUID transaction = UUID.randomUUID();
        assertTrue(sphere.applyProcessingEnergy(account, transaction, BigNumber.valueOf(30), Action.DEBIT));
        CompoundTag encoded = sphere.serializeNBT(null);
        encoded.remove("storedEnergy");

        var restored = new DysonSphereStructure();
        restored.deserializeNBT(null, encoded);

        assertNull(restored.processingEnergyAccountId());
        for (Action action : Action.values()) assertFalse(restored.applyProcessingEnergy(account, transaction,
                BigNumber.valueOf(30), action));
        CompoundTag roundTrip = restored.serializeNBT(null);
        assertFalse(roundTrip.contains("storedEnergy"));
        assertEquals(encoded.get(OreProcessingEnergyTransactions.NBT_KEY),
                roundTrip.get(OreProcessingEnergyTransactions.NBT_KEY));
    }

    @Test
    void legacyStoredPowerWithoutTransactionsStillMigratesToBigNumberEnergy() {
        CompoundTag legacy = new CompoundTag();
        legacy.putInt("storedPower", 73);
        var restored = new DysonSphereStructure();
        restored.deserializeNBT(null, legacy);
        assertAmount(73, restored.getStoredEnergy());
        assertTrue(restored.processingEnergyAccountId() != null);
        assertAmount(73, BigNumberNbt.readStrict(restored.serializeNBT(null).get("storedEnergy")));
    }

    private static DysonSphereStructure sphere(BigNumber energy) {
        var sphere = new DysonSphereStructure();
        CompoundTag encoded = sphere.serializeNBT(null);
        encoded.put("storedEnergy", energy.toTag());
        sphere.deserializeNBT(null, encoded);
        return sphere;
    }

    private static void assertAmount(long expected, BigNumber actual) {
        assertEquals(0, BigNumber.valueOf(expected).compareTo(actual));
    }

    private static final class FailingData extends DysonSphereProgressSavedData {
        private boolean fail;

        @Override public void setDirty() {
            if (fail) throw new IllegalStateException("injected save notification failure");
            super.setDirty();
        }
    }
}
