package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

public record DysonCraftingCPUStatus(boolean crafting, boolean parallel,
                                     boolean batchEnabled, boolean batchAvailable) {
    public static final DysonCraftingCPUStatus NONE = new DysonCraftingCPUStatus(
            false, false, false, false);

    public DysonCraftingCPUStatus {
        if (batchAvailable && (!crafting || !parallel || !batchEnabled)) {
            throw new IllegalArgumentException("Dyson batching requires both unit types");
        }
    }

    public int flags() {
        return (crafting ? 1 : 0) | (parallel ? 2 : 0)
                | (batchAvailable ? 4 : 0) | (batchEnabled ? 8 : 0);
    }

    public static DysonCraftingCPUStatus fromFlags(int flags) {
        if ((flags & ~15) != 0) {
            throw new IllegalArgumentException("Unknown Dyson CPU flags: " + flags);
        }
        return new DysonCraftingCPUStatus((flags & 1) != 0, (flags & 2) != 0,
                (flags & 8) != 0, (flags & 4) != 0);
    }
}
