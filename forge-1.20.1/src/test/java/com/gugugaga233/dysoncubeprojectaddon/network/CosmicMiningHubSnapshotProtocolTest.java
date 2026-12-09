package com.gugugaga233.dysoncubeprojectaddon.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.lang.reflect.Field;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

class CosmicMiningHubSnapshotProtocolTest {
    @Test
    void splitsUtfFieldsAtTheExactLengthBoundary() {
        for (int length : List.of(29_999, 30_000, 30_001)) {
            String value = "x".repeat(length);
            List<String> chunks = CosmicMiningHubSnapshotProtocol.splitUtf(value);

            assertEquals(length == 30_001 ? 2 : 1, chunks.size());
            assertTrue(chunks.stream().allMatch(chunk -> chunk.length() <= 30_000));
            assertEquals(value, String.join("", chunks));
        }
    }

    @Test
    void preservesConstructorValuesAndAllSnapshotFieldsAtEveryBoundary() throws IllegalAccessException {
        for (int length : List.of(29_999, 30_000, 30_001)) {
            String value = "x".repeat(length);
            ClientboundOpenCosmicMiningHubPacket source = snapshot(42L, 91L, value, value, value);
            source.ae2ItemRules = value;
            source.ae2ProcessedItemRules = value;
            source.ae2FluidRules = value;
            source.ae2StorageCells = value;
            source.botaniaManaBuffer = value;
            source.botaniaManaAvailable = true;
            source.oreMode = "gregtech";
            source.gregTechMiningAvailable = true;
            source.resourceLightning = value;
            source.lightningInventory = value;
            source.legacyLightningInventory = value;
            source.inventory = value;
            source.fluids = value;
            source.energySources = value;
            assertEquals(value, source.resourceItems);
            assertEquals(value, source.processedResourceItems);
            assertEquals(value, source.resourceFluids);
            CosmicMiningHubSnapshotAssembler assembler = new CosmicMiningHubSnapshotAssembler(
                    "minecraft:overworld", 42L, 0L);
            assembler.expectRequest(91L);
            List<ClientboundCosmicMiningHubSnapshotPartPacket> packets =
                    CosmicMiningHubSnapshotProtocol.split(source, "minecraft:overworld", 1L);
            ClientboundOpenCosmicMiningHubPacket completed = null;
            for (ClientboundCosmicMiningHubSnapshotPartPacket packet : packets) {
                ClientboundOpenCosmicMiningHubPacket result = assembler.accept(wireRoundTrip(packet));
                if (result != null) completed = result;
            }

            assertNotNull(completed);
            for (Field field : ClientboundOpenCosmicMiningHubPacket.class.getFields()) {
                assertEquals(field.get(source), field.get(completed), field.getName());
            }
        }
    }

    @Test
    void utfSplittingPreservesMultibyteTextAndSurrogatePairs() {
        String value = "中".repeat(29_999) + "\uD83D\uDE80" + "文".repeat(30_001);
        List<String> chunks = CosmicMiningHubSnapshotProtocol.splitUtf(value);
        assertEquals(3, chunks.size());
        assertEquals(29_999, chunks.get(0).length());
        assertEquals(value, String.join("", chunks));
        for (String chunk : chunks) {
            assertFalse(Character.isHighSurrogate(chunk.charAt(chunk.length() - 1)));
            ClientboundCosmicMiningHubSnapshotPartPacket packet =
                    new ClientboundCosmicMiningHubSnapshotPartPacket("minecraft:overworld", 42L,
                            91L, 1L, 0, 1, chunk);
            assertEquals(chunk, wireRoundTrip(packet).payload);
        }
    }

    @Test
    void reassemblesEveryCandidateListFromOutOfOrderDuplicateParts() {
        ClientboundOpenCosmicMiningHubPacket source = snapshot(42L, 91L,
                "item;".repeat(9_000), "processed;".repeat(4_000), "fluid;".repeat(7_000));
        List<ClientboundCosmicMiningHubSnapshotPartPacket> parts =
                CosmicMiningHubSnapshotProtocol.split(source, "minecraft:overworld", 1L);
        assertTrue(parts.size() > 2);
        assertTrue(parts.stream().allMatch(part -> part.payload.length() <= 30_000));

        CosmicMiningHubSnapshotAssembler assembler = new CosmicMiningHubSnapshotAssembler(
                "minecraft:overworld", 42L, 0L);
        assembler.expectRequest(91L);
        List<ClientboundCosmicMiningHubSnapshotPartPacket> shuffled = new ArrayList<>(parts);
        Collections.reverse(shuffled);
        ClientboundOpenCosmicMiningHubPacket completed = null;
        for (ClientboundCosmicMiningHubSnapshotPartPacket part : shuffled) {
            ClientboundOpenCosmicMiningHubPacket result = assembler.accept(part);
            if (result != null) completed = result;
            if (part.partIndex == 1) assertNull(assembler.accept(part));
        }

        assertNotNull(completed);
        assertEquals(source.resourceItems, completed.resourceItems);
        assertEquals(source.processedResourceItems, completed.processedResourceItems);
        assertEquals(source.resourceFluids, completed.resourceFluids);
        assertEquals(source.blockPos, completed.blockPos);
        assertEquals(source.requestId, completed.requestId);
        assertNull(assembler.accept(shuffled.get(shuffled.size() - 1)));
    }

    @Test
    void rejectsExpiredRequestsAndSnapshotsAfterANewerSnapshotCompletes() {
        CosmicMiningHubSnapshotAssembler assembler = new CosmicMiningHubSnapshotAssembler(
                "minecraft:overworld", 42L, 0L);
        assembler.expectRequest(20L);
        List<ClientboundCosmicMiningHubSnapshotPartPacket> expiredRequest = parts(19L, 2L, "old-request");
        assertNull(assembler.accept(expiredRequest.get(0)));

        String expiredResourceIds = "e".repeat(30_001);
        String currentResourceIds = "c".repeat(30_001);
        List<ClientboundCosmicMiningHubSnapshotPartPacket> expiredSnapshot =
                parts(20L, 4L, expiredResourceIds);
        List<ClientboundCosmicMiningHubSnapshotPartPacket> currentSnapshot =
                parts(20L, 5L, currentResourceIds);
        assertNull(assembler.accept(currentSnapshot.get(0)));
        ClientboundOpenCosmicMiningHubPacket current = assembler.accept(currentSnapshot.get(1));
        assertNotNull(current);
        assertEquals(currentResourceIds, current.resourceItems);
        assertEquals(5L, assembler.newestSnapshotId());

        for (ClientboundCosmicMiningHubSnapshotPartPacket part : expiredSnapshot) {
            assertNull(assembler.accept(part));
        }
        assertEquals(5L, assembler.newestSnapshotId());
        assertFalse(assembler.matches("minecraft:the_nether", 42L));
        assertFalse(assembler.matches("minecraft:overworld", 43L));
    }

    @Test
    void newerRequestDiscardsAnIncompleteOlderAssembly() {
        CosmicMiningHubSnapshotAssembler assembler = new CosmicMiningHubSnapshotAssembler(
                "minecraft:overworld", 42L, 0L);
        assembler.expectRequest(30L);
        List<ClientboundCosmicMiningHubSnapshotPartPacket> oldRequest =
                parts(30L, 10L, "o".repeat(30_001));
        assertNull(assembler.accept(oldRequest.get(0)));

        assembler.expectRequest(31L);
        for (ClientboundCosmicMiningHubSnapshotPartPacket part : oldRequest) {
            assertNull(assembler.accept(part));
        }
        String newRequestIds = "n".repeat(30_001);
        List<ClientboundCosmicMiningHubSnapshotPartPacket> newRequest = parts(31L, 11L, newRequestIds);
        assertNull(assembler.accept(newRequest.get(0)));
        ClientboundOpenCosmicMiningHubPacket completed = assembler.accept(newRequest.get(1));
        assertNotNull(completed);
        assertEquals(newRequestIds, completed.resourceItems);
    }

    @Test
    void newerSnapshotSupersedesAPartiallyReceivedSnapshotWithoutMixingParts() {
        CosmicMiningHubSnapshotAssembler assembler = new CosmicMiningHubSnapshotAssembler(
                "minecraft:overworld", 42L, 0L);
        assembler.expectRequest(10L);
        List<ClientboundCosmicMiningHubSnapshotPartPacket> oldParts = parts(10L, 1L, "o".repeat(60_001));
        String currentIds = "n".repeat(60_001);
        List<ClientboundCosmicMiningHubSnapshotPartPacket> newParts = parts(10L, 2L, currentIds);
        assertNull(assembler.accept(oldParts.get(0)));
        assertNull(assembler.accept(newParts.get(2)));
        assertNull(assembler.accept(oldParts.get(1)));
        assertNull(assembler.accept(newParts.get(0)));
        assertNull(assembler.accept(oldParts.get(2)));
        ClientboundOpenCosmicMiningHubPacket completed = assembler.accept(newParts.get(1));
        assertNotNull(completed);
        assertEquals(currentIds, completed.resourceItems);
        for (ClientboundCosmicMiningHubSnapshotPartPacket part : oldParts) assertNull(assembler.accept(part));
        for (ClientboundCosmicMiningHubSnapshotPartPacket part : newParts) assertNull(assembler.accept(part));
    }

    @Test
    void rejectsWrongContextMalformedPartsAndConflictingDuplicates() {
        CosmicMiningHubSnapshotAssembler assembler = new CosmicMiningHubSnapshotAssembler(
                "minecraft:overworld", 42L, 0L);
        assembler.expectRequest(10L);
        List<ClientboundCosmicMiningHubSnapshotPartPacket> packets = parts(10L, 1L, "x".repeat(30_001));
        ClientboundCosmicMiningHubSnapshotPartPacket wrongDimension = wireRoundTrip(packets.get(0));
        wrongDimension.dimension = "minecraft:the_nether";
        assertNull(assembler.accept(wrongDimension));
        ClientboundCosmicMiningHubSnapshotPartPacket wrongPosition = wireRoundTrip(packets.get(0));
        wrongPosition.blockPos++;
        assertNull(assembler.accept(wrongPosition));
        ClientboundCosmicMiningHubSnapshotPartPacket invalidIndex = wireRoundTrip(packets.get(0));
        invalidIndex.partIndex = invalidIndex.partCount;
        assertNull(assembler.accept(invalidIndex));
        ClientboundCosmicMiningHubSnapshotPartPacket oversized = wireRoundTrip(packets.get(0));
        oversized.payload = "x".repeat(30_001);
        assertNull(assembler.accept(oversized));
        assertEquals(0L, assembler.newestSnapshotId());

        assertNull(assembler.accept(packets.get(0)));
        ClientboundCosmicMiningHubSnapshotPartPacket conflicting = wireRoundTrip(packets.get(0));
        conflicting.payload = "conflicting payload";
        assertNull(assembler.accept(conflicting));
        for (ClientboundCosmicMiningHubSnapshotPartPacket packet : packets) assertNull(assembler.accept(packet));
        assertNotNull(assembler.accept(parts(10L, 2L, "valid").get(0)));
    }

    @Test
    void openingSnapshotHonorsThePreviousSessionWatermark() {
        CosmicMiningHubSnapshotAssembler assembler = new CosmicMiningHubSnapshotAssembler(
                "minecraft:overworld", 42L, 5L);
        assertNull(assembler.accept(parts(0L, 4L, "old").get(0)));
        assertNull(assembler.accept(parts(0L, 5L, "duplicate").get(0)));
        assertNotNull(assembler.accept(parts(0L, 6L, "new").get(0)));
        assertNull(assembler.accept(parts(0L, 6L, "new").get(0)));
    }

    @Test
    void retryingTheSameRequestKeepsItsIncompleteParts() {
        CosmicMiningHubSnapshotAssembler assembler = new CosmicMiningHubSnapshotAssembler(
                "minecraft:overworld", 42L, 0L);
        assembler.expectRequest(10L);
        List<ClientboundCosmicMiningHubSnapshotPartPacket> packets = parts(10L, 1L, "x".repeat(30_001));
        assertNull(assembler.accept(packets.get(0)));
        assembler.expectRequest(10L);
        assertNotNull(assembler.accept(packets.get(1)));
    }

    @Test
    void emptyCandidateListsReplaceThePreviousSnapshotOnlyWhenComplete() {
        CosmicMiningHubSnapshotAssembler assembler = new CosmicMiningHubSnapshotAssembler(
                "minecraft:overworld", 42L, 0L);
        assembler.expectRequest(10L);
        assertNotNull(assembler.accept(parts(10L, 1L, "old").get(0)));
        ClientboundOpenCosmicMiningHubPacket empty = assembler.accept(parts(10L, 2L, "").get(0));
        assertNotNull(empty);
        assertEquals("", empty.resourceItems);
        assertEquals("", empty.processedResourceItems);
        assertEquals("", empty.resourceFluids);
    }

    @Test
    void conflictingPartCountsAndMismatchedPayloadIdentityCannotComplete() {
        CosmicMiningHubSnapshotAssembler assembler = new CosmicMiningHubSnapshotAssembler(
                "minecraft:overworld", 42L, 0L);
        assembler.expectRequest(10L);
        List<ClientboundCosmicMiningHubSnapshotPartPacket> packets = parts(10L, 1L, "x".repeat(30_001));
        assertNull(assembler.accept(packets.get(0)));
        ClientboundCosmicMiningHubSnapshotPartPacket conflictingCount = wireRoundTrip(packets.get(1));
        conflictingCount.partCount++;
        assertNull(assembler.accept(conflictingCount));
        assertNull(assembler.accept(packets.get(1)));
        ClientboundCosmicMiningHubSnapshotPartPacket wrongIdentity = parts(11L, 2L, "wrong request").get(0);
        wrongIdentity.requestId = 10L;
        assertNull(assembler.accept(wrongIdentity));
        ClientboundCosmicMiningHubSnapshotPartPacket malformed = parts(10L, 3L, "bad json").get(0);
        malformed.payload = "{";
        assertNull(assembler.accept(malformed));
        assertNotNull(assembler.accept(parts(10L, 4L, "valid").get(0)));
    }

    private static ClientboundCosmicMiningHubSnapshotPartPacket wireRoundTrip(
            ClientboundCosmicMiningHubSnapshotPartPacket packet) {
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            packet.toBytes(buffer);
            ClientboundCosmicMiningHubSnapshotPartPacket decoded = new ClientboundCosmicMiningHubSnapshotPartPacket();
            decoded.fromBytes(buffer);
            assertEquals(0, buffer.readableBytes());
            assertEquals(packet.dimension, decoded.dimension);
            assertEquals(packet.blockPos, decoded.blockPos);
            assertEquals(packet.requestId, decoded.requestId);
            assertEquals(packet.snapshotId, decoded.snapshotId);
            assertEquals(packet.partIndex, decoded.partIndex);
            assertEquals(packet.partCount, decoded.partCount);
            assertEquals(packet.payload, decoded.payload);
            return decoded;
        } finally {
            buffer.release();
        }
    }

    private static List<ClientboundCosmicMiningHubSnapshotPartPacket> parts(
            long requestId, long snapshotId, String itemIds) {
        return CosmicMiningHubSnapshotProtocol.split(
                snapshot(42L, requestId, itemIds, "", ""), "minecraft:overworld", snapshotId);
    }

    private static ClientboundOpenCosmicMiningHubPacket snapshot(
            long blockPos, long requestId, String items, String processedItems, String fluids) {
        return new ClientboundOpenCosmicMiningHubPacket(blockPos,
                "silicate", "10", "9", "90", false, "1", "0", "100.0", "1", "0", "0", 0,
                1, "single_planet", "0.1", "1", "1", "1000", true, false, true,
                "stopped", "", "", items, fluids, "", "", "minecraft:overworld", 0L, false,
                "", "", processedItems, "", 0, requestId);
    }
}
