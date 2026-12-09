package com.gugugaga233.dysoncubeprojectaddon.network;

import com.google.gson.JsonParseException;
import java.util.HashMap;
import java.util.Map;

public final class CosmicMiningHubSnapshotAssembler {
    private final String dimension;
    private final long blockPos;
    private final Map<Integer, String> parts = new HashMap<>();
    private long requestId;
    private long newestSnapshotId;
    private long assemblingSnapshotId;
    private int partCount;
    private long characterCount;

    public CosmicMiningHubSnapshotAssembler(String dimension, long blockPos, long snapshotFloor) {
        this.dimension = dimension;
        this.blockPos = blockPos;
        newestSnapshotId = snapshotFloor;
    }

    public boolean matches(String dimension, long blockPos) {
        return this.dimension.equals(dimension) && this.blockPos == blockPos;
    }

    public long requestId() {
        return requestId;
    }

    public long newestSnapshotId() {
        return newestSnapshotId;
    }

    public void expectRequest(long requestId) {
        if (requestId <= 0L) throw new IllegalArgumentException("Request id must be positive");
        if (this.requestId == requestId) return;
        this.requestId = requestId;
        discardParts();
    }

    public ClientboundOpenCosmicMiningHubPacket accept(ClientboundCosmicMiningHubSnapshotPartPacket part) {
        if (!CosmicMiningHubSnapshotProtocol.isValidPart(part)
                || !matches(part.dimension, part.blockPos) || part.requestId != requestId
                || part.snapshotId < newestSnapshotId) {
            return null;
        }
        if (part.snapshotId > newestSnapshotId) {
            discardParts();
            newestSnapshotId = part.snapshotId;
            assemblingSnapshotId = part.snapshotId;
            partCount = part.partCount;
        }
        if (assemblingSnapshotId != part.snapshotId) return null;
        if (partCount != part.partCount) {
            discardParts();
            return null;
        }
        String previous = parts.putIfAbsent(part.partIndex, part.payload);
        if (previous != null) {
            if (!previous.equals(part.payload)) discardParts();
            return null;
        }
        characterCount += part.payload.length();
        if (characterCount > Integer.MAX_VALUE) {
            discardParts();
            return null;
        }
        if (parts.size() != partCount) return null;
        StringBuilder encoded = new StringBuilder((int) characterCount);
        for (int index = 0; index < partCount; index++) encoded.append(parts.get(index));
        discardParts();
        try {
            ClientboundOpenCosmicMiningHubPacket snapshot = CosmicMiningHubSnapshotProtocol.decode(encoded.toString());
            return snapshot != null && snapshot.blockPos == blockPos && snapshot.requestId == requestId
                    ? snapshot : null;
        } catch (JsonParseException exception) {
            return null;
        }
    }

    private void discardParts() {
        parts.clear();
        assemblingSnapshotId = 0L;
        partCount = 0;
        characterCount = 0L;
    }
}
