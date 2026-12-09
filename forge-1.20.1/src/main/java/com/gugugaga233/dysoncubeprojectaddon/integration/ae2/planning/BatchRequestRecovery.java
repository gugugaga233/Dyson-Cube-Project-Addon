package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning;

import com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData.Request;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData.State;

public final class BatchRequestRecovery {
    private BatchRequestRecovery() {
    }

    public static Request afterExtraction(Request request) {
        if (request.inFlight() != null) throw new IllegalStateException("transfer still in flight");
        if (request.state() != State.PREPARED && request.state() != State.EXTRACTING) return request;
        boolean complete = request.inputs().entrySet().stream().allMatch(entry ->
                request.escrow().getOrDefault(entry.getKey(), CraftingQuantity.zero())
                        .compareTo(entry.getValue()) >= 0);
        return request.withState(complete ? State.OUTPUT_PENDING : State.REFUND_PENDING);
    }

    public static Request cancel(Request request) {
        if (request.inFlight() != null) return request;
        return request.state() == State.PREPARED || request.state() == State.EXTRACTING
                ? request.withState(State.REFUND_PENDING) : request;
    }
}
