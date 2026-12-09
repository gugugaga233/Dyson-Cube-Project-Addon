package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.networking.IGrid;
import appeng.api.networking.IGridConnection;
import appeng.api.networking.IGridNode;
import appeng.api.networking.energy.IEnergyService;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Direction;

final class AE2ConnectionTestSupport {
    private AE2ConnectionTestSupport() {
    }

    static IGrid grid(boolean powered) {
        IEnergyService energy = (IEnergyService) Proxy.newProxyInstance(
                IEnergyService.class.getClassLoader(), new Class<?>[]{IEnergyService.class},
                (proxy, method, arguments) -> method.getName().equals("isNetworkPowered") ? powered : null);
        return (IGrid) Proxy.newProxyInstance(IGrid.class.getClassLoader(), new Class<?>[]{IGrid.class},
                (proxy, method, arguments) -> method.getName().equals("getEnergyService") ? energy : null);
    }

    static final class Node implements AE2WirelessGridConnection {
        final IGridNode api;
        final List<IGridConnection> connections = new ArrayList<>();
        final Map<Direction, IGridConnection> wired = new EnumMap<>(Direction.class);
        final AE2WirelessGridLink link = new AE2WirelessGridLink();
        IGrid grid;
        boolean active = true;
        boolean acceptConnection = true;
        int attempts;
        int disconnects;

        Node(boolean managed, boolean powered) {
            grid = grid(powered);
            api = (IGridNode) Proxy.newProxyInstance(IGridNode.class.getClassLoader(),
                    new Class<?>[]{IGridNode.class}, (proxy, method, arguments) -> switch (method.getName()) {
                        case "getGrid" -> grid;
                        case "isActive" -> active && grid.getEnergyService().isNetworkPowered();
                        case "isPowered" -> grid.getEnergyService().isNetworkPowered();
                        case "getConnections" -> List.copyOf(connections);
                        case "getInWorldConnections" -> wired;
                        case "getService" -> managed && arguments[0] == AE2WirelessGridConnection.class
                                ? this : null;
                        case "getOwner" -> null;
                        default -> null;
                    });
        }

        AE2WirelessTargetResolver.Target target() {
            return new AE2WirelessTargetResolver.Target(grid, api);
        }

        @Override
        public boolean connectWireless(IGridNode target) {
            attempts++;
            if (!acceptConnection) return false;
            return link.connect(api, target, (local, remote) -> {
                Node peer = ownerOf(remote);
                grid = peer.grid;
                return connect(this, peer, null);
            });
        }

        @Override
        public boolean hasWirelessConnection() {
            return link.isConnected(api);
        }

        @Override
        public void disconnectWireless() {
            disconnects++;
            link.disconnect();
        }
    }

    private static Node ownerOf(IGridNode node) {
        return (Node) node.getService(AE2WirelessGridConnection.class);
    }

    static IGridConnection connect(Node first, Node second, Direction direction) {
        IGridConnection connection = (IGridConnection) Proxy.newProxyInstance(
                IGridConnection.class.getClassLoader(), new Class<?>[]{IGridConnection.class},
                (proxy, method, arguments) -> switch (method.getName()) {
                    case "a" -> first.api;
                    case "b" -> second.api;
                    case "isInWorld" -> direction != null;
                    case "getOtherSide" -> arguments[0] == first.api ? second.api : first.api;
                    case "getDirection" -> direction == null || arguments[0] == first.api
                            ? direction : direction.getOpposite();
                    case "destroy" -> {
                        first.connections.removeIf(candidate -> candidate == proxy);
                        second.connections.removeIf(candidate -> candidate == proxy);
                        first.wired.values().removeIf(candidate -> candidate == proxy);
                        second.wired.values().removeIf(candidate -> candidate == proxy);
                        if (first.connections.isEmpty()) first.grid = grid(false);
                        yield null;
                    }
                    default -> null;
                });
        first.connections.add(connection);
        second.connections.add(connection);
        if (direction != null) {
            first.wired.put(direction, connection);
            second.wired.put(direction.getOpposite(), connection);
        }
        return connection;
    }
}
