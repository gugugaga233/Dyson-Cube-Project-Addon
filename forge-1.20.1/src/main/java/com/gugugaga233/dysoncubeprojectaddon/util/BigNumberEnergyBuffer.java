package com.gugugaga233.dysoncubeprojectaddon.util;

import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.BigNumber;
import java.math.BigInteger;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

public final class BigNumberEnergyBuffer {
    private final Runnable onChanged;
    private BigNumber energy = new BigNumber(0L);

    public BigNumberEnergyBuffer(Runnable onChanged) {
        this.onChanged = onChanged;
    }

    public BigNumber balance() {
        return energy.deepCopy();
    }

    public boolean isEmpty() {
        return energy.isZero();
    }

    public BigNumber receive(BigNumber amount, boolean simulate) {
        if (amount == null || amount.signum() <= 0) return new BigNumber(0L);
        BigNumber after = energy.deepCopy().add(amount.deepCopy());
        if (after.compareTo(energy) <= 0
                || after.deepCopy().subtract(energy.deepCopy()).compareTo(amount) != 0
                || after.deepCopy().subtract(amount.deepCopy()).compareTo(energy) != 0) {
            return new BigNumber(0L);
        }
        if (!simulate) {
            energy = after;
            onChanged.run();
        }
        return amount.deepCopy();
    }

    public BigNumber extract(BigNumber maximum, boolean simulate) {
        if (maximum == null || maximum.signum() <= 0) return new BigNumber(0L);
        BigNumber request = energy.quote(maximum.deepCopy());
        BigNumber after = measuredRemainder(energy, request);
        if (after == null) return new BigNumber(0L);
        if (!simulate) {
            energy = after;
            onChanged.run();
        }
        return request;
    }

    public static BigNumber quoteDebit(BigNumber balance, BigNumber maximum) {
        BigNumber amount = balance.quote(maximum.deepCopy());
        return measuredRemainder(balance, amount) == null ? new BigNumber(0L) : amount;
    }

    public BigNumber push(BigNumber maximum, BiFunction<BigNumber, Boolean, BigNumber> target) {
        return transfer(maximum, target, () -> energy, remaining -> energy = remaining,
                received -> onChanged.run());
    }

    public void save(CompoundTag tag, String key) {
        if (!energy.isZero()) tag.put(key, energy.toTag());
        else tag.remove(key);
    }

    public void load(CompoundTag tag, String key) {
        energy = tag.contains(key, Tag.TAG_COMPOUND)
                ? BigNumber.fromTag(tag.getCompound(key)) : new BigNumber(0L);
    }

    public static BigNumber transfer(BigNumber maximum, BiFunction<BigNumber, Boolean, BigNumber> target,
                                     Supplier<BigNumber> balance, Consumer<BigNumber> replace,
                                     Consumer<BigNumber> recordDebit) {
        BigNumber initial = balance.get();
        BigNumber offered = maximum == null ? initial.deepCopy() : initial.quote(maximum.deepCopy());
        if (offered.signum() <= 0) return offered;
        BigNumber accepted = target.apply(offered.deepCopy(), true);
        if (accepted == null || accepted.signum() <= 0) return new BigNumber(0L);
        BigNumber reserved = offered.quote(accepted.deepCopy());
        BigNumber before = balance.get();
        BigNumber after = measuredRemainder(before, reserved);
        if (after == null) return new BigNumber(0L);

        replace.accept(after.deepCopy());
        BigNumber consumed = reserved;
        try {
            BigNumber received = target.apply(reserved.deepCopy(), false);
            if (received == null || received.signum() < 0 || received.compareTo(reserved) > 0) {
                throw new IllegalStateException("Energy receiver returned an invalid receipt");
            }
            if (received.compareTo(reserved) < 0) {
                BigNumber current = balance.get();
                if (current.compareTo(after) != 0) {
                    throw new IllegalStateException("Energy source changed during transfer");
                }
                BigNumber settled = received.isZero() ? before : settledRemainder(before, after, received);
                if (settled == null) {
                    throw new IllegalStateException("Energy receipt cannot be represented as a source debit");
                }
                replace.accept(settled);
            }
            consumed = received;
            return received.deepCopy();
        } finally {
            if (balance.get() != before || consumed.signum() > 0) recordDebit.accept(consumed);
        }
    }

    private static BigNumber measuredRemainder(BigNumber before, BigNumber amount) {
        if (amount.signum() <= 0 || before.compareTo(amount) < 0) return null;
        BigNumber after = before.deepCopy().subtract(amount.deepCopy());
        if (after.signum() < 0 || after.compareTo(before) >= 0
                || before.deepCopy().subtract(after.deepCopy()).compareTo(amount) != 0) return null;
        return after;
    }

    private static BigNumber settledRemainder(BigNumber before, BigNumber reservedBalance, BigNumber receipt) {
        BigNumber exact = measuredRemainder(before, receipt);
        if (exact != null) return exact;
        BigNumber calculated = before.deepCopy().subtract(receipt.deepCopy());
        if (calculated.compareTo(reservedBalance) >= 0
                && before.deepCopy().subtract(calculated.deepCopy()).compareTo(receipt) >= 0) return calculated;
        try {
            BigInteger position = before.toBigIntegerExponent()
                    .subtract(BigInteger.valueOf(BigNumber.PRECISION_THRESHOLD - 1L)).max(BigInteger.ZERO);
            BigNumber unit = BigNumber.scientific("1", position.toString());
            BigNumber rounded = calculated.deepCopy().subtract(unit);
            if (rounded.compareTo(reservedBalance) >= 0
                    && before.deepCopy().subtract(rounded.deepCopy()).compareTo(receipt) >= 0) return rounded;
        } catch (ArithmeticException unrepresentableExponent) {
            return null;
        }
        return null;
    }
}
