package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

public final class DysonCraftingCapacity {
    private DysonCraftingCapacity() {
    }

    public static long reportStorage(long aeStorageBytes, boolean hasDysonCraftingUnit) {
        return hasDysonCraftingUnit ? Long.MAX_VALUE : aeStorageBytes;
    }

    public static int reportAcceleratorTotal(int aeAcceleratorTotal, boolean hasDysonParallelUnit) {
        return hasDysonParallelUnit ? Integer.MAX_VALUE : aeAcceleratorTotal;
    }

    public static int coProcessorsBeforeAllowanceIncrement(int coProcessors) {
        int bounded = Math.max(0, coProcessors);
        return bounded == Integer.MAX_VALUE ? Integer.MAX_VALUE - 1 : bounded;
    }

    public static int parallelAllowance(int coProcessors) {
        int bounded = Math.max(0, coProcessors);
        return bounded == Integer.MAX_VALUE ? Integer.MAX_VALUE : bounded + 1;
    }

    public static int remainingParallelAllowance(int coProcessors, int... recentDispatches) {
        long remaining = parallelAllowance(coProcessors);
        for (int dispatched : recentDispatches) {
            remaining -= Math.max(0, dispatched);
        }
        return (int) Math.max(0L, remaining);
    }
}
