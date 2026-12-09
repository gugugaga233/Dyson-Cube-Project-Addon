package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.*;

import appeng.api.networking.IGrid;
import appeng.api.networking.IGridConnection;
import appeng.api.networking.IGridNode;
import appeng.api.networking.energy.IEnergyService;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.AE2StorageCellTarget;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.AbsoluteMiningInventory;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingExportSettings;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingExportSettings.Kind;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.BigNumber;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;

class MiningHubAE2OutputTest {
    private static final ResourceLocation IRON = new ResourceLocation("minecraft", "iron_ingot");

    @Test
    void finiteExportReservesBeforeDeliveryAndRestoresUnacceptedRemainder() {
        var ledger = new AbsoluteMiningInventory();
        ledger.addItem(new ItemStack(Items.IRON_INGOT), BigNumber.valueOf(40));
        assertEquals(7, MiningHubAE2Output.transferFinite(ledger, IRON, true, 20, offered -> {
            assertEquals(20, offered);
            assertEquals(0, ledger.getItemAmount(IRON).compareTo(BigNumber.valueOf(20)));
            return 7;
        }));
        assertEquals(0, ledger.getItemAmount(IRON).compareTo(BigNumber.valueOf(33)));
        assertEquals(0, MiningHubAE2Output.transferFinite(ledger, IRON, true, 11, offered -> 0));
        var restored = new AbsoluteMiningInventory();
        restored.load(ledger.save());
        assertEquals(0, restored.getItemAmount(IRON).compareTo(BigNumber.valueOf(33)));
    }

    @Test
    void exactExportQuotaAndSelectedDriveCellSurviveNbtReload() {
        var settings = new OreProcessingExportSettings();
        var ledger = new AbsoluteMiningInventory();
        var exact = BigNumber.scientific("1", 1000);
        ledger.addItem(new ItemStack(Items.IRON_INGOT), exact);
        assertTrue(settings.quoteExact(IRON, Kind.MINED_ITEM, exact).isZero());
        assertTrue(settings.configure(IRON, Kind.MINED_ITEM, true, "1e1000"));
        var target = new AE2StorageCellTarget("minecraft:overworld", BlockPos.ZERO.asLong(),
                3, "minecraft:paper", UUID.randomUUID().toString());
        assertTrue(settings.setCellTarget(IRON, Kind.MINED_ITEM, target));
        assertTrue(settings.configureAll(Map.of(Kind.MINED_ITEM, List.of(IRON)), true, "1e1000"));
        var stack = new ItemStack(Items.PAPER);
        var cell = new DysonStorageCellInventory(stack, null);
        var moved = DysonExactNetworkTransfer.transferLedgerEntry(ledger, true, cell, IRON,
                settings.quoteExact(IRON, Kind.MINED_ITEM, exact));
        settings.recordTransferredExact(IRON, Kind.MINED_ITEM, moved.exactNumber());
        assertTrue(ledger.getItemAmount(IRON).isZero());

        var restored = new OreProcessingExportSettings();
        restored.load(settings.save());
        assertEquals(target, restored.cellTarget(IRON, Kind.MINED_ITEM));
        assertTrue(restored.quoteExact(IRON, Kind.MINED_ITEM, exact).isZero());
        assertEquals(0, new DysonStorageCellInventory(ItemStack.of(stack.save(new CompoundTag())), null)
                .getTotalAmount().compareTo(moved));
        assertTrue(restored.reset(IRON, Kind.MINED_ITEM));
        assertEquals(0, restored.quoteExact(IRON, Kind.MINED_ITEM, exact).compareTo(exact));
    }

    @Test
    void inactiveLocalNodeCanJoinAndWiredConnectionDiscardsWirelessLink() {
        IEnergyService energy = proxy(IEnergyService.class, (instance, method, args) -> true);
        IGrid grid = proxy(IGrid.class, (instance, method, args) -> energy);
        IGridNode remote = node(grid, true, null, Map.of());
        var discovered = new AE2WirelessTargetResolver.Target(grid, remote);
        var connectCount = new AtomicInteger();
        var disconnectCount = new AtomicInteger();
        AE2WirelessGridConnection bridge = new AE2WirelessGridConnection() {
            private boolean connected;
            @Override public boolean connectWireless(IGridNode target) {
                assertSame(remote, target);
                connectCount.incrementAndGet();
                return connected = true;
            }
            @Override public boolean hasWirelessConnection() { return connected; }
            @Override public void disconnectWireless() { connected = false; disconnectCount.incrementAndGet(); }
        };
        var inactive = new AE2WirelessTargetResolver.Target(null, node(null, false, bridge, Map.of()));
        var active = new AE2WirelessTargetResolver.Target(grid, node(grid, true, bridge, Map.of()));
        assertSame(active, AE2WirelessTargetResolver.resolveConnection(inactive, () -> active, () -> discovered));
        assertEquals(1, connectCount.get());
        IGridConnection cable = proxy(IGridConnection.class, (instance, method, args) -> remote);
        var wired = new AE2WirelessTargetResolver.Target(grid,
                node(grid, true, bridge, Map.of(Direction.NORTH, cable)));
        assertSame(wired, AE2WirelessTargetResolver.resolveConnection(wired, () -> wired,
                () -> fail("Discovery cannot run on the wired branch")));
        assertEquals(1, disconnectCount.get());
    }

    private static IGridNode node(IGrid grid, boolean active, AE2WirelessGridConnection bridge,
                                  Map<Direction, IGridConnection> wired) {
        return proxy(IGridNode.class, (instance, method, arguments) -> switch (method.getName()) {
            case "getGrid" -> grid;
            case "isActive", "isPowered" -> active;
            case "getService" -> bridge;
            case "getInWorldConnections" -> wired;
            default -> throw new AssertionError(method.getName());
        });
    }

    private static <T> T proxy(Class<T> type, InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler));
    }
}
