package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.BigNumber;

class OreProcessingMathTest {
    @Test
    void preservesHugeBigNumberBatch() {
        BigNumber input = BigNumber.scientific("9", "240");
        assertEquals(0, input.compareTo(OreProcessingMath.outputAmount(input, 1, BigInteger.ZERO)));
        assertEquals(0, input.compareTo(OreProcessingMath.energyCost(
                input, 12_000, BigInteger.ZERO).divideSmallInteger(12_000)));
    }

    @Test
    void baseOutputIsOneTimesRecipeAndQiScalesEachUpgradeByOneHundredMillion() {
        assertEquals(0, BigNumber.valueOf(75)
                .compareTo(OreProcessingMath.outputAmount(BigNumber.valueOf(25), 3, BigInteger.ZERO)));
        assertEquals(0, BigNumber.valueOf(7_500_000_000L)
                .compareTo(OreProcessingMath.outputAmount(BigNumber.valueOf(25), 3, BigInteger.ONE)));
        assertEquals(0, BigNumber.scientific("7.5", "17")
                .compareTo(OreProcessingMath.outputAmount(BigNumber.valueOf(25), 3, BigInteger.TWO)));
    }

    @Test
    void energyUpgradeReducesCostAndBoundsPartialBatches() {
        BigNumber batch = BigNumber.valueOf(100_000_000L);

        assertEquals(0, BigNumber.valueOf(12_000)
                .compareTo(OreProcessingMath.energyCost(batch, 12_000, BigInteger.ONE)));
        assertEquals(0, batch.compareTo(OreProcessingMath.maxBatchByEnergy(
                BigNumber.valueOf(12_000), 12_000, BigInteger.ONE)));
        assertEquals(0, BigNumber.valueOf(1)
                .compareTo(OreProcessingMath.energyCost(BigNumber.valueOf(1), 12_000, BigInteger.ONE)));
    }

    @Test
    void fractionalEnergyCannotFundTheNextRoundedEnergyUnit() {
        BigNumber available = BigNumber.fromBigDecimal(new BigDecimal("1.5"));
        BigNumber maximum = OreProcessingMath.maxBatchByEnergy(available, 12_000, BigInteger.ONE);

        assertEquals(0, BigNumber.valueOf(8_333).compareTo(maximum));
        assertTrue(OreProcessingMath.energyCost(maximum, 12_000, BigInteger.ONE)
                .compareTo(available) <= 0);
        assertTrue(OreProcessingMath.energyCost(maximum.deepCopy().add(BigNumber.valueOf(1)),
                12_000, BigInteger.ONE).compareTo(available) > 0);
        assertEquals(0, BigNumber.fromBigDecimal(new BigDecimal("1.5")).compareTo(available));
    }

    @Test
    void lessThanOneFeCannotFundAnyPositiveCostBatch() {
        BigNumber available = BigNumber.fromBigDecimal(new BigDecimal("0.999"));

        for (BigInteger level : new BigInteger[]{BigInteger.ZERO, BigInteger.ONE,
                BigInteger.valueOf(100), BigInteger.valueOf(Integer.MAX_VALUE).add(BigInteger.ONE)}) {
            assertEquals(0, OreProcessingMath.maxBatchByEnergy(available, 12_000, level).signum());
        }
    }

    @Test
    void positiveBatchCostsKeepTheirOneFeFloorAboveTheDecimalScaleRange() {
        assertTimeoutPreemptively(Duration.ofSeconds(2), () -> {
            for (BigInteger level : new BigInteger[]{BigInteger.valueOf(Integer.MAX_VALUE),
                    BigInteger.valueOf(Integer.MAX_VALUE).add(BigInteger.ONE),
                    new BigInteger("1" + "0".repeat(1000))}) {
                assertEquals(0, BigNumber.valueOf(1).compareTo(OreProcessingMath.energyCost(
                        BigNumber.valueOf(1), 12_000, level)));
                assertEquals(0, OreProcessingMath.energyCost(BigNumber.valueOf(0), 12_000, level).signum());
                assertEquals(0, OreProcessingMath.energyCost(BigNumber.valueOf(1), 0, level).signum());
            }
        });
    }

    @Test
    void minimumEnergyLevelUsesOnlyWholeSpendableFeAndReturnsForAnUnfundedBatch() {
        assertTimeoutPreemptively(Duration.ofSeconds(2), () -> {
            assertEquals(BigInteger.TWO, OreProcessingMath.minimumEnergyLevel(BigNumber.valueOf(10_000),
                    BigNumber.fromBigDecimal(new BigDecimal("1.5")), 12_000));
            assertEquals(BigInteger.ZERO, OreProcessingMath.minimumEnergyLevel(BigNumber.valueOf(10_000),
                    BigNumber.fromBigDecimal(new BigDecimal("0.5")), 12_000));
        });
    }

    @Test
    void enormousInputsStillPayMoreThanOneFeWhenTheyExceedAnEnormousDiscount() {
        BigInteger level = BigInteger.valueOf(Integer.MAX_VALUE).add(BigInteger.ONE);
        BigInteger exponent = level.multiply(BigInteger.valueOf(8)).add(BigInteger.valueOf(20));
        BigNumber input = BigNumber.scientific("1", exponent.toString());

        assertEquals(0, BigNumber.scientific("1.2", "24")
                .compareTo(OreProcessingMath.energyCost(input, 12_000, level)));
        assertEquals(0, input.compareTo(BigNumber.scientific("1", exponent.toString())));
    }

    @Test
    void displaysSubFeUnitCostAsOreThroughputPerFe() {
        assertEquals(0, BigNumber.fromBigDecimal(new BigDecimal("0.00012"))
                .compareTo(OreProcessingMath.energyCostPerOre(12_000, BigInteger.ONE)));
        assertEquals(0, BigNumber.valueOf(8_333)
                .compareTo(OreProcessingMath.energyUnitsPerFe(12_000, BigInteger.ONE)));
        assertEquals(0, BigNumber.valueOf(0)
                .compareTo(OreProcessingMath.energyUnitsPerFe(12_000, BigInteger.ZERO)));
    }

    @Test
    void parallelUpgradeRaisesBatchCapacityByOneHundredMillionPerLevel() {
        assertEquals(0, BigNumber.valueOf(100_000_000L)
                .compareTo(OreProcessingMath.parallelCapacity(BigInteger.ONE)));
        assertEquals(0, BigNumber.scientific("1", "16")
                .compareTo(OreProcessingMath.parallelCapacity(BigInteger.TWO)));
    }

    @Test
    void replacementQiPointCostsStartFreeAndMultiplyByOneHundredMillionPerPurchase() {
        BigNumber[] expectedCosts = {
                BigNumber.valueOf(0),
                BigNumber.scientific("1", "8"),
                BigNumber.scientific("1", "16"),
                BigNumber.scientific("1", "24"),
                BigNumber.scientific("1", "32")
        };
        for (int purchased = 0; purchased < expectedCosts.length; purchased++) {
            BigNumber actual = OreProcessingMath.replacementQiPointCost(BigInteger.valueOf(purchased));
            assertEquals(0, expectedCosts[purchased].compareTo(actual),
                    "incorrect next-point fee after " + purchased + " purchases");
            if (purchased > 1) {
                assertEquals(0, expectedCosts[purchased - 1].deepCopy()
                                .multiply(BigNumber.scientific("1", "8")).compareTo(actual),
                        "fee must grow by 1E8 per paid point");
            }
        }
        assertEquals(0, BigNumber.scientific("1", "800000008")
                .compareTo(OreProcessingMath.replacementQiPointCost(BigInteger.valueOf(100_000_001L))));
    }

    @Test
    void replacementPurchaseAffordabilityUsesTheFullAvailableEnergyPool() {
        assertTrue(OreProcessingMath.canAffordReplacementQiPoint(
                BigNumber.valueOf(0), BigInteger.ZERO));
        assertTrue(OreProcessingMath.canAffordReplacementQiPoint(
                BigNumber.valueOf(100_000_000L), BigInteger.ONE));
        assertFalse(OreProcessingMath.canAffordReplacementQiPoint(
                BigNumber.valueOf(99_999_999L), BigInteger.ONE));
        assertTrue(OreProcessingMath.canAffordReplacementQiPoint(
                BigNumber.scientific("1", "16"), BigInteger.TWO));
        assertFalse(OreProcessingMath.canAffordReplacementQiPoint(
                BigNumber.scientific("1", "16"), BigInteger.valueOf(3)));
        assertFalse(OreProcessingMath.canAffordReplacementQiPoint(null, BigInteger.ZERO));
    }

    @Test
    void replacementPointCostDisplayPreservesScientificExponentPastIntMax() {
        assertEquals("0", OreProcessingMath.replacementQiPointCostDisplay(BigInteger.ZERO));
        assertEquals("1E8", OreProcessingMath.replacementQiPointCostDisplay(BigInteger.ONE));
        assertEquals("1E16", OreProcessingMath.replacementQiPointCostDisplay(BigInteger.TWO));

        BigInteger aboveIntMax = BigInteger.valueOf(Integer.MAX_VALUE).add(BigInteger.ONE);
        String expected = "1E" + aboveIntMax.multiply(BigInteger.valueOf(8));
        assertEquals(expected, OreProcessingMath.replacementQiPointCostDisplay(aboveIntMax));
    }

    @Test
    void boughtPointsAddBudgetWithoutChangingThePrimordialQiBudget() {
        assertEquals(BigInteger.valueOf(6), OreProcessingMath.remainingUpgradePoints(
                BigInteger.valueOf(5), BigInteger.valueOf(3), BigInteger.valueOf(2)));
        assertEquals(BigInteger.valueOf(2), OreProcessingMath.remainingPurchasedQiPoints(
                BigInteger.valueOf(5), BigInteger.valueOf(3), BigInteger.valueOf(6)));
        assertEquals(BigInteger.valueOf(3), OreProcessingMath.remainingPurchasedQiPoints(
                BigInteger.valueOf(5), BigInteger.valueOf(3), BigInteger.valueOf(4)));
        assertEquals(BigInteger.ONE, OreProcessingMath.remainingPrimordialQiPoints(
                BigInteger.valueOf(5), BigInteger.valueOf(4)));
        assertEquals(BigInteger.ZERO, OreProcessingMath.remainingUpgradePoints(
                BigInteger.valueOf(5), BigInteger.valueOf(3), BigInteger.TEN));
    }

    @Test
    void replacementCostDoesNotNarrowThePurchasedCounterToIntOrLong() {
        assertTimeoutPreemptively(Duration.ofSeconds(2), () -> {
            for (BigInteger purchased : new BigInteger[]{
                    BigInteger.valueOf(Integer.MAX_VALUE).add(BigInteger.ONE),
                    BigInteger.valueOf(Long.MAX_VALUE).add(BigInteger.ONE),
                    new BigInteger("1" + "0".repeat(1000))}) {
                BigNumber cost = OreProcessingMath.replacementQiPointCost(purchased);
                assertEquals(0, BigNumber.scientific("1",
                        purchased.multiply(BigInteger.valueOf(8)).toString()).compareTo(cost));
                assertEquals(0, cost.deepCopy().multiply(BigNumber.scientific("1", "8"))
                        .compareTo(OreProcessingMath.replacementQiPointCost(purchased.add(BigInteger.ONE))));
            }
        });
    }

    @Test
    void remainingTrueAndReplacementPointsAlwaysSumToTheCombinedBudget() {
        BigInteger primordialQi = BigInteger.valueOf(5);
        BigInteger purchased = BigInteger.valueOf(3);
        for (int allocated = 0; allocated <= 10; allocated++) {
            BigInteger allocation = BigInteger.valueOf(allocated);
            BigInteger trueRemaining = OreProcessingMath.remainingPrimordialQiPoints(primordialQi, allocation);
            BigInteger replacementRemaining = OreProcessingMath.remainingPurchasedQiPoints(
                    primordialQi, purchased, allocation);
            assertEquals(OreProcessingMath.remainingUpgradePoints(primordialQi, purchased, allocation),
                    trueRemaining.add(replacementRemaining));
        }
        assertEquals(BigInteger.valueOf(3), OreProcessingMath.remainingPurchasedQiPoints(
                BigInteger.ZERO, purchased, BigInteger.ZERO));
        assertEquals(BigInteger.ZERO, OreProcessingMath.remainingPrimordialQiPoints(
                primordialQi, BigInteger.TEN));
        assertEquals(0, OreProcessingMath.replacementQiPointCost(null).signum());
        assertEquals(0, OreProcessingMath.replacementQiPointCost(BigInteger.ONE.negate()).signum());
        assertEquals(BigInteger.ZERO, OreProcessingMath.remainingUpgradePoints(null, null, null));
    }

    @Test
    void replacementPurchaseQuotesTheWholePaymentWithoutMutatingEitherInput() {
        BigNumber available = BigNumber.valueOf(100_000_010L);
        BigNumber cost = OreProcessingMath.replacementQiPointCost(BigInteger.ONE);
        BigNumber remaining = OreProcessingMath.energyAfterReplacementQiPurchase(available, cost);

        assertEquals(0, BigNumber.valueOf(10).compareTo(remaining));
        assertEquals(0, BigNumber.valueOf(100_000_010L).compareTo(available));
        assertEquals(0, BigNumber.valueOf(100_000_000L).compareTo(cost));
        assertEquals(0, BigNumber.valueOf(0).compareTo(
                OreProcessingMath.energyAfterReplacementQiPurchase(cost, cost)));
    }

    @Test
    void unavailableEnergyDoesNotChargeAndTheFirstPointRequiresNoEnergy() {
        BigNumber available = BigNumber.valueOf(99_999_999L);
        assertNull(OreProcessingMath.energyAfterReplacementQiPurchase(available,
                OreProcessingMath.replacementQiPointCost(BigInteger.ONE)));
        assertEquals(0, BigNumber.valueOf(99_999_999L).compareTo(available));
        assertEquals(0, BigNumber.valueOf(0).compareTo(
                OreProcessingMath.energyAfterReplacementQiPurchase(BigNumber.valueOf(0),
                        OreProcessingMath.replacementQiPointCost(BigInteger.ZERO))));
        assertNull(OreProcessingMath.energyAfterReplacementQiPurchase(available, BigNumber.valueOf(-1)));
        assertNull(OreProcessingMath.energyAfterReplacementQiPurchase(null, BigNumber.valueOf(1)));
        assertNull(OreProcessingMath.energyAfterReplacementQiPurchase(available, null));
    }

    @Test
    void enormousReplacementPaymentStaysScientificAndDoesNotExpandTheEnergyValue() {
        assertTimeoutPreemptively(Duration.ofSeconds(2), () -> {
            BigNumber cost = OreProcessingMath.replacementQiPointCost(BigInteger.valueOf(125_000));
            assertEquals(0, BigNumber.scientific("1", "1000000").compareTo(cost));
            BigNumber remaining = OreProcessingMath.energyAfterReplacementQiPurchase(cost, cost);
            assertEquals(0, BigNumber.valueOf(0).compareTo(remaining));
            assertEquals(0, BigNumber.scientific("1", "1000000").compareTo(cost));
        });
    }

    @Test
    void upgradeLevelsAboveIntMaxRemainEffective() {
        BigInteger level = BigInteger.valueOf(Integer.MAX_VALUE).add(BigInteger.ONE);
        BigInteger exponent = level.multiply(BigInteger.valueOf(8));
        assertEquals(0, BigNumber.scientific("1", exponent.toString())
                .compareTo(OreProcessingMath.parallelCapacity(level)));
        assertEquals(0, BigNumber.scientific("1", exponent.toString())
                .compareTo(OreProcessingMath.outputMultiplier(level)));
        assertEquals(0, OreProcessingMath.outputMultiplier(level).compareTo(
                OreProcessingMath.outputAmount(BigNumber.valueOf(1), 1, level)));
    }

    @Test
    void hugeEnergyCostStaysScientific() {
        BigNumber input = BigNumber.scientific("1", "100000");
        assertTimeoutPreemptively(Duration.ofSeconds(1), () -> assertEquals(0,
                BigNumber.scientific("1.2", "100004")
                        .compareTo(OreProcessingMath.energyCost(input, 12_000, BigInteger.ZERO))));
    }
}
