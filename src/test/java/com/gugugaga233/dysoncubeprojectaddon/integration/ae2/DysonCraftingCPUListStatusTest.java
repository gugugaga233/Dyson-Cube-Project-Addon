package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.api.config.CpuSelectionMode;
import appeng.menu.guisync.DataSynchronization;
import appeng.menu.guisync.GuiSync;
import appeng.menu.me.crafting.CraftingStatusMenu;
import io.netty.buffer.Unpooled;
import it.unimi.dsi.fastutil.shorts.ShortOpenHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import org.junit.jupiter.api.Test;

class DysonCraftingCPUListStatusTest {
    @Test
    void roundTripsEachValidStateAndUnknownSerialDefaultsToOrdinary() {
        for (int flags : List.of(0, 1, 2, 3, 8, 9, 10, 11, 15)) {
            var source = new DysonCraftingCPUListStatus(Map.of(42, DysonCraftingCPUStatus.fromFlags(flags)));
            var buffer = buffer();
            try {
                source.writeToPacket(buffer);
                assertEquals(source, new DysonCraftingCPUListStatus(buffer));
                assertEquals(0, buffer.readableBytes());
                assertEquals(DysonCraftingCPUStatus.NONE, source.get(43));
            } finally {
                buffer.release();
            }
        }
    }

    @Test
    void keepsUnitPresenceIndependentFromEnabledAndActiveBatching() {
        var crafting = new DysonCraftingCPUStatus(true, false, true, false);
        var parallel = new DysonCraftingCPUStatus(false, true, true, false);
        var disabled = new DysonCraftingCPUStatus(true, true, false, false);
        assertTrue(crafting.crafting());
        assertFalse(crafting.parallel());
        assertFalse(parallel.crafting());
        assertTrue(parallel.parallel());
        assertFalse(disabled.batchEnabled());
        assertFalse(disabled.batchAvailable());
        for (int invalid : List.of(-1, 4, 5, 6, 7, 12, 13, 14, 16)) {
            assertThrows(IllegalArgumentException.class, () -> DysonCraftingCPUStatus.fromFlags(invalid));
        }
    }

    @Test
    void serialOrderIsStableAndSnapshotsCannotBeMutated() {
        var source = new DysonCraftingCPUListStatus(Map.of(
                9, new DysonCraftingCPUStatus(false, true, true, false),
                2, new DysonCraftingCPUStatus(true, false, true, false)));
        assertEquals(List.of(2, 9), List.copyOf(source.cpus().keySet()));
        assertThrows(UnsupportedOperationException.class,
                () -> source.cpus().put(10, DysonCraftingCPUStatus.NONE));
    }

    @Test
    void rejectsUnknownVersionOversizedNegativeDuplicateAndInvalidEntries() {
        rejects(buffer -> buffer.writeVarInt(2));
        rejects(buffer -> buffer.writeVarInt(1).writeVarInt(-1));
        rejects(buffer -> buffer.writeVarInt(1).writeVarInt(32769));
        rejects(buffer -> buffer.writeVarInt(1).writeVarInt(1).writeVarInt(0).writeByte(1));
        rejects(buffer -> buffer.writeVarInt(1).writeVarInt(1).writeVarInt(1).writeByte(16));
        rejects(buffer -> buffer.writeVarInt(1).writeVarInt(2)
                .writeVarInt(1).writeByte(1).writeVarInt(1).writeByte(2));
    }

    @Test
    void actualAe2GuiSyncCarriesSeparateMetadataAndClearsRemovedCpu() {
        var server = new SyncFixture();
        var client = new SyncFixture();
        server.status = new DysonCraftingCPUListStatus(Map.of(
                11, new DysonCraftingCPUStatus(true, true, true, true)));
        server.cpuList = new CraftingStatusMenu.CraftingCpuList(List.of(
                new CraftingStatusMenu.CraftingCpuListEntry(11, 1L << 40, 16, null,
                        CpuSelectionMode.ANY, null, 0, 0)));
        var serverSync = new DataSynchronization(server);
        var clientSync = new DataSynchronization(client);
        var buffer = buffer();
        try {
            serverSync.writeFull(buffer);
            clientSync.readUpdate(buffer, new ShortOpenHashSet());
            assertEquals(server.status, client.status);
            assertEquals(server.cpuList, client.cpuList);
            assertEquals(1L << 40, client.cpuList.cpus().getFirst().storage());
            assertEquals(16, client.cpuList.cpus().getFirst().coProcessors());
            buffer.clear();
            server.status = DysonCraftingCPUListStatus.EMPTY;
            server.cpuList = new CraftingStatusMenu.CraftingCpuList(List.of());
            serverSync.writeUpdate(buffer);
            clientSync.readUpdate(buffer, new ShortOpenHashSet());
            assertEquals(DysonCraftingCPUListStatus.EMPTY, client.status);
            assertTrue(client.cpuList.cpus().isEmpty());
        } finally {
            buffer.release();
        }
    }

    private static void rejects(Consumer<RegistryFriendlyByteBuf> writer) {
        var buffer = buffer();
        try {
            writer.accept(buffer);
            assertThrows(IllegalArgumentException.class, () -> new DysonCraftingCPUListStatus(buffer));
        } finally {
            buffer.release();
        }
    }

    private static RegistryFriendlyByteBuf buffer() {
        return new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
    }

    public static final class SyncFixture {
        @GuiSync(DysonCraftingCPUListStatus.SYNC_ID)
        public DysonCraftingCPUListStatus status = DysonCraftingCPUListStatus.EMPTY;
        @GuiSync(8)
        public CraftingStatusMenu.CraftingCpuList cpuList = new CraftingStatusMenu.CraftingCpuList(List.of());
    }
}
