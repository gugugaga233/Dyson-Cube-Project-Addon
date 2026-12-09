package com.gugugaga233.dysoncubeprojectaddon.network;

import com.google.gson.Gson;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

public final class CosmicMiningHubSnapshotProtocol {
    public static final int MAX_UTF_LENGTH = 30_000;
    private static final Gson GSON = new Gson();
    private static final AtomicLong SNAPSHOT_IDS = new AtomicLong();

    private CosmicMiningHubSnapshotProtocol() {
    }

    public static List<ClientboundCosmicMiningHubSnapshotPartPacket> split(
            ClientboundOpenCosmicMiningHubPacket snapshot, String dimension) {
        return split(snapshot, dimension, SNAPSHOT_IDS.incrementAndGet());
    }

    public static List<ClientboundCosmicMiningHubSnapshotPartPacket> split(
            ClientboundOpenCosmicMiningHubPacket snapshot, String dimension, long snapshotId) {
        if (dimension == null || dimension.isEmpty() || dimension.length() > MAX_UTF_LENGTH
                || snapshotId <= 0L) {
            throw new IllegalArgumentException("Invalid mining snapshot identity");
        }
        List<String> chunks = splitUtf(GSON.toJson(snapshot));
        List<ClientboundCosmicMiningHubSnapshotPartPacket> packets = new ArrayList<>(chunks.size());
        for (int index = 0; index < chunks.size(); index++) {
            packets.add(new ClientboundCosmicMiningHubSnapshotPartPacket(dimension, snapshot.blockPos,
                    snapshot.requestId, snapshotId, index, chunks.size(), chunks.get(index)));
        }
        return List.copyOf(packets);
    }

    static List<String> splitUtf(String value) {
        List<String> chunks = new ArrayList<>();
        int start = 0;
        while (start < value.length()) {
            int end = start + Math.min(MAX_UTF_LENGTH, value.length() - start);
            if (end < value.length() && Character.isHighSurrogate(value.charAt(end - 1))
                    && Character.isLowSurrogate(value.charAt(end))) {
                end--;
            }
            chunks.add(value.substring(start, end));
            start = end;
        }
        if (chunks.isEmpty()) chunks.add("");
        return List.copyOf(chunks);
    }

    static ClientboundOpenCosmicMiningHubPacket decode(String encoded) {
        return GSON.fromJson(encoded, ClientboundOpenCosmicMiningHubPacket.class);
    }

    public static boolean isValidPart(ClientboundCosmicMiningHubSnapshotPartPacket part) {
        return part.dimension != null && !part.dimension.isEmpty()
                && part.dimension.length() <= MAX_UTF_LENGTH
                && part.snapshotId > 0L && part.requestId >= 0L
                && part.partCount > 0 && part.partIndex >= 0 && part.partIndex < part.partCount
                && part.payload != null && part.payload.length() <= MAX_UTF_LENGTH;
    }
}
