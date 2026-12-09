package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.IInWorldGridNodeHost;
import appeng.api.networking.energy.IEnergyService;
import java.util.List;
import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

class AE2WirelessTargetResolverTest {
    @Test
    void discoversConnectedNodeFromEveryFace() {
        for (Direction connectedFace : Direction.values()) {
            IGridNode expected = node(new AtomicBoolean(true), new AtomicBoolean(true));
            IInWorldGridNodeHost host = host(connectedFace, expected);

            assertSame(expected, AE2WirelessTargetResolver.findActiveNode(host), connectedFace.name());
        }
    }

    @Test
    void disconnectAndReconnectAreReflectedByFreshGridLookup() {
        AtomicBoolean active = new AtomicBoolean(true);
        IGridNode node = node(active, new AtomicBoolean(true));
        IInWorldGridNodeHost host = host(Direction.NORTH, node);

        assertSame(node, AE2WirelessTargetResolver.findActiveNode(host));
        active.set(false);
        assertNull(AE2WirelessTargetResolver.findActiveNode(host));
        active.set(true);
        assertSame(node, AE2WirelessTargetResolver.findActiveNode(host));
    }

    @Test
    void ignoresInactiveOrUnpoweredNodes() {
        IInWorldGridNodeHost inactive = host(Direction.UP,
                node(new AtomicBoolean(false), new AtomicBoolean(true)));
        IInWorldGridNodeHost unpowered = host(Direction.DOWN,
                node(new AtomicBoolean(true), new AtomicBoolean(false)));

        assertNull(AE2WirelessTargetResolver.findActiveNode(inactive));
        assertNull(AE2WirelessTargetResolver.findActiveNode(unpowered));
    }

    @Test
    void activeNodeCarriesItsOwningGrid() {
        IGrid expectedGrid = (IGrid) Proxy.newProxyInstance(IGrid.class.getClassLoader(),
                new Class<?>[]{IGrid.class}, (proxy, method, args) -> null);
        IGridNode expectedNode = (IGridNode) Proxy.newProxyInstance(IGridNode.class.getClassLoader(),
                new Class<?>[]{IGridNode.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "isActive", "isPowered" -> true;
                    case "getGrid" -> expectedGrid;
                    default -> null;
                });
        IInWorldGridNodeHost host = host(Direction.NORTH, expectedNode);

        assertSame(expectedGrid, expectedNode.getGrid());
        assertSame(expectedNode, AE2WirelessTargetResolver.findActiveNode(host));
    }

    @Test
    void choosesNearestPoweredNetworkForWirelessDiscovery() {
        IGridNode farther = networkNode(true, true, true);
        IGridNode nearest = networkNode(true, true, true);
        BlockPos origin = new BlockPos(0, 64, 0);

        AE2WirelessTargetResolver.Target target = AE2WirelessTargetResolver.selectNearestNetwork(origin,
                List.of(new AE2WirelessTargetResolver.LocatedNode(new BlockPos(12, 64, 0), farther),
                        new AE2WirelessTargetResolver.LocatedNode(new BlockPos(3, 64, 0), nearest)));

        assertSame(nearest, target.node());
        assertSame(nearest.getGrid(), target.grid());
    }

    @Test
    void wirelessDiscoveryRejectsInactiveUnpoweredAndUnpoweredGridNodes() {
        IGridNode inactive = networkNode(false, true, true);
        IGridNode unpowered = networkNode(true, false, true);
        IGridNode gridUnpowered = networkNode(true, true, false);

        AE2WirelessTargetResolver.Target target = AE2WirelessTargetResolver.selectNearestNetwork(
                new BlockPos(0, 64, 0), List.of(
                        new AE2WirelessTargetResolver.LocatedNode(new BlockPos(1, 64, 0), inactive),
                        new AE2WirelessTargetResolver.LocatedNode(new BlockPos(2, 64, 0), unpowered),
                        new AE2WirelessTargetResolver.LocatedNode(new BlockPos(3, 64, 0), gridUnpowered)));

        assertNull(target);
    }

    @Test
    void discoversMainNodeWhenHostDoesNotExposeSideNodes() {
        IGridNode expected = networkNode(true, true, true);
        assertSame(expected, AE2WirelessTargetResolver.findActiveNode(host(null, expected)));
    }

    @Test
    void equidistantNetworksUseStablePositionOrder() {
        IGridNode west = networkNode(true, true, true);
        IGridNode east = networkNode(true, true, true);
        BlockPos origin = new BlockPos(0, 64, 0);
        var westCandidate = new AE2WirelessTargetResolver.LocatedNode(new BlockPos(-2, 64, 0), west);
        var eastCandidate = new AE2WirelessTargetResolver.LocatedNode(new BlockPos(2, 64, 0), east);

        assertSame(west, AE2WirelessTargetResolver.selectNearestNetwork(origin,
                List.of(eastCandidate, westCandidate)).node());
        assertSame(west, AE2WirelessTargetResolver.selectNearestNetwork(origin,
                List.of(westCandidate, eastCandidate)).node());
    }

    private static IInWorldGridNodeHost host(Direction face, IGridNode node) {
        return (IInWorldGridNodeHost) Proxy.newProxyInstance(IInWorldGridNodeHost.class.getClassLoader(),
                new Class<?>[]{IInWorldGridNodeHost.class}, (proxy, method, args) -> {
                    if (method.getName().equals("getGridNode")) {
                        return args[0] == face ? node : null;
                    }
                    return null;
                });
    }

    private static IGridNode node(AtomicBoolean active, AtomicBoolean powered) {
        IGrid grid = (IGrid) Proxy.newProxyInstance(IGrid.class.getClassLoader(),
                new Class<?>[]{IGrid.class}, (proxy, method, args) -> null);
        return (IGridNode) Proxy.newProxyInstance(IGridNode.class.getClassLoader(),
                new Class<?>[]{IGridNode.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "isActive" -> active.get();
                    case "isPowered" -> powered.get();
                    case "getGrid" -> grid;
                    default -> null;
                });
    }

    private static IGridNode networkNode(boolean active, boolean powered, boolean networkPowered) {
        IEnergyService energy = (IEnergyService) Proxy.newProxyInstance(IEnergyService.class.getClassLoader(),
                new Class<?>[]{IEnergyService.class}, (proxy, method, args) ->
                        method.getName().equals("isNetworkPowered") ? networkPowered : null);
        IGrid grid = (IGrid) Proxy.newProxyInstance(IGrid.class.getClassLoader(),
                new Class<?>[]{IGrid.class}, (proxy, method, args) ->
                        method.getName().equals("getEnergyService") ? energy : null);
        return (IGridNode) Proxy.newProxyInstance(IGridNode.class.getClassLoader(),
                new Class<?>[]{IGridNode.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "isActive" -> active;
                    case "isPowered" -> powered;
                    case "getGrid" -> grid;
                    default -> null;
                });
    }
}
