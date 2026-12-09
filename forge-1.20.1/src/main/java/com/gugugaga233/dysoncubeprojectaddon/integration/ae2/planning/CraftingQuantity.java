package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.Objects;
import net.minecraft.nbt.CompoundTag;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.AbsoluteInteger;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.BigNumber;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.FluxMath8;

public final class CraftingQuantity implements Comparable<CraftingQuantity> {
    private static final MathContext QUANTITY_PRECISION =
            new MathContext(BigNumber.PRECISION_THRESHOLD, RoundingMode.DOWN);
    private static final CraftingQuantity ZERO = new CraftingQuantity(new BigNumber(0L));
    private static final CraftingQuantity ONE = new CraftingQuantity(new BigNumber(1L));
    private static final MathContext UPPER_QUOTIENT_PRECISION =
            new MathContext(BigNumber.PRECISION_THRESHOLD, RoundingMode.CEILING);
    private static final BigNumber UNIT_INCREMENT_LIMIT =
            BigNumber.scientific("1", BigNumber.PRECISION_THRESHOLD - 1L);

    private final BigNumber value;

    private CraftingQuantity(BigNumber value) {
        if (value.signum() < 0) throw new IllegalArgumentException("quantity must not be negative");
        BigDecimal coefficient = value.getCoefficient();
        if (coefficient.precision() > BigNumber.PRECISION_THRESHOLD) {
            CompoundTag rounded = value.toTag();
            rounded.putString("coefficient", coefficient.round(QUANTITY_PRECISION).stripTrailingZeros().toPlainString());
            this.value = BigNumber.fromTag(rounded);
        } else {
            this.value = value.deepCopy();
        }
    }

    public static CraftingQuantity zero() {
        return ZERO;
    }

    public static CraftingQuantity one() {
        return ONE;
    }

    public static CraftingQuantity of(long value) {
        if (value < 0L) throw new IllegalArgumentException("quantity must not be negative");
        return value == 0L ? ZERO : new CraftingQuantity(new BigNumber(value));
    }

    public static CraftingQuantity from(BigNumber value) {
        return new CraftingQuantity(Objects.requireNonNull(value, "value"));
    }

    public static CraftingQuantity scientific(String coefficient, AbsoluteInteger exponent) {
        return from(FluxMath8.scientific(coefficient, Objects.requireNonNull(exponent, "exponent")));
    }

    public BigNumber toFluxValue() {
        return value.deepCopy();
    }

    public CompoundTag toTag() {
        return value.toTag();
    }

    public static CraftingQuantity fromTag(CompoundTag tag) {
        return from(BigNumber.fromTag(Objects.requireNonNull(tag, "tag")));
    }

    public boolean isZero() {
        return value.isZero();
    }

    public int signum() {
        return value.signum();
    }

    public boolean isWholeNumber() {
        int fractionalPlaces = value.getCoefficient().stripTrailingZeros().scale();
        return fractionalPlaces <= 0 || value.compareExponentLevel(
                BigNumber.scientific("1", fractionalPlaces)) >= 0;
    }

    public CraftingQuantity add(CraftingQuantity other) {
        return from(value.deepCopy().add(Objects.requireNonNull(other, "other").value));
    }

    public CraftingQuantity subtract(CraftingQuantity other) {
        Objects.requireNonNull(other, "other");
        if (compareTo(other) < 0) throw new ArithmeticException("quantity underflow");
        return from(value.deepCopy().subtract(other.value));
    }

    public CraftingQuantity multiply(CraftingQuantity other) {
        return from(value.deepCopy().multiply(Objects.requireNonNull(other, "other").value));
    }

    static CraftingQuantity compressionFactor(int tiers) {
        var lower = compressionPowerBound(tiers, RoundingMode.DOWN).round(QUANTITY_PRECISION);
        var upper = compressionPowerBound(tiers, RoundingMode.CEILING).round(QUANTITY_PRECISION);
        var factor = lower.compareTo(upper) == 0 ? lower : new BigDecimal(BigInteger.valueOf(9L).pow(tiers));
        int exponent = factor.precision() - factor.scale() - 1;
        return from(BigNumber.scientific(
                factor.scaleByPowerOfTen(-exponent).round(QUANTITY_PRECISION).toPlainString(), exponent));
    }

    private static BigDecimal compressionPowerBound(int tiers, RoundingMode rounding) {
        var context = new MathContext(BigNumber.PRECISION_THRESHOLD + 20, rounding);
        var result = BigDecimal.ONE;
        var power = BigDecimal.valueOf(9L);
        for (int remaining = tiers; remaining > 0; remaining >>>= 1) {
            if ((remaining & 1) != 0) result = result.multiply(power, context);
            if (remaining > 1) power = power.multiply(power, context);
        }
        return result;
    }

    public CraftingQuantity min(CraftingQuantity other) {
        return compareTo(other) <= 0 ? this : other;
    }

    public FiniteBatch takeFiniteBatch(long maximum) {
        if (maximum <= 0L) throw new IllegalArgumentException("maximum must be positive");
        if (isZero()) return new FiniteBatch(0L, this);

        long amount = value.quoteChunk(maximum);
        if (amount <= 0L) return new FiniteBatch(0L, this);

        BigNumber remainder = value.deepCopy();
        remainder.subtract(new BigNumber(amount));
        if (remainder.compareTo(value) >= 0) {
            return new FiniteBatch(0L, this);
        }
        return new FiniteBatch(amount, from(remainder));
    }

    public CraftingQuantity ceilDivideByRecipeYield(CraftingQuantity yield) {
        long divisor = Objects.requireNonNull(yield, "yield").exactPositiveLong("recipe output amount");
        if (divisor == 1L) return this;
        var exact = value.getExactEnergyLong();
        if (exact.isPresent()) {
            long amount = exact.getAsLong();
            long quotient = amount / divisor;
            return of(quotient + (amount % divisor == 0L ? 0L : 1L));
        }

        if (value.compareTo(UNIT_INCREMENT_LIMIT.multiplySmallInteger(divisor)) >= 0) {
            BigDecimal coefficient = value.getCoefficient().divide(
                    BigDecimal.valueOf(divisor), UPPER_QUOTIENT_PRECISION);
            int shift = coefficient.precision() - coefficient.scale() - 1;
            BigNumber exponent = value.deepCopy();
            for (int position = 0; position > shift; position--) exponent.decrementExponent();
            CompoundTag quotient = exponent.toTag();
            quotient.putString("coefficient", coefficient.scaleByPowerOfTen(-shift).toPlainString());
            return fromTag(quotient);
        }

        CraftingQuantity quotient = from(value.divideSmallInteger(divisor));
        return quotient.multiply(yield).compareTo(this) >= 0 ? quotient : quotient.add(one());
    }

    public CraftingQuantity floorDivideByRecipeInput(CraftingQuantity input) {
        long divisor = Objects.requireNonNull(input, "input").exactPositiveLong("recipe input amount");
        return divisor == 1L ? this : from(value.divideSmallInteger(divisor));
    }

    public long exactPositiveLong(String name) {
        if (value.signum() <= 0) throw new PlanningFallback(name + " must be positive");
        return value.getExactEnergyLong().orElseThrow(
                () -> new PlanningFallback(name + " exceeds the finite workbench-recipe boundary"));
    }

    @Override
    public int compareTo(CraftingQuantity other) {
        return value.compareTo(Objects.requireNonNull(other, "other").value);
    }

    @Override
    public boolean equals(Object other) {
        return this == other || other instanceof CraftingQuantity quantity
                && compareTo(quantity) == 0;
    }

    @Override
    public int hashCode() {
        return value.toScientificString().hashCode();
    }

    @Override
    public String toString() {
        return value.toScientificString();
    }

    public record FiniteBatch(long amount, CraftingQuantity remainder) {
        public FiniteBatch {
            if (amount < 0L) throw new IllegalArgumentException("amount must not be negative");
            Objects.requireNonNull(remainder, "remainder");
        }

        public boolean isEmpty() {
            return amount == 0L;
        }
    }
}
