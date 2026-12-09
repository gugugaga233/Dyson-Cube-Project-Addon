package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.bridge.OriginalRayReceiverBridge;
import com.gugugaga233.dysoncubeprojectaddon.util.BigNumberEnergyBuffer;
import com.gugugaga233.dysoncubeprojectaddon.util.BigNumberEnergyTransfer;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.neoforged.neoforge.energy.IEnergyStorage;
import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.BigNumber;
import sonar.fluxnetworks.api.energy.IBigNumberEnergyStorage;
import sonar.fluxnetworks.api.energy.IFNEnergyStorage;

class BigNumberEnergyPortSourceTest {
    @Test
    void directReceiverTakesPriorityWithoutLookingUpAnotherController() {
        Receiver receiver = new Receiver();
        AtomicInteger lookups = new AtomicInteger();

        assertSame(receiver, OriginalRayReceiverBridge.resolve(receiver, BlockPos.ZERO, pos -> {
            lookups.incrementAndGet();
            return new Receiver();
        }));
        assertEquals(0, lookups.get());
    }

    @Test
    void adjacentMultiblockPartResolvesItsActualController() {
        Receiver receiver = new Receiver();
        BlockPos controller = new BlockPos(7, 64, 9);

        assertSame(receiver, OriginalRayReceiverBridge.resolve(null, controller, pos -> {
            assertEquals(controller, pos);
            return receiver;
        }));
        assertNull(OriginalRayReceiverBridge.resolve(null, controller, pos -> null));
    }

    @Test
    void unboundPartDoesNotLookUpAnArbitraryController() {
        AtomicInteger lookups = new AtomicInteger();

        assertNull(OriginalRayReceiverBridge.resolve(null, null, pos -> {
            lookups.incrementAndGet();
            return new Receiver();
        }));
        assertEquals(0, lookups.get());
    }

    @Test
    void controllerResolutionPreservesDownwardOutputContract() {
        Receiver receiver = new Receiver();
        OriginalRayReceiverBridge resolved = OriginalRayReceiverBridge.resolve(null, BlockPos.ZERO, pos -> receiver);

        for (Direction direction : Direction.values()) {
            if (direction == Direction.DOWN) {
                assertSame(receiver.energy, resolved.dcpAddon$getOutputStorage(direction));
            } else {
                assertNull(resolved.dcpAddon$getOutputStorage(direction));
            }
        }
        assertNull(resolved.dcpAddon$getOutputStorage(null));
    }

    @Test
    void resolvedSourceSimulatesAndTransfersThroughTheRealBuffer() {
        Receiver receiver = new Receiver();
        receiver.energy.receiveEnergy(new BigNumber(100), false);
        OriginalRayReceiverBridge resolved = OriginalRayReceiverBridge.resolve(null, BlockPos.ZERO, pos -> receiver);
        IBigNumberEnergyStorage source = resolved.dcpAddon$getOutputStorage(Direction.DOWN);
        BigNumberEnergyBuffer port = new BigNumberEnergyBuffer(() -> { });
        BigNumber requested = new BigNumber(80);

        assertAmount(requested, source.extractEnergy(requested, true));
        assertAmount(new BigNumber(100), receiver.energy.getEnergyStored());
        assertAmount(new BigNumber(100), BigNumberEnergyTransfer.push(source, port, null, null, Long.MAX_VALUE,
                refund -> receiver.energy.receiveEnergy(refund, false)));
        assertTrue(receiver.energy.getEnergyStored().isEmpty());
        assertAmount(new BigNumber(100), port.getEnergyStored());
    }

    private static void assertAmount(BigNumber expected, BigNumber actual) {
        assertEquals(0, expected.compareTo(actual));
    }

    private static final class Receiver implements OriginalRayReceiverBridge {
        private final BigNumberEnergyBuffer energy = new BigNumberEnergyBuffer(() -> { });

        @Override public IBigNumberEnergyStorage dcpAddon$getBigEnergyStorage() { return energy; }
        @Override public IFNEnergyStorage dcpAddon$getFluxEnergyStorage() { return null; }
        @Override public IEnergyStorage dcpAddon$getForgeEnergyStorage() { return null; }
    }
}
