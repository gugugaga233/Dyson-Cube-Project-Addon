package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import java.math.BigInteger;
import java.util.Objects;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.BigNumber;

public record OreProcessingBatchTerms(long costPerInputFe, BigInteger parallelLevel,
                                      BigInteger outputLevel, BigInteger energyLevel) {
    public OreProcessingBatchTerms {
        if (costPerInputFe < 0) throw new IllegalArgumentException("negative processing cost");
        requireLevel(parallelLevel);
        requireLevel(outputLevel);
        requireLevel(energyLevel);
    }

    public BigNumber parallelCapacity() {
        return OreProcessingMath.parallelCapacity(parallelLevel);
    }

    public BigNumber energyCost(BigNumber totalInput) {
        requireAmount(totalInput);
        return OreProcessingMath.energyCost(totalInput, costPerInputFe, energyLevel);
    }

    public BigNumber maximumInput(BigNumber availableEnergy) {
        requireAmount(availableEnergy);
        BigNumber capacity = parallelCapacity();
        if (costPerInputFe == 0) return capacity;
        BigNumber energyLimit = OreProcessingMath.maxBatchByEnergy(
                availableEnergy, costPerInputFe, energyLevel);
        return energyLimit.compareTo(capacity) < 0 ? energyLimit : capacity;
    }

    public BigNumber outputAmount(BigNumber totalInput, int recipeOutputCount) {
        requireAmount(totalInput);
        if (recipeOutputCount <= 0) throw new IllegalArgumentException("nonpositive recipe output");
        return OreProcessingMath.outputAmount(totalInput, recipeOutputCount, outputLevel);
    }

    private static void requireLevel(BigInteger level) {
        if (Objects.requireNonNull(level, "level").signum() < 0) {
            throw new IllegalArgumentException("negative processing upgrade");
        }
    }

    private static void requireAmount(BigNumber amount) {
        if (Objects.requireNonNull(amount, "amount").signum() < 0) {
            throw new IllegalArgumentException("negative processing amount");
        }
    }
}
