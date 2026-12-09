package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.networking.GridHelper;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridConnection;
import appeng.api.networking.IGridNode;
import java.util.function.BiFunction;

final class AE2WirelessGridLink {
    private IGridConnection connection;
    private IGridNode localNode;
    private IGridNode targetNode;

    boolean isConnected(IGridNode local) {
        if (connection == null) return false;
        if (local == localNode && containsConnection(localNode, connection)
                && containsConnection(targetNode, connection)) return true;
        connection = null;
        localNode = null;
        targetNode = null;
        return false;
    }

    private static boolean containsConnection(IGridNode node, IGridConnection connection) {
        if (node == null || node.getConnections() == null) return false;
        return node.getConnections().stream().anyMatch(candidate -> candidate == connection);
    }

    boolean connect(IGridNode local, IGridNode target) {
        return connect(local, target, GridHelper::createConnection);
    }

    boolean connect(IGridNode local, IGridNode target,
                    BiFunction<IGridNode, IGridNode, IGridConnection> connectionFactory) {
        if (local == null || target == null || local == target) return false;
        try {
            IGrid localGrid = local.getGrid();
            IGrid targetGrid = target.getGrid();
            if (localGrid != null && localGrid == targetGrid) return true;
            if (targetGrid == null || connectionFactory == null) return false;

            disconnect();
            if (local.getGrid() != null && local.getGrid() == target.getGrid()) return true;
            connection = connectionFactory.apply(local, target);
            if (connection == null) return false;
            localNode = local;
            targetNode = target;
            return true;
        } catch (RuntimeException exception) {
            connection = null;
            localNode = null;
            targetNode = null;
            return false;
        }
    }

    void disconnect() {
        IGridConnection current = connection;
        connection = null;
        localNode = null;
        targetNode = null;
        if (current == null) return;
        try {
            current.destroy();
        } catch (RuntimeException ignored) {
        }
    }
}
