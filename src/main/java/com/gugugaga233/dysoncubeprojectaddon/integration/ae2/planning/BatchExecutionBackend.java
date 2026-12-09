package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning;

import java.util.Map;
import java.util.Optional;

/** Transaction boundary owned by this addon, not by AE2's provider API. */
public interface BatchExecutionBackend<K> {
    Optional<PreparedBatch<K>> prepare(
            Map<K, CraftingQuantity> inputDebits,
            Map<K, CraftingQuantity> finalOutputs);

    interface PreparedBatch<K> {
        void commit();

        void rollback();
    }
}
