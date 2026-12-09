package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

import java.util.concurrent.atomic.AtomicLong;

final class SnapshotReturnTracker {
    private long pendingRequestId;

    long begin(AtomicLong sequence) {
        pendingRequestId = sequence.updateAndGet(value -> value == Long.MAX_VALUE ? 1L : value + 1L);
        return pendingRequestId;
    }

    boolean acknowledge(long requestId) {
        if (pendingRequestId == 0L || pendingRequestId != requestId) return false;
        pendingRequestId = 0L;
        return true;
    }

    boolean isPending() {
        return pendingRequestId != 0L;
    }

    long currentRequestId() {
        return pendingRequestId;
    }
}
