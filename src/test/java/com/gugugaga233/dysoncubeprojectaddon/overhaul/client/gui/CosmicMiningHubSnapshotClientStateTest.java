package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.network.ClientboundCosmicMiningHubSnapshotPartPacket;
import com.gugugaga233.dysoncubeprojectaddon.network.ClientboundOpenCosmicMiningHubPacket;
import com.gugugaga233.dysoncubeprojectaddon.network.CosmicMiningHubSnapshotProtocol;
import java.util.List;
import org.junit.jupiter.api.Test;

class CosmicMiningHubSnapshotClientStateTest {
    @Test
    void periodicRefreshRetriesThePendingRequestUntilAllPartsComplete() {
        CosmicMiningHubSnapshotClientState state = new CosmicMiningHubSnapshotClientState(
                "minecraft:overworld", 42L);
        long requestId = state.refreshRequest();
        assertTrue(requestId > 0L);
        assertEquals(requestId, state.refreshRequest());
        List<ClientboundCosmicMiningHubSnapshotPartPacket> parts = parts(requestId, 1L);
        assertNull(state.accept(parts.get(0)));
        assertEquals(requestId, state.refreshRequest());
        ClientboundOpenCosmicMiningHubPacket complete = state.accept(parts.get(1));
        assertNotNull(complete);
        assertNotEquals(requestId, state.refreshRequest());
    }

    @Test
    void ae2ReturnAcknowledgesOnlyTheCompleteSnapshotForItsOwnRequest() {
        CosmicMiningHubSnapshotClientState sharedState = new CosmicMiningHubSnapshotClientState(
                "minecraft:overworld", 42L);
        long previousRequestId = sharedState.beginRequest();
        List<ClientboundCosmicMiningHubSnapshotPartPacket> oldParts = parts(previousRequestId, 1L);
        assertNull(sharedState.accept(oldParts.get(0)));
        SnapshotReturnTracker tracker = new SnapshotReturnTracker();
        long returnRequestId = tracker.begin(CosmicMiningHubSnapshotClientState.requestIds());
        sharedState.expectRequest(returnRequestId);
        assertNotEquals(previousRequestId, returnRequestId);
        for (ClientboundCosmicMiningHubSnapshotPartPacket oldPart : oldParts) {
            assertNull(sharedState.accept(oldPart));
        }
        assertTrue(tracker.isPending());
        List<ClientboundCosmicMiningHubSnapshotPartPacket> returnParts = parts(returnRequestId, 2L);
        assertNull(sharedState.accept(returnParts.get(1)));
        assertNull(sharedState.accept(returnParts.get(1)));
        assertTrue(tracker.isPending());
        sharedState.expectRequest(returnRequestId);
        ClientboundOpenCosmicMiningHubPacket complete = sharedState.accept(returnParts.get(0));
        assertNotNull(complete);
        assertTrue(tracker.acknowledge(complete.requestId));
        assertFalse(tracker.isPending());
        assertNull(sharedState.accept(returnParts.get(0)));
        assertNull(sharedState.accept(oldParts.get(1)));
        assertEquals(2L, sharedState.newestSnapshotId());
    }

    @Test
    void reopeningTheSameHubCannotAcceptAResponseForAnEarlierScreen() {
        CosmicMiningHubSnapshotClientState oldState = new CosmicMiningHubSnapshotClientState(
                "minecraft:overworld", 42L);
        long oldRequestId = oldState.beginRequest();
        CosmicMiningHubSnapshotClientState newState = new CosmicMiningHubSnapshotClientState(
                "minecraft:overworld", 42L);
        long newRequestId = newState.beginRequest();
        assertNotEquals(oldRequestId, newRequestId);
        for (ClientboundCosmicMiningHubSnapshotPartPacket oldPart : parts(oldRequestId, 50L)) {
            assertNull(newState.accept(oldPart));
        }
        List<ClientboundCosmicMiningHubSnapshotPartPacket> current = parts(newRequestId, 2L);
        assertNull(newState.accept(current.get(0)));
        assertNotNull(newState.accept(current.get(1)));
    }

    private static List<ClientboundCosmicMiningHubSnapshotPartPacket> parts(long requestId, long snapshotId) {
        ClientboundOpenCosmicMiningHubPacket snapshot = new ClientboundOpenCosmicMiningHubPacket();
        snapshot.blockPos = 42L;
        snapshot.requestId = requestId;
        snapshot.resourceItems = "test:candidate;".repeat(3_000);
        return CosmicMiningHubSnapshotProtocol.split(snapshot, "minecraft:overworld", snapshotId);
    }
}
