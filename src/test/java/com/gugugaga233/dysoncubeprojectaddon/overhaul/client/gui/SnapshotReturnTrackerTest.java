package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class SnapshotReturnTrackerTest {
    @Test
    void onlyReturnsForMatchingRefreshResponse() {
        SnapshotReturnTracker tracker = new SnapshotReturnTracker();
        long requestId = tracker.begin(new AtomicLong());

        assertTrue(tracker.isPending());
        assertFalse(tracker.acknowledge(0L));
        assertFalse(tracker.acknowledge(requestId + 1L));
        assertTrue(tracker.isPending());
        assertTrue(tracker.currentRequestId() == requestId);
        assertTrue(tracker.acknowledge(requestId));
        assertFalse(tracker.isPending());
        assertFalse(tracker.acknowledge(requestId));
    }

    @Test
    void requestIdsStayNonzeroAcrossSequenceWrap() {
        AtomicLong sequence = new AtomicLong(Long.MAX_VALUE);
        SnapshotReturnTracker tracker = new SnapshotReturnTracker();

        assertTrue(tracker.begin(sequence) > 0L);
    }
}
