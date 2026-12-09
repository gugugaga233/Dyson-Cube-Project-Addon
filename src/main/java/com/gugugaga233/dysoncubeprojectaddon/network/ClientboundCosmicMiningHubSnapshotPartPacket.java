package com.gugugaga233.dysoncubeprojectaddon.network;

import com.hrznstudio.titanium.network.Message;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public final class ClientboundCosmicMiningHubSnapshotPartPacket extends Message {
    public String dimension;
    public long blockPos;
    public long requestId;
    public long snapshotId;
    public int partIndex;
    public int partCount;
    public String payload;

    public ClientboundCosmicMiningHubSnapshotPartPacket() {
        this("", 0L, 0L, 0L, 0, 1, "");
    }

    public ClientboundCosmicMiningHubSnapshotPartPacket(String dimension, long blockPos,
                                                       long requestId, long snapshotId,
                                                       int partIndex, int partCount, String payload) {
        this.dimension = dimension;
        this.blockPos = blockPos;
        this.requestId = requestId;
        this.snapshotId = snapshotId;
        this.partIndex = partIndex;
        this.partCount = partCount;
        this.payload = payload;
    }

    @Override
    protected void handleMessage(IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketDispatcher.handle(this));
    }
}
