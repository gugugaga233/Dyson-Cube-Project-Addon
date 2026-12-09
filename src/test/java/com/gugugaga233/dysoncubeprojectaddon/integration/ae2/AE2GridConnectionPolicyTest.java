package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.api.util.AECableType;
import java.util.EnumSet;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

class AE2GridConnectionPolicyTest {
    @Test
    void exposesEveryFaceAsSmartCableConnection() {
        assertEquals(EnumSet.allOf(Direction.class), AE2GridConnectionPolicy.exposedSides());
        for (Direction direction : Direction.values()) {
            assertEquals(AECableType.SMART, AE2GridConnectionPolicy.cableType(direction));
        }
    }

    @Test
    void followsManagedMachineCyclesWithoutTreatingThemAsExternalNetwork() {
        var local = new AE2ConnectionTestSupport.Node(true, false);
        var firstPort = new AE2ConnectionTestSupport.Node(true, false);
        var secondPort = new AE2ConnectionTestSupport.Node(true, false);
        AE2ConnectionTestSupport.connect(local, firstPort, Direction.NORTH);
        AE2ConnectionTestSupport.connect(firstPort, secondPort, Direction.EAST);
        AE2ConnectionTestSupport.connect(secondPort, local, Direction.SOUTH);

        var connections = AE2GridConnectionPolicy.networkConnections(local.api);

        assertFalse(connections.wired());
        assertFalse(connections.wireless());
    }

    @Test
    void detectsExternalWiredNetworkBehindManagedPort() {
        var local = new AE2ConnectionTestSupport.Node(true, false);
        var port = new AE2ConnectionTestSupport.Node(true, false);
        var cable = new AE2ConnectionTestSupport.Node(false, false);
        AE2ConnectionTestSupport.connect(local, port, Direction.NORTH);
        AE2ConnectionTestSupport.connect(port, cable, Direction.EAST);

        assertTrue(AE2GridConnectionPolicy.networkConnections(local.api).wired());
    }
}
