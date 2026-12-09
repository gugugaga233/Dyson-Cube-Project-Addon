package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.api.networking.IGrid;
import appeng.api.networking.IGridConnection;
import appeng.api.networking.IGridNode;
import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class AE2WirelessGridLinkTest {
    @Test
    void connectsRemoteGridAndDestroysOldLinkBeforeRebinding() {
        AE2WirelessGridLink link = new AE2WirelessGridLink();
        IGridNode local = node(grid());
        IGridNode firstTarget = node(grid());
        IGridNode secondTarget = node(grid());
        AtomicInteger created = new AtomicInteger();
        AtomicInteger destroyed = new AtomicInteger();

        assertTrue(link.connect(local, firstTarget, (from, to) -> connection(created, destroyed)));
        assertTrue(link.connect(local, secondTarget, (from, to) -> connection(created, destroyed)));
        link.disconnect();
        link.disconnect();

        assertEquals(2, created.get());
        assertEquals(2, destroyed.get());
    }

    @Test
    void doesNotCreateConnectionWhenNodesAlreadyShareGrid() {
        AE2WirelessGridLink link = new AE2WirelessGridLink();
        IGrid shared = grid();
        AtomicInteger created = new AtomicInteger();

        assertTrue(link.connect(node(shared), node(shared), (from, to) -> {
            created.incrementAndGet();
            return connection(new AtomicInteger(), new AtomicInteger());
        }));
        assertEquals(0, created.get());
    }

    @Test
    void keepsWirelessHandleWhenLinkedNodesShareGrid() {
        AE2WirelessGridLink link = new AE2WirelessGridLink();
        AtomicInteger destroyed = new AtomicInteger();
        IGridNode local = node(grid());

        assertTrue(link.connect(local, node(grid()), (from, to) ->
                connection(new AtomicInteger(), destroyed)));
        assertTrue(link.connect(local, node(local.getGrid()), (from, to) -> {
            throw new AssertionError("same-grid nodes must not create a connection");
        }));
        assertEquals(0, destroyed.get());
        link.disconnect();

        assertEquals(1, destroyed.get());
    }

    @Test
    void allowsUnattachedLocalNodeToJoinAnAttachedGrid() {
        AE2WirelessGridLink link = new AE2WirelessGridLink();
        AtomicReference<IGrid> localGrid = new AtomicReference<>();
        IGridNode local = node(localGrid);
        IGridNode target = node(new AtomicReference<>(grid()));
        AtomicInteger created = new AtomicInteger();

        assertTrue(link.connect(local, target, (from, to) -> {
            created.incrementAndGet();
            localGrid.set(target.getGrid());
            return connection(new AtomicInteger(), new AtomicInteger());
        }));

        assertEquals(1, created.get());
        assertSame(target.getGrid(), local.getGrid());
    }

    @Test
    void rejectsTargetWithoutGridMembership() {
        AE2WirelessGridLink link = new AE2WirelessGridLink();
        AtomicInteger created = new AtomicInteger();

        assertFalse(link.connect(node(grid()), node((IGrid) null), (from, to) -> {
            created.incrementAndGet();
            return connection(new AtomicInteger(), new AtomicInteger());
        }));
        assertEquals(0, created.get());
    }

    @Test
    void reportsConnectionFailureWithoutRetainingALink() {
        AE2WirelessGridLink link = new AE2WirelessGridLink();

        assertFalse(link.connect(node(grid()), node(grid()), (from, to) -> {
            throw new IllegalStateException("connection rejected");
        }));

        AtomicInteger created = new AtomicInteger();
        assertTrue(link.connect(node(grid()), node(grid()), (from, to) ->
                connection(created, new AtomicInteger())));
        assertEquals(1, created.get());
    }

    private static IGrid grid() {
        return (IGrid) Proxy.newProxyInstance(IGrid.class.getClassLoader(),
                new Class<?>[]{IGrid.class}, (proxy, method, args) -> null);
    }

    private static IGridNode node(IGrid grid) {
        return node(new AtomicReference<>(grid));
    }

    private static IGridNode node(AtomicReference<IGrid> grid) {
        return (IGridNode) Proxy.newProxyInstance(IGridNode.class.getClassLoader(),
                new Class<?>[]{IGridNode.class}, (proxy, method, args) ->
                        method.getName().equals("getGrid") ? grid.get() : null);
    }

    private static IGridConnection connection(AtomicInteger created, AtomicInteger destroyed) {
        created.incrementAndGet();
        return (IGridConnection) Proxy.newProxyInstance(IGridConnection.class.getClassLoader(),
                new Class<?>[]{IGridConnection.class}, (proxy, method, args) -> {
                    if (method.getName().equals("destroy")) destroyed.incrementAndGet();
                    return null;
                });
    }
}
