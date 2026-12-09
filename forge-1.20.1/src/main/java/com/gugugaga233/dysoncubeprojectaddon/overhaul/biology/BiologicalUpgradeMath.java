package com.gugugaga233.dysoncubeprojectaddon.overhaul.biology;

import java.math.BigInteger;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingMath;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.BigNumber;

public final class BiologicalUpgradeMath {
    private static final long BASE_ENERGY_PER_BATCH = 100_000L;

    private BiologicalUpgradeMath() {
    }

    public static BigNumber parallel(BigInteger level, boolean ascension) {
        BigNumber result = OreProcessingMath.parallelCapacity(normalize(level));
        return ascension ? result.multiplySmallInteger(2L) : result;
    }

    public static BigNumber output(BigInteger level, boolean ascension) {
        BigNumber result = OreProcessingMath.outputMultiplier(normalize(level));
        return ascension ? result.multiplySmallInteger(2L) : result;
    }

    public static BigNumber outputAmount(BigNumber batch, BigInteger level, boolean ascension) {
        return batch.deepCopy().multiply(output(level, ascension));
    }

    public static BigNumber energy(BigNumber input, BigInteger level, boolean ascension) {
        BigNumber result = OreProcessingMath.energyCost(input, BASE_ENERGY_PER_BATCH, normalize(level));
        return ascension && result.signum() > 0 ? result.multiply(new BigNumber("0.5")) : result;
    }

    public static boolean unlocked(BigNumber captured, BigNumber processed) {
        BigNumber threshold = BigNumber.valueOf(1_000_000L);
        return captured != null && processed != null
                && captured.compareTo(threshold) >= 0
                && processed.compareTo(threshold) >= 0;
    }

    private static BigInteger normalize(BigInteger value) {
        return value == null ? BigInteger.ZERO : value.max(BigInteger.ZERO);
    }
}
