package com.gugugaga233.dysoncubeprojectaddon.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

class BiologicalHubPacketDispatchTest {
    @Test
    void bothHubSnapshotsReachTheRegisteredBiologicalClientHandler() throws ReflectiveOperationException {
        Consumer<ClientboundOpenBiologicalHubPacket> originalHandler = biologicalHandler();
        List<ClientboundOpenBiologicalHubPacket> delivered = new ArrayList<>();
        ClientboundOpenBiologicalHubPacket catchSnapshot = catchSnapshot();
        ClientboundOpenBiologicalHubPacket processingSnapshot = processingSnapshot();
        try {
            ClientPacketDispatcher.setBiologicalHubHandler(delivered::add);

            ClientPacketDispatcher.handle(catchSnapshot);
            ClientPacketDispatcher.handle(processingSnapshot);

            assertEquals(2, delivered.size());
            assertSame(catchSnapshot, delivered.get(0));
            assertSame(processingSnapshot, delivered.get(1));
            assertFalse(delivered.get(0).processing);
            assertTrue(delivered.get(1).processing);
            assertEquals(17L, delivered.get(0).requestId);
            assertEquals(18L, delivered.get(1).requestId);
        } finally {
            ClientPacketDispatcher.setBiologicalHubHandler(originalHandler);
        }
    }

    @Test
    void bothSnapshotConstructorsKeepUnlockedSeparateFromEnabled() {
        for (ClientboundOpenBiologicalHubPacket snapshot : List.of(catchSnapshot(), processingSnapshot())) {
            assertTrue(snapshot.ascensionUnlocked);
            assertFalse(snapshot.ascension);
            assertTrue(snapshot.running);
        }
    }

    @Test
    void upgradePriceAndActualBatchMetricsSurviveJointPageSnapshotRoundTrip() {
        ClientboundOpenBiologicalHubPacket packet = catchSnapshot();
        packet.parallelLevel = "1";
        packet.parallelCapacity = "1E8";
        packet.energyPerFullBatch = "1E13";
        packet.upgradeCost = "1E8";
        packet.upgradeAffordable = true;

        ClientboundOpenBiologicalHubPacket restored = ClientboundOpenBiologicalHubPacket.fromSnapshotTag(
                packet.blockPos, packet.toSnapshotTag());

        assertEquals("1", restored.parallelLevel);
        assertEquals("1E8", restored.parallelCapacity);
        assertEquals("1E13", restored.energyPerFullBatch);
        assertEquals("1E8", restored.upgradeCost);
        assertTrue(restored.upgradeAffordable);
    }

    private static ClientboundOpenBiologicalHubPacket catchSnapshot() {
        return new ClientboundOpenBiologicalHubPacket(BlockPos.ZERO.asLong(), false,
                "minecraft:pig", "minecraft:pig;minecraft:cow", "target_selected",
                "0", "0", "0", "0", "0", true, true, false, "", 0L, false, 17L);
    }

    private static ClientboundOpenBiologicalHubPacket processingSnapshot() {
        return new ClientboundOpenBiologicalHubPacket(BlockPos.ZERO.asLong(), true,
                "minecraft:pig", "", new CompoundTag(), -1, "no_input",
                "0", "0", "0", "0", "0", true, false, true, "", 0L, false, 18L);
    }

    @SuppressWarnings("unchecked")
    private static Consumer<ClientboundOpenBiologicalHubPacket> biologicalHandler()
            throws ReflectiveOperationException {
        Field field = ClientPacketDispatcher.class.getDeclaredField("biologicalHub");
        field.setAccessible(true);
        return (Consumer<ClientboundOpenBiologicalHubPacket>) field.get(null);
    }
}
