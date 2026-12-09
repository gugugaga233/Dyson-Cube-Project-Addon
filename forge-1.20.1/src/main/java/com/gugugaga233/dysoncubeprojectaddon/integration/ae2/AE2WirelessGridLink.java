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
        if (connection != null && local == localNode
                && containsConnection(localNode, connection)
                && containsConnection(targetNode, connection)) return true;
        clear();
        return false;
    }

    boolean connect(IGridNode local, IGridNode target) {
        return connect(local, target, GridHelper::createConnection);
    }

    boolean connect(IGridNode local, IGridNode target,
                    BiFunction<IGridNode, IGridNode, IGridConnection> factory) {
        if (local == null || target == null || local == target) return false;
        try {
            IGrid localGrid = local.getGrid();
            IGrid targetGrid = target.getGrid();
            if (localGrid != null && localGrid == targetGrid) return true;
            if (targetGrid == null || factory == null) return false;
            disconnect();
            connection = factory.apply(local, target);
            if (connection == null) {
                clear();
                return false;
            }
            localNode = local;
            targetNode = target;
            return true;
        } catch (RuntimeException failure) {
            clear();
            return false;
        }
    }

    void disconnect() {
        IGridConnection current = connection;
        clear();
        if (current != null) {
            try {
                current.destroy();
            } catch (RuntimeException ignored) {
            }
        }
    }

    private static boolean containsConnection(IGridNode node, IGridConnection candidate) {
        return node != null && node.getConnections() != null
                && node.getConnections().stream().anyMatch(connection -> connection == candidate);
    }

    private void clear() {
        connection = null;
        localNode = null;
        targetNode = null;
    }
}
