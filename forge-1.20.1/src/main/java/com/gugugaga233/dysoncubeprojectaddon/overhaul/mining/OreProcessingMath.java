package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.Map;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.BigNumber;

public final class OreProcessingMath {
    private static final long QI_POWER_PER_LEVEL = 8L;
    private static final long REPLACEMENT_POINT_COST_POWER = 8L;
    private static final BigInteger SAFE_DECIMAL_SCALE = BigInteger.valueOf(4096L);
    private static final BigNumber EXACT_ROUNDING_BOUND = BigNumber.scientific("1", "4096");
    private static final BigInteger EXPONENT_DIGIT_MASK = BigInteger.valueOf(Long.MAX_VALUE);
    private static final int UPGRADE_POWER_CACHE_LIMIT = 16;
    private static final int MAX_CACHED_UPGRADE_BITS = 262_144;
    private static final Map<BigInteger, UpgradePower> UPGRADE_POWERS =
            new LinkedHashMap<>(UPGRADE_POWER_CACHE_LIMIT, 0.75F, true);

    private OreProcessingMath() {
    }

    public static BigNumber energyCost(BigNumber inputAmount, long costPerOre) {
        return energyCost(inputAmount, costPerOre, BigInteger.ZERO);
    }

    public static BigNumber outputAmount(BigNumber inputAmount, int recipeOutputCount) {
        return outputAmount(inputAmount, recipeOutputCount, BigInteger.ZERO);
    }

    public static BigNumber energyCost(BigNumber inputAmount, long costPerOre, BigInteger energyUpgradeLevel) {
        if (inputAmount == null || inputAmount.signum() <= 0 || costPerOre <= 0) {
            return new BigNumber(0);
        }
        BigNumber rawCost = inputAmount.deepCopy().multiplySmallInteger(costPerOre);
        UpgradePower discount = upgradePower(energyUpgradeLevel);
        if (rawCost.compareTo(discount.multiplier()) < 0) {
            return BigNumber.valueOf(1);
        }
        BigNumber discounted = applyPowerOfTen(rawCost, discount, true);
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
                spendableEnergy, upgradePower(energyUpgradeLevel), false);
        return floorToInteger(effectiveEnergy.divideSmallInteger(costPerOre));
    }

    public static BigNumber parallelCapacity(BigInteger parallelUpgradeLevel) {
        return upgradePower(parallelUpgradeLevel).multiplier().deepCopy();
    }

    public static BigNumber outputMultiplier(BigInteger outputUpgradeLevel) {
        return upgradePower(outputUpgradeLevel).multiplier().deepCopy();
    }

    public static BigNumber energyCostPerOre(long costPerOre, BigInteger energyUpgradeLevel) {
        if (costPerOre <= 0) return new BigNumber(0);
        return applyPowerOfTen(BigNumber.valueOf(costPerOre), upgradePower(energyUpgradeLevel), true);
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
                .multiply(upgradePower(outputUpgradeLevel).multiplier());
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
        if (requiredEnergy.compareTo(spendableEnergy) <= 0) return BigInteger.ZERO;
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

    private static synchronized UpgradePower upgradePower(BigInteger level) {
        BigInteger normalized = nonNegative(level);
        UpgradePower cached = UPGRADE_POWERS.get(normalized);
        if (cached != null) return cached;
        BigInteger exponent = upgradeExponent(normalized);
        UpgradePower power = new UpgradePower(exponent, powerOfTen(exponent));
        if (normalized.bitLength() <= MAX_CACHED_UPGRADE_BITS) {
            if (UPGRADE_POWERS.size() >= UPGRADE_POWER_CACHE_LIMIT) {
                UPGRADE_POWERS.remove(UPGRADE_POWERS.keySet().iterator().next());
            }
            UPGRADE_POWERS.put(normalized, power);
        }
        return power;
    }

    private static BigNumber powerOfTen(BigInteger exponent) {
        if ((long) exponent.bitLength() > 63L * BigNumber.DIGITS_SIZE * BigNumber.EXPONENT_LAYER_COUNT) {
            return BigNumber.scientific("1", exponent.toString());
        }
        BigNumber power = BigNumber.valueOf(1);
        if (exponent.signum() == 0) return power;
        byte[] bytes = exponent.toByteArray();
        int digitCount = (exponent.bitLength() + 62) / 63;
        for (int position = digitCount - 1; position >= 0; position--) {
            int bitOffset = position * 63;
            int byteIndex = bytes.length - 1 - bitOffset / 8;
            int byteBit = bitOffset % 8;
            int digitBits = 0;
            long digit = 0L;
            while (digitBits < 63 && byteIndex >= 0) {
                int bitCount = Math.min(8 - byteBit, 63 - digitBits);
                long bits = ((bytes[byteIndex] & 0xFFL) >>> byteBit) & ((1L << bitCount) - 1L);
                digit |= bits << digitBits;
                digitBits += bitCount;
                byteIndex--;
                byteBit = 0;
            }
            if (digit != 0L) {
                setExponentDigit(power, position / BigNumber.DIGITS_SIZE,
                        position % BigNumber.DIGITS_SIZE, digit);
            }
        }
        return power;
    }

    private record UpgradePower(BigInteger exponent, BigNumber multiplier) {
    }

    private static BigInteger nonNegative(BigInteger value) {
        return value == null ? BigInteger.ZERO : value.max(BigInteger.ZERO);
    }

    private static BigNumber applyPowerOfTen(BigNumber value, UpgradePower power, boolean divide) {
        if (value == null || value.signum() <= 0) return new BigNumber(0);
        if (power.exponent().signum() == 0) return value.deepCopy();
        if (!divide) return value.deepCopy().multiply(power.multiplier());
        BigInteger discount = power.exponent();
        if (value.compareExponentLevel(power.multiplier()) >= 0) {
            return subtractExponent(value, discount);
        }
        BigInteger adjustedExponent = value.toBigIntegerExponent().subtract(discount);
        BigDecimal coefficient = value.getCoefficient();
        if (adjustedExponent.signum() >= 0) {
            return BigNumber.scientific(coefficient.toPlainString(), adjustedExponent.toString());
        }
        if (adjustedExponent.compareTo(BigInteger.valueOf(Integer.MIN_VALUE)) < 0) {
            return new BigNumber(0);
        }
        return BigNumber.fromBigDecimal(coefficient.scaleByPowerOfTen(adjustedExponent.intValueExact()));
    }

    private static BigNumber subtractExponent(BigNumber value, BigInteger amount) {
        BigNumber shifted = value.deepCopy();
        shifted.decrementExponent();
        BigInteger remaining = amount.subtract(BigInteger.ONE);
        long borrow = 0L;
        for (int position = 0; remaining.signum() > 0 || borrow != 0L; position++) {
            int layer = position / BigNumber.DIGITS_SIZE;
            int index = position % BigNumber.DIGITS_SIZE;
            long current = exponentDigit(shifted, layer, index);
            long incoming = remaining.and(EXPONENT_DIGIT_MASK).longValueExact();
            remaining = remaining.shiftRight(63);
            long next;
            if (borrow == 0L) {
                if (current >= incoming) {
                    next = current - incoming;
                } else {
                    next = Long.MAX_VALUE - (incoming - current) + 1L;
                    borrow = 1L;
                }
            } else if (current > incoming) {
                next = current - incoming - 1L;
                borrow = 0L;
            } else {
                next = Long.MAX_VALUE - (incoming - current);
            }
            setExponentDigit(shifted, layer, index, next);
        }
        return shifted;
    }

    private static long exponentDigit(BigNumber value, int layer, int index) {
        return switch (layer) {
            case 0 -> value.getM(index);
            case 1 -> value.getK(index);
            case 2 -> value.getDigits(index);
            case 3 -> value.getMaxCounter(index);
            case 4 -> value.getMaxPlus1(index);
            case 5 -> value.getMaxPlus2(index);
            default -> throw new ArithmeticException("energy discount exceeds the exponent capacity");
        };
    }

    private static void setExponentDigit(BigNumber value, int layer, int index, long digit) {
        switch (layer) {
            case 0 -> value.setM(index, digit);
            case 1 -> value.setK(index, digit);
            case 2 -> value.setDigits(index, digit);
            case 3 -> value.setMaxCounter(index, digit);
            case 4 -> value.setMaxPlus1(index, digit);
            case 5 -> value.setMaxPlus2(index, digit);
            default -> throw new ArithmeticException("energy discount exceeds the exponent capacity");
        }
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
        if (value.compareExponentLevel(EXACT_ROUNDING_BOUND) > 0) return value.deepCopy();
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
