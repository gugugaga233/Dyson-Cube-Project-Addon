package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import sonar.fluxnetworks.api.energy.BigNumber;

public final class OreProcessingMath {
    private static final long QI_POWER_PER_LEVEL = 8L;
    private static final long REPLACEMENT_POINT_COST_POWER = 8L;
    private static final BigInteger SAFE_DECIMAL_SCALE = BigInteger.valueOf(4096L);

    private OreProcessingMath() {
    }

    public static BigNumber energyCost(BigNumber inputAmount, long costPerOre, BigInteger energyUpgradeLevel) {
        if (inputAmount == null || inputAmount.signum() <= 0 || costPerOre <= 0) {
            return new BigNumber(0);
        }
        BigNumber rawCost = inputAmount.deepCopy().multiplySmallInteger(costPerOre);
        BigInteger discountExponent = upgradeExponent(energyUpgradeLevel);
        if (decimalMagnitude(rawCost).compareTo(discountExponent) < 0) return BigNumber.valueOf(1);
        BigNumber discounted = applyPowerOfTen(rawCost, discountExponent.negate());
        return ceilToEnergyUnit(discounted);
    }

    public static BigNumber maxBatchByEnergy(BigNumber availableEnergy, long costPerOre,
                                               BigInteger energyUpgradeLevel) {
        if (availableEnergy == null || availableEnergy.signum() <= 0 || costPerOre <= 0) {
            return new BigNumber(0);
        }
        BigNumber spendableEnergy = floorToInteger(availableEnergy);
        if (spendableEnergy.signum() <= 0) return new BigNumber(0);
        BigNumber effectiveEnergy = applyPowerOfTen(
                spendableEnergy, upgradeExponent(energyUpgradeLevel));
        return floorToInteger(effectiveEnergy.divideSmallInteger(costPerOre));
    }

    public static BigNumber parallelCapacity(BigInteger parallelUpgradeLevel) {
        return BigNumber.scientific("1", upgradeExponent(parallelUpgradeLevel).toString());
    }

    public static BigNumber outputMultiplier(BigInteger outputUpgradeLevel) {
        return BigNumber.scientific("1", upgradeExponent(outputUpgradeLevel).toString());
    }

    public static BigNumber energyCostPerOre(long costPerOre, BigInteger energyUpgradeLevel) {
        if (costPerOre <= 0) return new BigNumber(0);
        return applyPowerOfTen(BigNumber.valueOf(costPerOre), upgradeExponent(energyUpgradeLevel).negate());
    }

    public static BigNumber energyUnitsPerFe(long costPerOre, BigInteger energyUpgradeLevel) {
        if (costPerOre <= 0 || energyCostPerOre(costPerOre, energyUpgradeLevel)
                .compareTo(BigNumber.valueOf(1)) >= 0) {
            return new BigNumber(0);
        }
        return maxBatchByEnergy(BigNumber.valueOf(1), costPerOre, energyUpgradeLevel);
    }

    public static BigNumber replacementQiPointCost(BigInteger purchasedPoints) {
        BigInteger purchased = nonNegative(purchasedPoints);
        if (purchased.signum() == 0) return new BigNumber(0);
        BigInteger exponent = purchased.multiply(BigInteger.valueOf(REPLACEMENT_POINT_COST_POWER));
        return BigNumber.scientific("1", exponent.toString());
    }

    public static boolean canAffordReplacementQiPoint(BigNumber availableEnergy, BigInteger purchasedPoints) {
        if (availableEnergy == null || availableEnergy.signum() < 0) return false;
        BigNumber cost = replacementQiPointCost(purchasedPoints);
        return cost.signum() == 0 || availableEnergy.compareTo(cost) >= 0;
    }

    public static String replacementQiPointCostDisplay(BigInteger purchasedPoints) {
        String scientific = replacementQiPointCost(purchasedPoints).toScientificString();
        return scientific.endsWith(" FE")
                ? scientific.substring(0, scientific.length() - 3) : scientific;
    }

    public static BigNumber energyAfterReplacementQiPurchase(BigNumber availableEnergy, BigNumber cost) {
        if (availableEnergy == null || cost == null || cost.signum() < 0
                || availableEnergy.compareTo(cost) < 0) return null;
        BigNumber remaining = availableEnergy.deepCopy();
        BigNumber extracted = remaining.extract(cost.deepCopy());
        return extracted.compareTo(cost) == 0 ? remaining : null;
    }

    public static BigInteger remainingPrimordialQiPoints(BigInteger primordialQi,
                                                          BigInteger allocatedPoints) {
        return nonNegative(primordialQi).subtract(nonNegative(allocatedPoints)).max(BigInteger.ZERO);
    }

    public static BigInteger remainingUpgradePoints(BigInteger primordialQi, BigInteger purchasedPoints,
                                                     BigInteger allocatedPoints) {
        return nonNegative(primordialQi).add(nonNegative(purchasedPoints))
                .subtract(nonNegative(allocatedPoints)).max(BigInteger.ZERO);
    }

    public static BigInteger remainingPurchasedQiPoints(BigInteger primordialQi,
                                                         BigInteger purchasedPoints,
                                                         BigInteger allocatedPoints) {
        BigInteger remainingTrueQi = remainingPrimordialQiPoints(primordialQi, allocatedPoints);
        return remainingUpgradePoints(primordialQi, purchasedPoints, allocatedPoints)
                .subtract(remainingTrueQi).max(BigInteger.ZERO);
    }

    public static BigNumber outputAmount(BigNumber inputAmount, int recipeOutputCount,
                                          BigInteger outputUpgradeLevel) {
        if (inputAmount == null || inputAmount.signum() <= 0 || recipeOutputCount <= 0) {
            return new BigNumber(0);
        }
        return inputAmount.deepCopy().multiplySmallInteger(recipeOutputCount)
                .multiply(outputMultiplier(outputUpgradeLevel));
    }

    public static BigInteger minimumParallelLevel(BigNumber target) {
        if (target == null || target.compareTo(BigNumber.valueOf(1)) <= 0) return BigInteger.ZERO;
        BigInteger requiredPower = minimumPowerOfTenExponent(target);
        return ceilDivide(requiredPower, BigInteger.valueOf(QI_POWER_PER_LEVEL));
    }

    public static BigInteger minimumEnergyLevel(BigNumber target, BigNumber availableEnergy,
                                                long costPerOre) {
        if (target == null || target.signum() <= 0 || availableEnergy == null
                || availableEnergy.signum() <= 0 || costPerOre <= 0) return BigInteger.ZERO;
        BigNumber spendableEnergy = floorToInteger(availableEnergy);
        if (spendableEnergy.signum() <= 0) return BigInteger.ZERO;
        BigNumber requiredEnergy = target.deepCopy().multiplySmallInteger(costPerOre);
        BigInteger magnitudeDifference = decimalMagnitude(requiredEnergy)
                .subtract(decimalMagnitude(spendableEnergy));
        BigInteger level = ceilDivide(magnitudeDifference,
                BigInteger.valueOf(QI_POWER_PER_LEVEL)).max(BigInteger.ZERO);
        while (maxBatchByEnergy(spendableEnergy, costPerOre, level).compareTo(target) < 0) {
            level = level.add(BigInteger.ONE);
        }
        while (level.signum() > 0
                && maxBatchByEnergy(spendableEnergy, costPerOre, level.subtract(BigInteger.ONE))
                .compareTo(target) >= 0) {
            level = level.subtract(BigInteger.ONE);
        }
        return level;
    }

    private static BigInteger minimumPowerOfTenExponent(BigNumber value) {
        BigDecimal coefficient = value.getCoefficient().abs();
        BigInteger magnitude = decimalMagnitude(value);
        return coefficient.stripTrailingZeros().compareTo(BigDecimal.ONE) == 0
                ? magnitude : magnitude.add(BigInteger.ONE);
    }

    private static BigInteger decimalMagnitude(BigNumber value) {
        BigDecimal coefficient = value.getCoefficient().abs();
        int coefficientMagnitude = coefficient.precision() - coefficient.scale() - 1;
        return value.toBigIntegerExponent().add(BigInteger.valueOf(coefficientMagnitude));
    }

    private static BigInteger ceilDivide(BigInteger value, BigInteger divisor) {
        if (value.signum() <= 0) return BigInteger.ZERO;
        return value.add(divisor).subtract(BigInteger.ONE).divide(divisor);
    }

    private static BigInteger upgradeExponent(BigInteger level) {
        return (level == null ? BigInteger.ZERO : level.max(BigInteger.ZERO))
                .multiply(BigInteger.valueOf(QI_POWER_PER_LEVEL));
    }

    private static BigInteger nonNegative(BigInteger value) {
        return value == null ? BigInteger.ZERO : value.max(BigInteger.ZERO);
    }

    private static BigNumber applyPowerOfTen(BigNumber value, long exponent) {
        return applyPowerOfTen(value, BigInteger.valueOf(exponent));
    }

    private static BigNumber applyPowerOfTen(BigNumber value, BigInteger exponent) {
        if (value == null || value.signum() <= 0) return new BigNumber(0);
        BigInteger adjustedExponent = value.toBigIntegerExponent().add(exponent);
        BigDecimal coefficient = value.getCoefficient();
        if (adjustedExponent.signum() >= 0) {
            return BigNumber.scientific(coefficient.toPlainString(), adjustedExponent.toString());
        }
        if (adjustedExponent.compareTo(BigInteger.valueOf(Integer.MIN_VALUE)) < 0) {
            return new BigNumber(0);
        }
        return BigNumber.fromBigDecimal(coefficient.scaleByPowerOfTen(adjustedExponent.intValueExact()));
    }

    private static BigNumber floorToInteger(BigNumber value) {
        return roundToInteger(value, RoundingMode.FLOOR, false);
    }

    private static BigNumber ceilToEnergyUnit(BigNumber value) {
        return roundToInteger(value, RoundingMode.CEILING, true);
    }

    private static BigNumber roundToInteger(BigNumber value, RoundingMode roundingMode,
                                             boolean minimumOne) {
        if (value == null || value.signum() <= 0) return new BigNumber(0);
        BigInteger exponent = value.toBigIntegerExponent();
        if (exponent.compareTo(SAFE_DECIMAL_SCALE) > 0) return value.deepCopy();
        if (exponent.compareTo(SAFE_DECIMAL_SCALE.negate()) < 0) {
            return minimumOne ? BigNumber.valueOf(1) : new BigNumber(0);
        }
        BigDecimal decimal = value.getCoefficient().scaleByPowerOfTen(exponent.intValueExact());
        BigDecimal rounded = decimal.setScale(0, roundingMode);
        if (minimumOne && rounded.signum() == 0) return BigNumber.valueOf(1);
        return BigNumber.fromBigDecimal(rounded);
    }
}
