package com.gugugaga233.dysoncubeprojectaddon.overhaul.biology;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigInteger;
import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.BigNumber;

class BiologicalUpgradeMathTest {
    @Test
    void bothCountersMustIndividuallyReachOneMillion() {
        assertFalse(BiologicalUpgradeMath.unlocked(BigNumber.valueOf(999_999), BigNumber.valueOf(1_000_000)));
        assertFalse(BiologicalUpgradeMath.unlocked(BigNumber.valueOf(1_000_000), BigNumber.valueOf(999_999)));
        assertFalse(BiologicalUpgradeMath.unlocked(BigNumber.valueOf(500_000), BigNumber.valueOf(500_000)));
        assertFalse(BiologicalUpgradeMath.unlocked(BigNumber.valueOf(2_000_000), BigNumber.ZERO));
        assertFalse(BiologicalUpgradeMath.unlocked(BigNumber.ZERO, BigNumber.valueOf(2_000_000)));
        assertTrue(BiologicalUpgradeMath.unlocked(BigNumber.valueOf(1_000_000), BigNumber.valueOf(1_000_000)));
        assertTrue(BiologicalUpgradeMath.unlocked(BigNumber.valueOf(1_000_001), BigNumber.valueOf(1_000_001)));
    }

    @Test
    void missingOrNegativeCountersCannotUnlockAndInputsAreUnchanged() {
        BigNumber captured = BigNumber.valueOf(1_000_000);
        BigNumber processed = BigNumber.valueOf(999_999);

        assertFalse(BiologicalUpgradeMath.unlocked(null, captured));
        assertFalse(BiologicalUpgradeMath.unlocked(captured, null));
        assertFalse(BiologicalUpgradeMath.unlocked(null, null));
        assertFalse(BiologicalUpgradeMath.unlocked(BigNumber.valueOf(-1), captured));
        assertFalse(BiologicalUpgradeMath.unlocked(captured, processed));
        assertAmount("1000000", captured);
        assertAmount("999999", processed);
    }

    @Test
    void zeroLevelAscensionDoublesParallelAndYieldAndHalvesFixedBatchEnergy() {
        assertAmount("1", BiologicalUpgradeMath.parallel(BigInteger.ZERO, false));
        assertAmount("2", BiologicalUpgradeMath.parallel(BigInteger.ZERO, true));
        assertAmount("1", BiologicalUpgradeMath.output(BigInteger.ZERO, false));
        assertAmount("2", BiologicalUpgradeMath.output(BigInteger.ZERO, true));
        assertAmount("300000", BiologicalUpgradeMath.energy(BigNumber.valueOf(3), BigInteger.ZERO, false));
        assertAmount("150000", BiologicalUpgradeMath.energy(BigNumber.valueOf(3), BigInteger.ZERO, true));
    }

    @Test
    void zeroLevelCaptureUsesOneLaneAndPositiveEnergyCost() {
        BigNumber batch = BiologicalUpgradeMath.parallel(BigInteger.ZERO, false);
        BigNumber cost = BiologicalUpgradeMath.energy(batch, BigInteger.ZERO, false);
        BigNumber available = BigNumber.valueOf(100_000);

        assertAmount("1", batch);
        assertAmount("100000", cost);
        assertTrue(available.compareTo(cost) >= 0);
        assertFalse(BigNumber.valueOf(99_999).compareTo(cost) >= 0);
    }

    @Test
    void firstUpgradeRemainsOneHundredMillionWithAnIndependentTimesTwoAbility() {
        assertAmount("100000000", BiologicalUpgradeMath.parallel(BigInteger.ONE, false));
        assertAmount("200000000", BiologicalUpgradeMath.parallel(BigInteger.ONE, true));
        assertAmount("100000000", BiologicalUpgradeMath.output(BigInteger.ONE, false));
        assertAmount("200000000", BiologicalUpgradeMath.output(BigInteger.ONE, true));
        assertAmount("0.5", BiologicalUpgradeMath.energy(BigNumber.valueOf(1), BigInteger.ONE, true));
    }

    @Test
    void captureSettlementKeepsBatchSeparateFromMultipliedOutput() {
        BigNumber batch = BiologicalUpgradeMath.parallel(BigInteger.ZERO, true);
        BigNumber cost = BiologicalUpgradeMath.energy(batch, BigInteger.ZERO, true);
        BigNumber output = BiologicalUpgradeMath.outputAmount(batch, BigInteger.ONE, true);

        assertAmount("2", batch);
        assertAmount("400000000", output);
        assertAmount("100000", cost);
    }

    @Test
    void processingSettlementKeepsInputBoundBatchSeparateFromSelectedDropYield() {
        BigNumber batch = BigNumber.valueOf(3);
        BigNumber selectedRate = new BigNumber("1.5");
        BigNumber cost = BiologicalUpgradeMath.energy(batch, BigInteger.ZERO, true);
        BigNumber output = BiologicalUpgradeMath.outputAmount(batch, BigInteger.ONE, true)
                .multiply(selectedRate);

        assertAmount("3", batch);
        assertAmount("1.5", selectedRate);
        assertAmount("900000000", output);
        assertAmount("150000", cost);
    }

    @Test
    void fullParallelCaptureProducesFourTimesOutputAtTheSameBatchEnergy() {
        BigNumber baseBatch = BiologicalUpgradeMath.parallel(BigInteger.ZERO, false);
        BigNumber ascendedBatch = BiologicalUpgradeMath.parallel(BigInteger.ZERO, true);
        BigNumber baseOutput = BiologicalUpgradeMath.outputAmount(baseBatch, BigInteger.ZERO, false);
        BigNumber ascendedOutput = BiologicalUpgradeMath.outputAmount(ascendedBatch, BigInteger.ZERO, true);

        assertEquals(0, ascendedOutput.compareTo(baseOutput.deepCopy().multiplySmallInteger(4L)));
        assertEquals(0, BiologicalUpgradeMath.energy(ascendedBatch, BigInteger.ZERO, true)
                .compareTo(BiologicalUpgradeMath.energy(baseBatch, BigInteger.ZERO, false)));
    }

    @Test
    void boundedProcessingBatchGetsDoubleYieldAndHalfEnergy() {
        BigNumber batch = BigNumber.valueOf(3);
        BigNumber baseOutput = BiologicalUpgradeMath.outputAmount(batch, BigInteger.ZERO, false);
        BigNumber ascendedOutput = BiologicalUpgradeMath.outputAmount(batch, BigInteger.ZERO, true);

        assertEquals(0, ascendedOutput.compareTo(baseOutput.deepCopy().multiplySmallInteger(2L)));
        assertEquals(0, BiologicalUpgradeMath.energy(batch, BigInteger.ZERO, true)
                .compareTo(BiologicalUpgradeMath.energy(batch, BigInteger.ZERO, false).divideSmallInteger(2L)));
        assertAmount("3", batch);
    }

    @Test
    void hugeLevelsKeepExactFactorsWithoutMutatingBatch() {
        BigInteger level = BigInteger.valueOf(1250);
        BigNumber batch = BigNumber.scientific("3", "10000");
        BigNumber expectedBatch = batch.deepCopy();

        assertEquals(0, BiologicalUpgradeMath.parallel(level, true)
                .compareTo(BiologicalUpgradeMath.parallel(level, false).multiplySmallInteger(2L)));
        assertEquals(0, BiologicalUpgradeMath.outputAmount(batch, level, true)
                .compareTo(BiologicalUpgradeMath.outputAmount(batch, level, false).multiplySmallInteger(2L)));
        assertEquals(0, batch.compareTo(expectedBatch));
        assertEquals(0, BiologicalUpgradeMath.energy(batch, BigInteger.ZERO, true)
                .compareTo(BiologicalUpgradeMath.energy(batch, BigInteger.ZERO, false).divideSmallInteger(2L)));
    }

    @Test
    void nullAndNegativeUpgradeLevelsUseZeroLevel() {
        assertAmount("2", BiologicalUpgradeMath.parallel(null, true));
        assertAmount("2", BiologicalUpgradeMath.output(BigInteger.valueOf(-1), true));
        assertAmount("50000", BiologicalUpgradeMath.energy(BigNumber.valueOf(1), null, true));
    }

    private static void assertAmount(String expected, BigNumber actual) {
        assertEquals(0, actual.compareTo(new BigNumber(expected)));
    }
}
