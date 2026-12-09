package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.networking.IGridConnection;
import appeng.api.networking.IGridNode;
import appeng.api.util.AECableType;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.EnumSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.Direction;

final class AE2GridConnectionPolicy {
    private AE2GridConnectionPolicy() {
    }

    static EnumSet<Direction> exposedSides() {
        return EnumSet.allOf(Direction.class);
    }

    static AECableType cableType(Direction direction) {
        return AECableType.SMART;
    }

    static NetworkConnections networkConnections(IGridNode local) {
        if (local == null) return new NetworkConnections(false, false);
        Set<IGridNode> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        ArrayDeque<IGridNode> pending = new ArrayDeque<>();
        pending.add(local);
        boolean wireless = false;
        while (!pending.isEmpty()) {
            IGridNode node = pending.removeFirst();
            if (!visited.add(node)) continue;
            AE2WirelessGridConnection bridge = node.getService(AE2WirelessGridConnection.class);
            if (bridge != null && bridge.hasWirelessConnection()) wireless = true;
            Map<Direction, IGridConnection> connections = node.getInWorldConnections();
            if (connections == null) continue;
            for (IGridConnection connection : connections.values()) {
                if (connection == null) continue;
                IGridNode adjacent = connection.getOtherSide(node);
                if (adjacent == null) continue;
                if (adjacent.getService(AE2WirelessGridConnection.class) == null) {
                    return new NetworkConnections(true, wireless);
                }
                pending.addLast(adjacent);
            }
        }
        return new NetworkConnections(false, wireless);
    }

    record NetworkConnections(boolean wired, boolean wireless) {
    }
}
