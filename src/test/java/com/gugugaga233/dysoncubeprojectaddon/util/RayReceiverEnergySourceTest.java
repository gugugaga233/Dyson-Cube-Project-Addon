package com.gugugaga233.dysoncubeprojectaddon.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.world.DysonSphereStructure;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.energy.EnergyStorage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import sonar.fluxnetworks.api.energy.BigNumber;
import sonar.fluxnetworks.api.energy.IBigNumberEnergyStorage;
import sonar.fluxnetworks.api.energy.IFNEnergyStorage;

class RayReceiverEnergySourceTest {
    @Test
    void noReceiverDoesNotMoveTheSharedSphereIntoTheLocalBuffer() {
        DysonSphereStructure sphere = sphere(100);
        BigNumberEnergyBuffer buffer = buffer(0);
        RayReceiverEnergySource source = source(buffer, sphere);

        assertAmount(0, source.push(null, null, null, 50));

        assertAmount(100, sphere.getStoredEnergy());
        assertAmount(0, buffer.getEnergyStored());
        assertAmount(0, sphere.getLastConsumedEnergy());
    }

    @Test
    void rejectingReceiverDoesNotTakeSharedEnergy() {
        DysonSphereStructure sphere = sphere(100);
        BigNumberEnergyBuffer buffer = buffer(3);

        assertAmount(0, source(buffer, sphere).push(target(0, 0), null, null, 50));

        assertAmount(100, sphere.getStoredEnergy());
        assertAmount(3, buffer.getEnergyStored());
    }

    @Test
    void passiveColdStartQuotesAndExtractsOnlyTheRequestedAmount() {
        DysonSphereStructure sphere = sphere(100);
        BigNumberEnergyBuffer buffer = buffer(0);
        RayReceiverEnergySource source = source(buffer, sphere);

        assertAmount(100, source.getEnergyStored());
        assertAmount(7, source.extractEnergy(BigNumber.valueOf(7), true));
        assertAmount(100, sphere.getStoredEnergy());
        assertAmount(7, source.extractEnergy(BigNumber.valueOf(7), false));
        assertAmount(93, sphere.getStoredEnergy());
        assertAmount(0, buffer.getEnergyStored());
    }

    @Test
    void amountQueriesAndSimulationNeverDirtyOrConsumeTheSharedSphere() {
        DysonSphereStructure sphere = sphere(100);
        BigNumberEnergyBuffer buffer = buffer(3);
        AtomicInteger changes = new AtomicInteger();
        RayReceiverEnergySource source = new RayReceiverEnergySource(buffer,
                () -> RayReceiverEnergySource.sphereSource("selected", sphere, changes::incrementAndGet));

        for (int query = 0; query < 10; query++) {
            assertAmount(103, source.getEnergyStored());
            assertAmount(80, source.extractEnergy(BigNumber.valueOf(80), true));
        }

        assertEquals(0, changes.get());
        assertAmount(100, sphere.getStoredEnergy());
        assertAmount(0, sphere.getLastConsumedEnergy());
        assertAmount(3, buffer.getEnergyStored());
        assertAmount(8, source.extractEnergy(BigNumber.valueOf(8), false));
        assertEquals(1, changes.get());
        assertAmount(95, sphere.getStoredEnergy());
        assertAmount(5, sphere.getLastConsumedEnergy());
    }

    @ParameterizedTest
    @ValueSource(longs = {0, 1, 4, 10})
    void partialOrRejectedCommitReturnsEachRemainderToItsOriginalSource(long accepted) {
        DysonSphereStructure sphere = sphere(100);
        BigNumberEnergyBuffer buffer = buffer(3);

        assertAmount(accepted, source(buffer, sphere).push(target(10, accepted), null, null, 50));

        long localUsed = Math.min(3, accepted);
        long sharedUsed = accepted - localUsed;
        assertAmount(3 - localUsed, buffer.getEnergyStored());
        assertAmount(100 - sharedUsed, sphere.getStoredEnergy());
        assertAmount(sharedUsed, sphere.getLastConsumedEnergy());
        BigNumberEnergyBuffer restored = buffer(0);
        CompoundTag saved = new CompoundTag();
        buffer.save(saved, "Energy");
        restored.load(saved, "Energy");
        assertAmount(3 - localUsed, restored.getEnergyStored());
    }

    @Test
    void commitExceptionRefundsSharedAndLegacyCachedEnergyWithoutLockingTheSharedBalance() {
        DysonSphereStructure sphere = sphere(100);
        BigNumberEnergyBuffer buffer = buffer(3);
        IBigNumberEnergyStorage failing = new IBigNumberEnergyStorage() {
            @Override public BigNumber receiveEnergy(BigNumber maximum, boolean simulate) {
                if (!simulate) throw new IllegalStateException("receiver failed");
                return maximum.quote(BigNumber.valueOf(10));
            }
            @Override public BigNumber extractEnergy(BigNumber maximum, boolean simulate) { return new BigNumber(0); }
            @Override public BigNumber getEnergyStored() { return new BigNumber(0); }
            @Override public boolean canExtract() { return false; }
            @Override public boolean canReceive() { return true; }
        };

        assertThrows(IllegalStateException.class,
                () -> source(buffer, sphere).push(failing, null, null, 50));

        assertAmount(3, buffer.getEnergyStored());
        assertAmount(100, sphere.getStoredEnergy());
        assertAmount(0, sphere.getLastConsumedEnergy());
    }

    @Test
    void unavailableSharedSourceKeepsItsEnergyWhileLegacyBufferRemainsUsable() {
        DysonSphereStructure sphere = sphere(100);
        BigNumberEnergyBuffer buffer = buffer(3);
        AtomicBoolean available = new AtomicBoolean(false);
        var shared = RayReceiverEnergySource.sphereSource("selected", null, sphere, () -> { }, available::get);
        RayReceiverEnergySource source = new RayReceiverEnergySource(buffer, () -> shared);

        assertAmount(3, source.getEnergyStored());
        assertAmount(3, source.extractEnergy(BigNumber.valueOf(10), false));
        assertAmount(100, sphere.getStoredEnergy());
        available.set(true);
        assertAmount(100, source.getEnergyStored());
        assertAmount(10, source.extractEnergy(BigNumber.valueOf(10), false));
        assertAmount(90, sphere.getStoredEnergy());
        available.set(false);
        assertAmount(0, source.getEnergyStored());
        assertAmount(0, source.extractEnergy(BigNumber.valueOf(10), false));
        assertAmount(90, sphere.getStoredEnergy());
    }

    @Test
    void cachedCapabilityReevaluatesTheSelectedSphereInsteadOfRetainingTheOldBinding() {
        DysonSphereStructure first = sphere(100);
        DysonSphereStructure second = sphere(20);
        AtomicReference<DysonSphereStructure> selected = new AtomicReference<>(first);
        RayReceiverEnergySource source = new RayReceiverEnergySource(buffer(0), () -> {
            DysonSphereStructure current = selected.get();
            return current == null ? null : RayReceiverEnergySource.sphereSource(current, current, () -> { });
        });

        assertAmount(100, source.getEnergyStored());
        selected.set(second);
        assertAmount(20, source.getEnergyStored());
        assertAmount(7, source.extractEnergy(BigNumber.valueOf(7), false));
        assertAmount(100, first.getStoredEnergy());
        assertAmount(13, second.getStoredEnergy());
        selected.set(null);
        assertAmount(0, source.getEnergyStored());
        assertAmount(0, source.extractEnergy(BigNumber.valueOf(10), false));
    }

    @Test
    void bindingBecomingUnavailableBetweenSimulationAndCommitCannotTakeOldSphereEnergy() {
        DysonSphereStructure sphere = sphere(100);
        AtomicBoolean available = new AtomicBoolean(true);
        var shared = RayReceiverEnergySource.sphereSource("selected", null, sphere, () -> { }, available::get);
        RayReceiverEnergySource source = new RayReceiverEnergySource(buffer(0), () -> shared);
        AtomicInteger commits = new AtomicInteger();
        IBigNumberEnergyStorage target = new IBigNumberEnergyStorage() {
            @Override public BigNumber receiveEnergy(BigNumber maximum, boolean simulate) {
                if (simulate) available.set(false);
                else commits.incrementAndGet();
                return maximum;
            }
            @Override public BigNumber extractEnergy(BigNumber maximum, boolean simulate) { return new BigNumber(0); }
            @Override public BigNumber getEnergyStored() { return new BigNumber(0); }
            @Override public boolean canExtract() { return false; }
            @Override public boolean canReceive() { return true; }
        };

        assertAmount(0, source.push(target, null, null, 50));

        assertEquals(0, commits.get());
        assertAmount(100, sphere.getStoredEnergy());
        assertAmount(0, sphere.getLastConsumedEnergy());
    }

    @Test
    void ordinaryIntOutputIsBoundedWithoutMovingTheUnrequestedRemainderIntoTheRay() {
        DysonSphereStructure sphere = sphere(10_000_000_000L);
        BigNumberEnergyBuffer buffer = buffer(0);
        EnergyStorage target = new EnergyStorage(Integer.MAX_VALUE);

        assertAmount(Integer.MAX_VALUE, source(buffer, sphere).push(null, null, target, Long.MAX_VALUE));

        assertEquals(Integer.MAX_VALUE, target.getEnergyStored());
        assertAmount(10_000_000_000L - Integer.MAX_VALUE, sphere.getStoredEnergy());
        assertAmount(0, buffer.getEnergyStored());
    }

    @Test
    void ordinaryFluxOutputUsesItsLongRequestAndRefundsPartialAcceptanceToTheSphere() {
        DysonSphereStructure sphere = sphere(10_000_000_000L);
        BigNumberEnergyBuffer buffer = buffer(0);
        IFNEnergyStorage target = new IFNEnergyStorage() {
            @Override public long receiveEnergyL(long maximum, boolean simulate) {
                return Math.min(maximum, simulate ? 8_000_000_000L : 3_000_000_000L);
            }
            @Override public long extractEnergyL(long maximum, boolean simulate) { return 0; }
            @Override public long getEnergyStoredL() { return 0; }
            @Override public long getMaxEnergyStoredL() { return Long.MAX_VALUE; }
            @Override public boolean canExtract() { return false; }
            @Override public boolean canReceive() { return true; }
        };

        assertAmount(3_000_000_000L, source(buffer, sphere).push(null, target, null, Long.MAX_VALUE));

        assertAmount(7_000_000_000L, sphere.getStoredEnergy());
        assertAmount(3_000_000_000L, sphere.getLastConsumedEnergy());
        assertAmount(0, buffer.getEnergyStored());
    }

    @Test
    void hugeBigNumberTransferStaysWholeAndMayLegitimatelyDrainTheSharedSphere() {
        BigNumber huge = BigNumber.scientific("4.41", "100000000000");
        DysonSphereStructure sphere = sphere(0);
        sphere.refundEnergy(huge);
        BigNumberEnergyBuffer buffer = buffer(0);
        BigNumberEnergyBuffer target = buffer(0);

        assertAmount(huge, source(buffer, sphere).push(target, null, null, 1));

        assertAmount(huge, target.getEnergyStored());
        assertTrue(sphere.getStoredEnergy().isZero());
        assertAmount(0, buffer.getEnergyStored());
    }

    @Test
    void finiteRequestCanBeAbsorbedByHugeSharedBalanceWithoutBecomingARejectedTransfer() {
        BigNumber huge = BigNumber.scientific("4.41", "100000000000");
        DysonSphereStructure sphere = sphere(0);
        sphere.refundEnergy(huge);
        EnergyStorage target = new EnergyStorage(100);

        assertAmount(100, source(buffer(0), sphere).push(null, null, target, 100));

        assertAmount(huge, sphere.getStoredEnergy());
        assertEquals(100, target.getEnergyStored());
    }

    static RayReceiverEnergySource source(BigNumberEnergyBuffer buffer, DysonSphereStructure sphere) {
        return new RayReceiverEnergySource(buffer,
                () -> RayReceiverEnergySource.sphereSource("hub/selected", sphere, () -> { }));
    }

    static DysonSphereStructure sphere(long amount) {
        DysonSphereStructure sphere = new DysonSphereStructure();
        CompoundTag tag = new CompoundTag();
        tag.put("storedEnergy", BigNumber.valueOf(amount).toTag());
        sphere.deserializeNBT(null, tag);
        return sphere;
    }

    static BigNumberEnergyBuffer buffer(long amount) {
        BigNumberEnergyBuffer buffer = new BigNumberEnergyBuffer(() -> { });
        buffer.receiveEnergy(BigNumber.valueOf(amount), false);
        return buffer;
    }

    static IBigNumberEnergyStorage target(long simulated, long committed) {
        return new IBigNumberEnergyStorage() {
            @Override public BigNumber receiveEnergy(BigNumber maximum, boolean simulate) {
                return maximum.quote(BigNumber.valueOf(simulate ? simulated : committed));
            }
            @Override public BigNumber extractEnergy(BigNumber maximum, boolean simulate) { return new BigNumber(0); }
            @Override public BigNumber getEnergyStored() { return new BigNumber(0); }
            @Override public boolean canExtract() { return false; }
            @Override public boolean canReceive() { return true; }
        };
    }

    static void assertAmount(long expected, BigNumber actual) {
        assertAmount(BigNumber.valueOf(expected), actual);
    }

    static void assertAmount(BigNumber expected, BigNumber actual) {
        assertEquals(0, expected.compareTo(actual));
    }
}
