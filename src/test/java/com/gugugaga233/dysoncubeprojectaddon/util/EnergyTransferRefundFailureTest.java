package com.gugugaga233.dysoncubeprojectaddon.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.gugugaga233.dysoncubeprojectaddon.world.DysonSphereStructure;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import net.neoforged.neoforge.energy.IEnergyStorage;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import sonar.fluxnetworks.api.energy.BigNumber;
import sonar.fluxnetworks.api.energy.IBigNumberEnergyStorage;
import sonar.fluxnetworks.api.energy.IFNEnergyStorage;

class EnergyTransferRefundFailureTest {
    @ParameterizedTest
    @EnumSource(Kind.class)
    void oneRefundNotificationFailureDoesNotSkipTheEarlierSource(Kind kind) {
        var fixture = new Fixture();
        fixture.sharedFailure = new IllegalStateException("shared refund notification");

        RuntimeException failure = assertThrows(RuntimeException.class, () -> fixture.push(kind));

        assertSame(fixture.sharedFailure, failure);
        fixture.assertRestored();
        assertEquals(0, fixture.received);
        fixture.sharedFailure = null;
        fixture.localFailure = null;
        fixture.refunding.set(false);
        fixture.accepted = 10;
        assertAmount(10, fixture.push(kind));
        assertAmount(0, fixture.local.getEnergyStored());
        assertAmount(93, fixture.sphere.getStoredEnergy());
        assertEquals(10, fixture.received);
    }

    @ParameterizedTest
    @EnumSource(Kind.class)
    void receiverFailureRemainsPrimaryAndEveryRefundIsAttempted(Kind kind) {
        var fixture = new Fixture();
        fixture.receiverFailure = new IllegalArgumentException("receiver failed");
        fixture.sharedFailure = new IllegalStateException("shared notification failed");
        fixture.localFailure = new IllegalStateException("local notification failed");

        RuntimeException failure = assertThrows(RuntimeException.class, () -> fixture.push(kind));

        fixture.assertRestored();
        assertSame(fixture.receiverFailure, failure);
        assertEquals(1, failure.getSuppressed().length);
        assertSame(fixture.sharedFailure, failure.getSuppressed()[0]);
        assertEquals(1, fixture.sharedFailure.getSuppressed().length);
        assertSame(fixture.localFailure, fixture.sharedFailure.getSuppressed()[0]);
        assertEquals(0, fixture.received);
    }

    @ParameterizedTest
    @EnumSource(Kind.class)
    void oneExceptionObjectUsedByReceiverAndRefundsCannotSuppressItself(Kind kind) {
        var fixture = new Fixture();
        var sharedFailure = new IllegalStateException("same failure object");
        fixture.receiverFailure = sharedFailure;
        fixture.sharedFailure = sharedFailure;
        fixture.localFailure = sharedFailure;

        RuntimeException failure = assertThrows(RuntimeException.class, () -> fixture.push(kind));

        fixture.assertRestored();
        assertSame(sharedFailure, failure);
        assertEquals(0, failure.getSuppressed().length);
    }

    @ParameterizedTest
    @EnumSource(Kind.class)
    void errorDuringReceiverAndRefundStillAttemptsAllSources(Kind kind) {
        var fixture = new Fixture();
        fixture.receiverFailure = new AssertionError("receiver error");
        fixture.sharedFailure = new AssertionError("shared refund error");
        fixture.localFailure = new AssertionError("local refund error");

        Error failure = assertThrows(Error.class, () -> fixture.push(kind));

        fixture.assertRestored();
        assertSame(fixture.receiverFailure, failure);
        assertSame(fixture.sharedFailure, failure.getSuppressed()[0]);
        assertSame(fixture.localFailure, fixture.sharedFailure.getSuppressed()[0]);
    }

    @ParameterizedTest
    @EnumSource(Kind.class)
    void partialAcceptanceIsNeverRefundedWhenTheRemainderNotificationFails(Kind kind) {
        var fixture = new Fixture();
        fixture.accepted = 4;
        fixture.sharedFailure = new IllegalStateException("refund notification");

        RuntimeException failure = assertThrows(RuntimeException.class, () -> fixture.push(kind));

        assertSame(fixture.sharedFailure, failure);
        assertEquals(4, fixture.received);
        assertAmount(0, fixture.local.getEnergyStored());
        assertAmount(99, fixture.sphere.getStoredEnergy());
        assertAmount(1, fixture.sphere.getLastConsumedEnergy());
        assertEquals(0, fixture.localRefundNotifications);
        assertEquals(1, fixture.sharedRefundNotifications);
    }

    private enum Kind { BIG, FLUX, FORGE }

    private static final class Fixture {
        private final AtomicBoolean refunding = new AtomicBoolean();
        private final DysonSphereStructure sphere = RayReceiverEnergySourceTest.sphere(100);
        private Throwable receiverFailure;
        private Throwable sharedFailure;
        private Throwable localFailure;
        private int localRefundNotifications;
        private int sharedRefundNotifications;
        private long received;
        private long accepted;
        private final BigNumberEnergyBuffer local = new BigNumberEnergyBuffer(() -> {
            if (refunding.get()) {
                localRefundNotifications++;
                fail(localFailure);
            }
        });

        private Fixture() {
            local.receiveEnergy(BigNumber.valueOf(3), false);
        }

        private BigNumber push(Kind kind) {
            var shared = RayReceiverEnergySource.sphereSource("sphere", sphere, () -> {
                if (refunding.get()) {
                    sharedRefundNotifications++;
                    fail(sharedFailure);
                }
            });
            List<RayReceiverEnergySource.Source> sources = List.of(
                    new RayReceiverEnergySource.Source("legacy", local,
                            amount -> local.receiveEnergy(amount, false)), shared);
            IBigNumberEnergyStorage big = kind == Kind.BIG ? new IBigNumberEnergyStorage() {
                @Override public BigNumber receiveEnergy(BigNumber maximum, boolean simulate) {
                    return BigNumber.valueOf(receive(maximum.getEnergyStoredLong(), simulate));
                }
                @Override public BigNumber extractEnergy(BigNumber maximum, boolean simulate) {
                    return new BigNumber(0);
                }
                @Override public BigNumber getEnergyStored() { return BigNumber.valueOf(received); }
                @Override public boolean canExtract() { return false; }
                @Override public boolean canReceive() { return true; }
            } : null;
            IFNEnergyStorage flux = kind == Kind.FLUX ? new IFNEnergyStorage() {
                @Override public long receiveEnergyL(long maximum, boolean simulate) { return receive(maximum, simulate); }
                @Override public long extractEnergyL(long maximum, boolean simulate) { return 0; }
                @Override public long getEnergyStoredL() { return received; }
                @Override public long getMaxEnergyStoredL() { return Long.MAX_VALUE; }
                @Override public boolean canExtract() { return false; }
                @Override public boolean canReceive() { return true; }
            } : null;
            IEnergyStorage forge = kind == Kind.FORGE ? new IEnergyStorage() {
                @Override public int receiveEnergy(int maximum, boolean simulate) { return (int) receive(maximum, simulate); }
                @Override public int extractEnergy(int maximum, boolean simulate) { return 0; }
                @Override public int getEnergyStored() { return (int) received; }
                @Override public int getMaxEnergyStored() { return Integer.MAX_VALUE; }
                @Override public boolean canExtract() { return false; }
                @Override public boolean canReceive() { return true; }
            } : null;
            return RayReceiverEnergySource.push(sources, big, flux, forge, Long.MAX_VALUE);
        }

        private long receive(long maximum, boolean simulate) {
            if (simulate) return Math.min(maximum, 10);
            refunding.set(true);
            fail(receiverFailure);
            long result = Math.min(maximum, accepted);
            received += result;
            return result;
        }

        private void assertRestored() {
            assertAmount(3, local.getEnergyStored());
            assertAmount(100, sphere.getStoredEnergy());
            assertAmount(0, sphere.getLastConsumedEnergy());
            assertEquals(1, localRefundNotifications);
            assertEquals(1, sharedRefundNotifications);
        }
    }

    private static void fail(Throwable failure) {
        if (failure instanceof RuntimeException runtime) throw runtime;
        if (failure instanceof Error error) throw error;
    }

    private static void assertAmount(long expected, BigNumber actual) {
        assertEquals(0, BigNumber.valueOf(expected).compareTo(actual));
    }
}
