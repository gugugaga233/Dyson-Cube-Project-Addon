package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigInteger;
import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.BigNumber;

class OreProcessingBatchTermsTest {
    @Test
    void quotesTheWholeBatchThenRoundsEnergyOnce() {
        var terms = terms(12_000, 0, 0, 1);

        assertEquals(0, BigNumber.valueOf(1).compareTo(terms.energyCost(BigNumber.valueOf(1))));
        assertEquals(0, BigNumber.valueOf(2).compareTo(terms.energyCost(BigNumber.valueOf(10_000))));
    }

    @Test
    void capsTheBatchByBothParallelUpgradeAndAvailableEnergy() {
        var terms = terms(12_000, 1, 0, 0);

        assertEquals(0, BigNumber.valueOf(2).compareTo(terms.maximumInput(BigNumber.valueOf(24_000))));
        assertEquals(0, BigNumber.valueOf(1).compareTo(terms.maximumInput(BigNumber.valueOf(12_000))));
        assertEquals(0, BigNumber.valueOf(0).compareTo(terms.maximumInput(BigNumber.valueOf(11_999))));
    }

    @Test
    void preservesTheHubUpgradeMultipliersForParallelOutputAndEnergy() {
        var terms = terms(12_000, 1, 1, 1);

        assertEquals(0, BigNumber.scientific("1", "8").compareTo(terms.parallelCapacity()));
        assertEquals(0, BigNumber.valueOf(600_000_000L)
                .compareTo(terms.outputAmount(BigNumber.valueOf(2), 3)));
        assertEquals(0, BigNumber.valueOf(1).compareTo(terms.energyCost(BigNumber.valueOf(2))));
    }

    @Test
    void keepsLayeredFluxInputCountsWithoutExpandingThem() {
        var terms = terms(12_000, 1, 0, 0);
        BigNumber huge = BigNumber.scientific("1", "100000000000");

        assertEquals(0, BigNumber.scientific("1", "8").compareTo(terms.maximumInput(huge)));
        assertEquals(0, huge.deepCopy().multiplySmallInteger(12_000)
                .compareTo(terms.energyCost(huge)));
    }

    @Test
    void rejectsNegativeCostsAndUpgradeLevels() {
        assertThrows(IllegalArgumentException.class, () -> terms(-1, 0, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> terms(1, -1, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> terms(1, 0, -1, 0));
        assertThrows(IllegalArgumentException.class, () -> terms(1, 0, 0, -1));
    }

    private static OreProcessingBatchTerms terms(long cost, long parallel, long output, long energy) {
        return new OreProcessingBatchTerms(cost, BigInteger.valueOf(parallel),
                BigInteger.valueOf(output), BigInteger.valueOf(energy));
    }
}
