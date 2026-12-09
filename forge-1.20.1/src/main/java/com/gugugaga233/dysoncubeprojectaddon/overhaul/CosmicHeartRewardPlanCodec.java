package com.gugugaga233.dysoncubeprojectaddon.overhaul;

import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.AbsoluteInteger;

/** Parses reward plans without expanding the exact-batch shortcut into decimal text. */
public final class CosmicHeartRewardPlanCodec {
    public static final String EXACT_BATCH_TOKEN = "*";

    private CosmicHeartRewardPlanCodec() {
    }

    public static AbsoluteInteger[] parse(String serialized, int size,
                                          AbsoluteInteger exactBatchCount) {
        if (serialized == null || size <= 0) return null;
        String[] parts = serialized.split(";", -1);
        if (parts.length != size) return null;

        AbsoluteInteger[] result = new AbsoluteInteger[size];
        int exactIndex = -1;
        try {
            for (int i = 0; i < size; i++) {
                if (EXACT_BATCH_TOKEN.equals(parts[i])) {
                    if (exactIndex >= 0 || exactBatchCount == null || exactBatchCount.isZero()) {
                        return null;
                    }
                    exactIndex = i;
                    result[i] = exactBatchCount.copy();
                } else {
                    result[i] = CosmicHeartRewardCount.parseAbsoluteInteger(parts[i]);
                }
            }
        } catch (IllegalArgumentException exception) {
            return null;
        }

        if (exactIndex >= 0) {
            for (int i = 0; i < result.length; i++) {
                if (i != exactIndex && !result[i].isZero()) return null;
            }
        }
        return result;
    }
}
