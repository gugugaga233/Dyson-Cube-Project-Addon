package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import java.util.List;
import net.minecraft.resources.ResourceLocation;

/** Shared exact-number storage contract used by the Dyson IO port. */
interface DysonCellStorage {
    DysonStorageCellInventory.Kind kind();

    List<DysonStorageCellInventory.ExactEntry> exactEntries();

    DysonStorageAmount insertExact(ResourceLocation id, DysonStorageAmount amount, boolean simulate);

    DysonStorageAmount extractExact(ResourceLocation id, DysonStorageAmount maximum, boolean simulate);

    void beginBatch();

    void endBatch();

    boolean isBulk();

    final class InsertBeforeWriteException extends IllegalStateException {
        InsertBeforeWriteException(RuntimeException cause) {
            super("Dyson cell insert failed before writing", cause);
        }
    }
}
