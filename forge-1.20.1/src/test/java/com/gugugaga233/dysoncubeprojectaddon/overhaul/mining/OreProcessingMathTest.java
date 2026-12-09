package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.BigNumber;

class OreProcessingMathTest {
    @Test
    void preservesHugeBigNumberBatch() {
        BigNumber input = BigNumber.scientific("9", "240");
        assertEquals(0, input
                .compareTo(OreProcessingMath.outputAmount(input, 1)));
        assertEquals(0, input.compareTo(OreProcessingMath.energyCost(
                input, 12_000).divideSmallInteger(12_000)));
    }

    @Test
    void unupgradedYieldUsesOnlyTheRecipeCount() {
        assertEquals(0, BigNumber.valueOf(75)
                .compareTo(OreProcessingMath.outputAmount(BigNumber.valueOf(25), 3)));
    }

    @Test
    void hugeEnergyCostStaysScientific() {
        BigNumber input = BigNumber.scientific("1", "100000");
        assertTimeoutPreemptively(Duration.ofSeconds(1), () -> assertEquals(0,
                BigNumber.scientific("1.2", "100004")
                        .compareTo(OreProcessingMath.energyCost(input, 12_000))));
    }
}
