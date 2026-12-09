package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning;

import java.util.Objects;

/**
 * Resumes one Flux-sized request through an API that accepts only finite longs.
 */
public final class FiniteBatchCursor {
    private CraftingQuantity remaining;

    public FiniteBatchCursor(CraftingQuantity requested) {
        remaining = Objects.requireNonNull(requested, "requested");
    }

    public CraftingQuantity remaining() {
        return remaining;
    }

    public boolean hasRemaining() {
        return !remaining.isZero();
    }

    public long take(long maximum) {
        CraftingQuantity.FiniteBatch batch = remaining.takeFiniteBatch(maximum);
        if (batch.isEmpty() && hasRemaining()) {
            throw new PlanningFallback("Flux quantity cannot produce a finite API batch");
        }
        remaining = batch.remainder();
        return batch.amount();
    }
}
