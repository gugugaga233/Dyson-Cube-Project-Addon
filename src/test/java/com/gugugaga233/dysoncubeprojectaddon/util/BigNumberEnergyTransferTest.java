package com.gugugaga233.dysoncubeprojectaddon.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.energy.EnergyStorage;
import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.BigNumber;
import sonar.fluxnetworks.api.energy.IBigNumberEnergyStorage;
import sonar.fluxnetworks.api.energy.IFNEnergyStorage;

class BigNumberEnergyTransferTest {
    @Test
    void currentSourceEnergyRemainsAvailableWhenDisplaySnapshotIsZero() {
        BigNumber amount = BigNumber.scientific("5.6", "10000");
        BigNumberEnergyBuffer balance = buffer(amount);
        IBigNumberEnergyStorage source = snapshotSource(balance, new BigNumber(0), amount);

        BigNumber available = BigNumberEnergyTransfer.available(source,
                BigNumber.scientific("9", "10000"));

        assertAmount(amount, available);
        assertAmount(amount, balance.getEnergyStored());
        BigNumberEnergyBuffer target = buffer(new BigNumber(0));
        IBigNumberEnergyStorage liveSource = snapshotSource(balance, available, amount);
        assertAmount(amount, BigNumberEnergyTransfer.push(liveSource, target, null, null, Long.MAX_VALUE,
                refund -> balance.receiveEnergy(refund, false)));
        assertTrue(balance.getEnergyStored().isEmpty());
        assertAmount(amount, target.getEnergyStored());
    }

    @Test
    void sourceAvailabilityDoesNotConfuseBoundOrSnapshotWithExtractableEnergy() {
        BigNumberEnergyBuffer selectedBalance = buffer(new BigNumber(35));
        IBigNumberEnergyStorage source = snapshotSource(selectedBalance, new BigNumber(500), new BigNumber(100));

        assertAmount(new BigNumber(35), BigNumberEnergyTransfer.available(source, new BigNumber(1_000)));
        assertAmount(new BigNumber(35), selectedBalance.getEnergyStored());
        selectedBalance.extractEnergy(new BigNumber(35), false);
        assertTrue(BigNumberEnergyTransfer.available(source, new BigNumber(1_000)).isEmpty());
        assertTrue(BigNumberEnergyTransfer.available(source, new BigNumber(0)).isEmpty());
    }

    @Test
    void bigNumberOfferUsesRealSimulatedExtractionBeforeReceiverSimulation() {
        BigNumberEnergyBuffer balance = buffer(new BigNumber(100));
        IBigNumberEnergyStorage source = snapshotSource(balance, new BigNumber(100), new BigNumber(10));
        LimitedBigTarget target = new LimitedBigTarget(new BigNumber(100), new BigNumber(100)) {
            @Override
            public BigNumber receiveEnergy(BigNumber amount, boolean simulate) {
                assertAmount(new BigNumber(10), amount);
                return super.receiveEnergy(amount, simulate);
            }
        };

        assertAmount(new BigNumber(10), BigNumberEnergyTransfer.push(source, target, null, null, Long.MAX_VALUE,
                refund -> balance.receiveEnergy(refund, false)));
        assertAmount(new BigNumber(90), balance.getEnergyStored());
        assertAmount(new BigNumber(10), target.buffer.getEnergyStored());
    }

    @Test
    void emptySourceNeverCommitsToAnyReceiverCapability() {
        BigNumberEnergyBuffer source = buffer(new BigNumber(0));
        BigNumberEnergyBuffer big = buffer(new BigNumber(0));
        FluxTarget flux = new FluxTarget(100L, 100L);
        EnergyStorage forge = new EnergyStorage(100);

        assertTrue(push(source, big, flux, forge, Long.MAX_VALUE).isEmpty());
        assertTrue(push(source, null, flux, forge, Long.MAX_VALUE).isEmpty());
        assertTrue(push(source, null, null, forge, Long.MAX_VALUE).isEmpty());
        assertTrue(big.getEnergyStored().isEmpty());
        assertEquals(0L, flux.getEnergyStoredL());
        assertEquals(0, forge.getEnergyStored());
    }

    @Test
    void receiverToPortToTargetKeepsHugeEnergyAcrossSaveAndLoad() {
        BigNumber amount = BigNumber.scientific("7.5", "100000000000");
        BigNumberEnergyBuffer receiver = buffer(amount);
        BigNumberEnergyBuffer port = buffer(new BigNumber(0));

        assertAmount(amount, push(receiver, port, null, null, Long.MAX_VALUE));
        assertTrue(receiver.getEnergyStored().isEmpty());
        CompoundTag tag = new CompoundTag();
        port.save(tag, "EnergyBuffer");
        BigNumberEnergyBuffer restored = buffer(new BigNumber(0));
        restored.load(tag, "EnergyBuffer");
        BigNumberEnergyBuffer target = buffer(new BigNumber(0));

        assertAmount(amount, push(restored, target, null, null, Long.MAX_VALUE));
        assertAmount(amount, target.getEnergyStored());
        assertTrue(restored.getEnergyStored().isEmpty());
    }

    @Test
    void partialCommitReturnsDifferenceToSource() {
        BigNumberEnergyBuffer source = buffer(new BigNumber(100));
        LimitedBigTarget target = new LimitedBigTarget(new BigNumber(80), new BigNumber(30));

        assertAmount(new BigNumber(30), push(source, target, null, null, Long.MAX_VALUE));
        assertAmount(new BigNumber(70), source.getEnergyStored());
        assertAmount(new BigNumber(30), target.buffer.getEnergyStored());
    }

    @Test
    void rejectedSimulationDoesNotExtractAndDoesNotFallBackToLowerCapability() {
        BigNumberEnergyBuffer source = buffer(new BigNumber(100));
        LimitedBigTarget target = new LimitedBigTarget(new BigNumber(0), new BigNumber(0));
        EnergyStorage forge = new EnergyStorage(100);

        assertTrue(push(source, target, null, forge, Long.MAX_VALUE).isEmpty());
        assertAmount(new BigNumber(100), source.getEnergyStored());
        assertEquals(0, forge.getEnergyStored());
    }

    @Test
    void failedCommitRefundsExtractedEnergy() {
        BigNumberEnergyBuffer source = buffer(new BigNumber(100));
        LimitedBigTarget target = new LimitedBigTarget(new BigNumber(100), new BigNumber(100)) {
            @Override
            public BigNumber receiveEnergy(BigNumber amount, boolean simulate) {
                if (!simulate) throw new IllegalStateException("receiver failed");
                return super.receiveEnergy(amount, true);
            }
        };

        assertThrows(IllegalStateException.class, () -> push(source, target, null, null, Long.MAX_VALUE));
        assertAmount(new BigNumber(100), source.getEnergyStored());
    }

    @Test
    void bigNumberCapabilityTakesPriorityOverFluxAndForge() {
        BigNumberEnergyBuffer source = buffer(new BigNumber(100));
        BigNumberEnergyBuffer target = buffer(new BigNumber(0));
        FluxTarget flux = new FluxTarget(100L, 100L);
        EnergyStorage forge = new EnergyStorage(100);

        assertAmount(new BigNumber(100), push(source, target, flux, forge, Long.MAX_VALUE));
        assertAmount(new BigNumber(100), target.getEnergyStored());
        assertEquals(0L, flux.getEnergyStoredL());
        assertEquals(0, forge.getEnergyStored());
    }

    @Test
    void fluxOnlyTargetReceivesBeyondIntRangeAndRefundsPartialCommit() {
        BigNumberEnergyBuffer source = buffer(BigNumber.valueOf(10_000_000_000L));
        FluxTarget flux = new FluxTarget(8_000_000_000L, 3_000_000_000L);
        EnergyStorage forge = new EnergyStorage(100);

        assertAmount(BigNumber.valueOf(3_000_000_000L), push(source, null, flux, forge, Long.MAX_VALUE));
        assertAmount(BigNumber.valueOf(7_000_000_000L), source.getEnergyStored());
        assertEquals(3_000_000_000L, flux.getEnergyStoredL());
        assertEquals(0, forge.getEnergyStored());
    }

    @Test
    void forgeOnlyTargetReceivesWithoutTruncatingSourceTotal() {
        BigNumberEnergyBuffer source = buffer(BigNumber.valueOf(10_000_000_000L));
        EnergyStorage forge = new EnergyStorage(Integer.MAX_VALUE);

        assertAmount(BigNumber.valueOf(Integer.MAX_VALUE), push(source, null, null, forge, Long.MAX_VALUE));
        assertEquals(Integer.MAX_VALUE, forge.getEnergyStored());
        assertAmount(BigNumber.valueOf(10_000_000_000L - Integer.MAX_VALUE), source.getEnergyStored());
    }

    @Test
    void finiteOutputAllowsFluxPrecisionAbsorptionFromHugeSource() {
        BigNumber huge = BigNumber.scientific("1", "100000000000");
        BigNumberEnergyBuffer source = buffer(huge);
        EnergyStorage forge = new EnergyStorage(Integer.MAX_VALUE);

        assertAmount(BigNumber.valueOf(Integer.MAX_VALUE), push(source, null, null, forge, Long.MAX_VALUE));
        assertEquals(Integer.MAX_VALUE, forge.getEnergyStored());
        assertAmount(huge, source.getEnergyStored());
    }

    @Test
    void legacyRateLimitAppliesToFiniteCapabilityOnly() {
        BigNumberEnergyBuffer source = buffer(new BigNumber(100));
        FluxTarget flux = new FluxTarget(100L, 100L);

        assertAmount(new BigNumber(25), push(source, null, flux, null, 25L));
        assertAmount(new BigNumber(75), source.getEnergyStored());
        BigNumberEnergyBuffer bigTarget = buffer(new BigNumber(0));
        assertAmount(new BigNumber(75), push(source, bigTarget, null, null, 25L));
    }

    @Test
    void persistenceMigratesLegacyEnergyOnlyWhenBigNumberTagIsAbsent() {
        BigNumberEnergyBuffer source = buffer(new BigNumber(40));
        AtomicInteger changes = new AtomicInteger();
        BigNumberEnergyBuffer restored = new BigNumberEnergyBuffer(changes::incrementAndGet);
        restored.load(new CompoundTag(), "Energy", 75L);
        assertAmount(new BigNumber(75), restored.getEnergyStored());

        CompoundTag tag = new CompoundTag();
        source.save(tag, "Energy");
        restored.load(tag, "Energy", 75L);
        assertAmount(new BigNumber(40), restored.getEnergyStored());
        restored.load(new CompoundTag(), "Energy");
        assertTrue(restored.getEnergyStored().isEmpty());
        assertEquals(0, changes.get());
        restored.receiveEnergy(new BigNumber(10), true);
        assertEquals(0, changes.get());
        restored.receiveEnergy(new BigNumber(10), false);
        restored.extractEnergy(new BigNumber(5), false);
        assertEquals(2, changes.get());
    }

    @Test
    void malformedEnergyNbtFallsBackToLegacyValueInsteadOfBreakingBlockLoad() {
        CompoundTag malformed = new CompoundTag();
        CompoundTag encoded = new CompoundTag();
        encoded.putString("coefficient", "not-a-number");
        malformed.put("Energy", encoded);
        BigNumberEnergyBuffer restored = buffer(new BigNumber(100));

        restored.load(malformed, "Energy", 75L);

        assertAmount(new BigNumber(75), restored.getEnergyStored());
    }

    private static BigNumberEnergyBuffer buffer(BigNumber amount) {
        BigNumberEnergyBuffer result = new BigNumberEnergyBuffer(() -> { });
        result.receiveEnergy(amount, false);
        return result;
    }

    private static IBigNumberEnergyStorage snapshotSource(BigNumberEnergyBuffer balance, BigNumber snapshot,
                                                         BigNumber extractLimit) {
        return new IBigNumberEnergyStorage() {
            @Override public BigNumber receiveEnergy(BigNumber maximum, boolean simulate) { return new BigNumber(0); }
            @Override public BigNumber extractEnergy(BigNumber maximum, boolean simulate) {
                return balance.extractEnergy(maximum.quote(extractLimit), simulate);
            }
            @Override public BigNumber getEnergyStored() { return snapshot.deepCopy(); }
            @Override public boolean canExtract() { return true; }
            @Override public boolean canReceive() { return false; }
        };
    }

    private static BigNumber push(BigNumberEnergyBuffer source, IBigNumberEnergyStorage bigTarget,
                                   IFNEnergyStorage fluxTarget, EnergyStorage forgeTarget, long limit) {
        return BigNumberEnergyTransfer.push(source, bigTarget, fluxTarget, forgeTarget, limit,
                amount -> source.receiveEnergy(amount, false));
    }

    private static void assertAmount(BigNumber expected, BigNumber actual) {
        assertEquals(0, expected.compareTo(actual),
                () -> expected.toScientificString() + " != " + actual.toScientificString());
    }

    private static class LimitedBigTarget implements IBigNumberEnergyStorage {
        private final BigNumberEnergyBuffer buffer = buffer(new BigNumber(0));
        private final BigNumber simulatedLimit;
        private final BigNumber committedLimit;

        private LimitedBigTarget(BigNumber simulatedLimit, BigNumber committedLimit) {
            this.simulatedLimit = simulatedLimit;
            this.committedLimit = committedLimit;
        }

        @Override
        public BigNumber receiveEnergy(BigNumber amount, boolean simulate) {
            BigNumber accepted = amount.quote((simulate ? simulatedLimit : committedLimit).deepCopy());
            return buffer.receiveEnergy(accepted, simulate);
        }

        @Override public BigNumber extractEnergy(BigNumber amount, boolean simulate) { return new BigNumber(0); }
        @Override public BigNumber getEnergyStored() { return buffer.getEnergyStored(); }
        @Override public boolean canExtract() { return false; }
        @Override public boolean canReceive() { return true; }
    }

    private static final class FluxTarget implements IFNEnergyStorage {
        private final long simulatedLimit;
        private final long committedLimit;
        private long stored;

        private FluxTarget(long simulatedLimit, long committedLimit) {
            this.simulatedLimit = simulatedLimit;
            this.committedLimit = committedLimit;
        }

        @Override
        public long receiveEnergyL(long amount, boolean simulate) {
            long accepted = Math.min(amount, simulate ? simulatedLimit : committedLimit);
            if (!simulate) stored += accepted;
            return accepted;
        }

        @Override public long extractEnergyL(long amount, boolean simulate) { return 0L; }
        @Override public long getEnergyStoredL() { return stored; }
        @Override public long getMaxEnergyStoredL() { return Long.MAX_VALUE; }
        @Override public boolean canExtract() { return false; }
        @Override public boolean canReceive() { return true; }
    }
}
