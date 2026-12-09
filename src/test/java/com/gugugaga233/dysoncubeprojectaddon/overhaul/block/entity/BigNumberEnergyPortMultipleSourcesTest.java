package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.util.BigNumberEnergyBuffer;
import com.gugugaga233.dysoncubeprojectaddon.util.BigNumberEnergyTransfer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.BigNumber;
import sonar.fluxnetworks.api.energy.IBigNumberEnergyStorage;

class BigNumberEnergyPortMultipleSourcesTest {
    @Test
    void emptyFirstHubDoesNotHideTheSecondHubOrRayReceiver() {
        TestPort port = new TestPort();
        BigNumberEnergyBuffer empty = buffer(0);
        BigNumberEnergyBuffer hub = buffer(7);
        BigNumberEnergyBuffer ray = buffer(10);
        port.add("empty", empty, true);
        port.add("charged", hub, true);
        port.add("receiver", ray, false);
        var output = port.getBigEnergyStorage();

        assertAmount(17, output.getEnergyStored());
        assertEquals(17L, port.getFluxEnergyStorage().getEnergyStoredL());
        assertEquals(17, port.getForgeEnergyStorage().getEnergyStored());
        assertAmount(12, output.extractEnergy(BigNumber.valueOf(12), true));
        assertAmount(7, hub.getEnergyStored());
        assertAmount(10, ray.getEnergyStored());

        assertAmount(12, output.extractEnergy(BigNumber.valueOf(12), false));

        assertTrue(empty.getEnergyStored().isZero());
        assertTrue(hub.getEnergyStored().isZero());
        assertAmount(5, ray.getEnergyStored());
        assertAmount(5, output.getEnergyStored());
        String history = port.getEnergySourceDiagnostics().getSiblings().getFirst().getString();
        assertTrue(history.endsWith("passiveHub=charged;receiver"));
        assertFalse(history.contains("passiveHub=empty"));
    }

    @Test
    void sharedSphereAndRepeatedReceiverReferencesAreNotCountedOrSimulatedTwice() {
        TestPort port = new TestPort();
        BigNumberEnergyBuffer sharedHub = buffer(10);
        BigNumberEnergyBuffer sharedReceiver = buffer(5);
        port.add("same-sphere", view(sharedHub, false), true);
        port.add("same-sphere", view(sharedHub, false), true);
        port.add("first-part", sharedReceiver, false);
        port.add("second-part", sharedReceiver, false);

        assertAmount(15, port.getBigEnergyStorage().getEnergyStored());
        assertAmount(15, port.getBigEnergyStorage().extractEnergy(BigNumber.valueOf(100), true));
        assertAmount(10, sharedHub.getEnergyStored());
        assertAmount(5, sharedReceiver.getEnergyStored());
        assertAmount(15, port.getBigEnergyStorage().extractEnergy(BigNumber.valueOf(100), false));
        assertTrue(sharedHub.getEnergyStored().isZero());
        assertTrue(sharedReceiver.getEnergyStored().isZero());
    }

    @Test
    void localBufferAndEveryExternalSourceParticipateWithoutSimulationSideEffects() {
        TestPort port = new TestPort();
        BigNumberEnergyBuffer hub = buffer(3);
        BigNumberEnergyBuffer ray = buffer(7);
        port.add("hub", hub, true);
        port.add("ray", ray, false);
        port.getBigEnergyStorage().receiveEnergy(BigNumber.valueOf(2), false);

        assertAmount(12, port.getBigEnergyStorage().getEnergyStored());
        assertEquals(6L, port.getFluxEnergyStorage().extractEnergyL(6L, true));
        assertAmount(12, port.getBigEnergyStorage().getEnergyStored());
        assertAmount(3, hub.getEnergyStored());
        assertAmount(7, ray.getEnergyStored());

        assertEquals(6, port.getForgeEnergyStorage().extractEnergy(6, false));

        assertTrue(hub.getEnergyStored().isZero());
        assertAmount(6, ray.getEnergyStored());
        assertAmount(6, port.getBigEnergyStorage().getEnergyStored());
        assertTrue(port.getEnergySourceDiagnostics().getSiblings().getFirst().getString()
                .endsWith("passiveHub=buffer;hub;ray"));
    }

    @Test
    void staleZeroReportedSourceIsProbedAndCanReallyPowerABigNumberReceiver() {
        TestPort port = new TestPort();
        BigNumberEnergyBuffer underlying = buffer(33);
        port.add("zero-snapshot", view(underlying, true), true);
        BigNumberEnergyBuffer target = buffer(0);

        assertAmount(33, port.getBigEnergyStorage().getEnergyStored());
        assertAmount(33, underlying.getEnergyStored());
        assertAmount(33, BigNumberEnergyTransfer.push(port.getBigEnergyStorage(), target, null, null,
                Long.MAX_VALUE, amount -> port.getBigEnergyStorage().receiveEnergy(amount, false)));
        assertTrue(underlying.getEnergyStored().isZero());
        assertAmount(33, target.getEnergyStored());
    }

    @Test
    void partialReceiverCommitRefundsIntoThePortAndRemainsAvailableToTheNextPull() {
        TestPort port = new TestPort();
        BigNumberEnergyBuffer first = buffer(10);
        BigNumberEnergyBuffer second = buffer(30);
        port.add("first", first, true);
        port.add("second", second, true);
        BigNumberEnergyBuffer target = buffer(0);
        IBigNumberEnergyStorage partialTarget = new IBigNumberEnergyStorage() {
            @Override public BigNumber receiveEnergy(BigNumber maximum, boolean simulate) {
                BigNumber accepted = maximum.quote(BigNumber.valueOf(simulate ? 10 : 4));
                return simulate ? accepted : target.receiveEnergy(accepted, false);
            }
            @Override public BigNumber extractEnergy(BigNumber maximum, boolean simulate) {
                return new BigNumber(0);
            }
            @Override public BigNumber getEnergyStored() { return target.getEnergyStored(); }
            @Override public boolean canExtract() { return false; }
            @Override public boolean canReceive() { return true; }
        };

        assertAmount(4, BigNumberEnergyTransfer.push(port.getBigEnergyStorage(), partialTarget, null, null,
                Long.MAX_VALUE, amount -> port.getBigEnergyStorage().receiveEnergy(amount, false)));

        assertAmount(4, target.getEnergyStored());
        assertAmount(36, port.getBigEnergyStorage().getEnergyStored());
        assertTrue(first.getEnergyStored().isZero());
        assertAmount(30, second.getEnergyStored());
        assertAmount(9, port.getBigEnergyStorage().extractEnergy(BigNumber.valueOf(9), false));
        assertAmount(27, second.getEnergyStored());
        assertAmount(27, port.getBigEnergyStorage().getEnergyStored());
    }

    @Test
    void changedSourcesAreVisibleThroughAlreadyCachedOutputCapabilities() {
        TestPort port = new TestPort();
        var big = port.getBigEnergyStorage();
        var flux = port.getFluxEnergyStorage();
        var forge = port.getForgeEnergyStorage();
        port.add("old", buffer(0), true);
        assertTrue(big.getEnergyStored().isZero());
        BigNumberEnergyBuffer current = buffer(23);

        port.sources.clear();
        port.add("new", current, true);

        assertAmount(23, big.getEnergyStored());
        assertEquals(23L, flux.getEnergyStoredL());
        assertEquals(23, forge.getEnergyStored());
        assertEquals(3, forge.extractEnergy(3, false));
        assertAmount(20, current.getEnergyStored());

        port.sources.clear();

        assertTrue(big.getEnergyStored().isZero());
        assertEquals(0L, flux.extractEnergyL(1, false));
        assertAmount(20, current.getEnergyStored());
    }

    @Test
    void competingPullBetweenQuoteAndCommitCannotInventMissingEnergy() {
        TestPort port = new TestPort();
        BigNumberEnergyBuffer first = buffer(5);
        BigNumberEnergyBuffer second = buffer(10);
        port.add("first", first, true);
        port.add("second", second, true);

        assertAmount(12, port.getBigEnergyStorage().extractEnergy(BigNumber.valueOf(12), true));
        assertAmount(5, first.extractEnergy(BigNumber.valueOf(5), false));
        assertAmount(10, port.getBigEnergyStorage().extractEnergy(BigNumber.valueOf(12), false));
        assertTrue(port.getBigEnergyStorage().getEnergyStored().isZero());
        assertTrue(second.getEnergyStored().isZero());
    }

    @Test
    void highLayerSourcesAllowFiniteAbsorbedPullsAndOneWholeBigNumberTransfer() {
        TestPort port = new TestPort();
        BigNumber huge = BigNumber.valueOf(1L);
        huge.setEnergyLevel("4.41E987");
        BigNumberEnergyBuffer source = buffer(0);
        source.receiveEnergy(huge, false);
        port.add("empty", buffer(0), true);
        port.add("huge", source, true);

        for (int tick = 0; tick < 20; tick++) {
            assertEquals(Long.MAX_VALUE, port.getFluxEnergyStorage().getEnergyStoredL());
            assertEquals(Integer.MAX_VALUE, port.getForgeEnergyStorage().getEnergyStored());
            assertEquals(Integer.MAX_VALUE,
                    port.getForgeEnergyStorage().extractEnergy(Integer.MAX_VALUE, false));
            assertAmount(huge, source.getEnergyStored());
            assertAmount(huge, port.getBigEnergyStorage().getEnergyStored());
        }
        BigNumberEnergyBuffer target = buffer(0);

        assertAmount(huge, BigNumberEnergyTransfer.push(port.getBigEnergyStorage(), target, null, null,
                Long.MAX_VALUE, amount -> port.getBigEnergyStorage().receiveEnergy(amount, false)));
        assertAmount(huge, target.getEnergyStored());
        assertTrue(source.getEnergyStored().isZero());
        assertTrue(port.getBigEnergyStorage().getEnergyStored().isZero());
    }

    @Test
    void removedPortCannotBePulledThroughItsOldCapabilities() {
        TestPort port = new TestPort();
        BigNumberEnergyBuffer source = buffer(50);
        port.add("source", source, true);
        var big = port.getBigEnergyStorage();
        var flux = port.getFluxEnergyStorage();
        var forge = port.getForgeEnergyStorage();

        port.setRemoved();

        assertFalse(big.canExtract());
        assertFalse(flux.canExtract());
        assertFalse(forge.canExtract());
        assertFalse(big.canReceive());
        assertFalse(flux.canReceive());
        assertFalse(forge.canReceive());
        assertTrue(big.getEnergyStored().isZero());
        assertTrue(big.extractEnergy(BigNumber.valueOf(1), false).isZero());
        assertEquals(0L, flux.extractEnergyL(1, false));
        assertEquals(0, forge.extractEnergy(1, false));
        assertTrue(big.receiveEnergy(BigNumber.valueOf(1), false).isZero());
        assertEquals(0L, flux.receiveEnergyL(1, false));
        assertEquals(0, forge.receiveEnergy(1, false));
        assertAmount(50, source.getEnergyStored());
    }

    private static BigNumberEnergyBuffer buffer(long amount) {
        BigNumberEnergyBuffer result = new BigNumberEnergyBuffer(() -> { });
        result.receiveEnergy(BigNumber.valueOf(amount), false);
        return result;
    }

    private static IBigNumberEnergyStorage view(BigNumberEnergyBuffer balance, boolean reportZero) {
        return new IBigNumberEnergyStorage() {
            @Override public BigNumber receiveEnergy(BigNumber maximum, boolean simulate) {
                return new BigNumber(0);
            }
            @Override public BigNumber extractEnergy(BigNumber maximum, boolean simulate) {
                return balance.extractEnergy(maximum, simulate);
            }
            @Override public BigNumber getEnergyStored() {
                return reportZero ? new BigNumber(0) : balance.getEnergyStored();
            }
            @Override public boolean canExtract() { return true; }
            @Override public boolean canReceive() { return false; }
        };
    }

    private static void assertAmount(long expected, BigNumber actual) {
        assertAmount(BigNumber.valueOf(expected), actual);
    }

    private static void assertAmount(BigNumber expected, BigNumber actual) {
        assertEquals(0, expected.compareTo(actual));
    }

    private static final class TestPort extends BigNumberEnergyOutputPortBlockEntity {
        private final List<EnergySource> sources = new ArrayList<>();

        private TestPort() {
            super(BlockEntityType.CHEST, BlockPos.ZERO, Blocks.CHEST.defaultBlockState());
        }

        private void add(Object key, IBigNumberEnergyStorage source, boolean hub) {
            sources.add(new EnergySource(key, key.toString(), source, hub));
        }

        @Override
        List<EnergySource> adjacentEnergySources() {
            return sources;
        }
    }
}
