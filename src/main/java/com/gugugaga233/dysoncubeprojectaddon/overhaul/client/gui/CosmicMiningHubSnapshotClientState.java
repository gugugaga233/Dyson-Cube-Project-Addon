package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

import com.gugugaga233.dysoncubeprojectaddon.network.ClientboundCosmicMiningHubSnapshotPartPacket;
import com.gugugaga233.dysoncubeprojectaddon.network.ClientboundOpenCosmicMiningHubPacket;
import com.gugugaga233.dysoncubeprojectaddon.network.CosmicMiningHubSnapshotAssembler;
import java.util.concurrent.atomic.AtomicLong;

public final class CosmicMiningHubSnapshotClientState {
    private static final AtomicLong REQUEST_IDS = new AtomicLong();
    private final CosmicMiningHubSnapshotAssembler assembler;
    private long pendingRequestId;

    public CosmicMiningHubSnapshotClientState(String dimension, long blockPos) {
        this(dimension, blockPos, 0L);
    }

    public CosmicMiningHubSnapshotClientState(String dimension, long blockPos, long snapshotFloor) {
        assembler = new CosmicMiningHubSnapshotAssembler(dimension, blockPos, snapshotFloor);
    }

    public boolean matches(String dimension, long blockPos) {
        return assembler.matches(dimension, blockPos);
    }

    public long newestSnapshotId() {
        return assembler.newestSnapshotId();
    }

    static AtomicLong requestIds() {
        return REQUEST_IDS;
    }

    public long beginRequest() {
        long requestId = REQUEST_IDS.updateAndGet(
                value -> value == Long.MAX_VALUE ? 1L : value + 1L);
        assembler.expectRequest(requestId);
        pendingRequestId = requestId;
        return requestId;
    }

    public long refreshRequest() {
        return pendingRequestId == 0L ? beginRequest() : pendingRequestId;
    }

    public void expectRequest(long requestId) {
        assembler.expectRequest(requestId);
        pendingRequestId = requestId;
    }

    public ClientboundOpenCosmicMiningHubPacket accept(
            ClientboundCosmicMiningHubSnapshotPartPacket part) {
        ClientboundOpenCosmicMiningHubPacket snapshot = assembler.accept(part);
        if (snapshot != null) pendingRequestId = 0L;
        return snapshot;
    }
}
