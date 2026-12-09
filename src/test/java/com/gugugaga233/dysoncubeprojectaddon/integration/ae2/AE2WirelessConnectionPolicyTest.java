package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.AE2ConnectionTestSupport.Node;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

class AE2WirelessConnectionPolicyTest {
    @Test
    void discoveryJoinsTheActualLocalGridBeforeReportingConnected() {
        Node local = new Node(true, false);
        Node network = new Node(true, true);

        var result = AE2WirelessTargetResolver.resolveConnection(local.target(), local,
                local::target, network::target);

        assertSame(local.api, result.node());
        assertSame(network.grid, result.grid());
        assertTrue(local.hasWirelessConnection());
        assertEquals(1, local.attempts);
    }

    @Test
    void failedConnectionDoesNotReturnARemoteNetworkAsConnected() {
        Node local = new Node(true, false);
        Node network = new Node(true, true);
        local.acceptConnection = false;

        assertNull(AE2WirelessTargetResolver.resolveConnection(local.target(), local,
                local::target, network::target));
        assertFalse(local.hasWirelessConnection());
    }

    @Test
    void bootingWirelessGridDoesNotSwitchToAnotherPoweredNetwork() {
        Node local = new Node(true, false);
        Node network = new Node(true, true);
        local.active = false;

        assertNull(AE2WirelessTargetResolver.resolveConnection(local.target(), local,
                local::target, network::target));
        assertTrue(local.hasWirelessConnection());
        assertNull(AE2WirelessTargetResolver.resolveConnection(local.target(), local,
                local::target, () -> { throw new AssertionError("must wait for the linked Grid"); }));

        local.active = true;
        assertSame(network.grid, AE2WirelessTargetResolver.resolveConnection(local.target(), local,
                local::target, () -> { throw new AssertionError("must keep the linked Grid"); }).grid());
        assertEquals(1, local.attempts);
    }

    @Test
    void temporaryPowerLossRetainsTheExistingWirelessLink() {
        Node local = new Node(true, false);
        Node network = new Node(true, true);
        assertTrue(local.connectWireless(network.api));
        local.grid = AE2ConnectionTestSupport.grid(false);

        assertNull(AE2WirelessTargetResolver.resolveConnection(local.target(), local,
                local::target, () -> { throw new AssertionError("power loss is not a rebind"); }));
        assertTrue(local.hasWirelessConnection());
        assertEquals(1, local.attempts);
    }

    @Test
    void destroyedTargetAllowsFreshDiscoveryAndReconnection() {
        Node local = new Node(true, false);
        Node original = new Node(true, true);
        Node replacement = new Node(true, true);
        assertTrue(local.connectWireless(original.api));
        local.connections.getFirst().destroy();

        var result = AE2WirelessTargetResolver.resolveConnection(local.target(), local,
                local::target, replacement::target);

        assertSame(replacement.grid, result.grid());
        assertTrue(local.hasWirelessConnection());
        assertEquals(2, local.attempts);
    }

    @Test
    void wiredConnectionWinsFromEveryFaceEvenWhileUnpowered() {
        for (Direction direction : Direction.values()) {
            Node local = new Node(true, false);
            Node cable = new Node(false, false);
            AE2ConnectionTestSupport.connect(local, cable, direction);

            assertNull(AE2WirelessTargetResolver.resolveConnection(local.target(), local,
                    local::target, () -> { throw new AssertionError("must preserve wired network"); }));
            assertEquals(0, local.attempts, direction.name());
        }
    }

    @Test
    void wiredPortChainPreservesItsNetworkInsteadOfSelectingAnotherOne() {
        Node local = new Node(true, false);
        Node port = new Node(true, false);
        Node cable = new Node(false, false);
        AE2ConnectionTestSupport.connect(local, port, Direction.NORTH);
        AE2ConnectionTestSupport.connect(port, cable, Direction.EAST);

        assertNull(AE2WirelessTargetResolver.resolveConnection(local.target(), local,
                local::target, () -> { throw new AssertionError("port has a wired network"); }));
        assertEquals(0, local.attempts);
    }

    @Test
    void connectedDysonPortWithoutAnExternalCableCanDiscoverWirelessNetwork() {
        Node local = new Node(true, false);
        Node port = new Node(true, false);
        Node network = new Node(true, true);
        AE2ConnectionTestSupport.connect(local, port, Direction.NORTH);

        var result = AE2WirelessTargetResolver.resolveConnection(local.target(), local,
                local::target, network::target);

        assertSame(network.grid, result.grid());
        assertTrue(local.hasWirelessConnection());
    }

    @Test
    void waitsForWirelessPortInSamePhysicalComponent() {
        Node local = new Node(true, false);
        Node port = new Node(true, false);
        Node network = new Node(true, true);
        assertTrue(port.connectWireless(network.api));
        AE2ConnectionTestSupport.connect(local, port, Direction.NORTH);

        assertNull(AE2WirelessTargetResolver.resolveConnection(local.target(), local,
                local::target, () -> { throw new AssertionError("peer is already linked"); }));
        assertEquals(0, local.attempts);
    }

    @Test
    void addingWiredConnectionRemovesOnlyTheOwnedWirelessLink() {
        Node local = new Node(true, false);
        Node wireless = new Node(true, true);
        Node cable = new Node(false, true);
        assertTrue(local.connectWireless(wireless.api));
        var wired = AE2ConnectionTestSupport.connect(local, cable, Direction.UP);

        var result = AE2WirelessTargetResolver.resolveConnection(local.target(), local,
                local::target, () -> { throw new AssertionError("wired network wins"); });

        assertSame(local.api, result.node());
        assertFalse(local.hasWirelessConnection());
        assertSame(wired, local.wired.get(Direction.UP));
        assertEquals(1, local.disconnects);
    }

    @Test
    void nodeCreationPendingDoesNotScanOrPretendToBeConnected() {
        Node local = new Node(true, false);
        assertNull(AE2WirelessTargetResolver.resolveConnection(null, local,
                local::target, () -> { throw new AssertionError("local node is not ready"); }));
        assertEquals(0, local.attempts);
    }

    @Test
    void retryScheduleDoesNotSleepWhenNetworkIsMissing() {
        Node local = new Node(true, false);
        var request = local.getTickingRequest(local.api);
        assertEquals(10, request.minTickRate());
        assertEquals(10, request.maxTickRate());
        assertFalse(request.isSleeping());
    }
}
