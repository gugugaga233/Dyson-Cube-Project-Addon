package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.FluxMath8;
import com.gugugaga233.dysoncubeprojectaddon.util.NumberUtils;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.AbsoluteInteger;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.BigNumber;
import net.minecraft.nbt.CompoundTag;

final class DysonStorageAmount implements Comparable<DysonStorageAmount> {
    static final DysonStorageAmount ZERO = new DysonStorageAmount(new AbsoluteInteger(), null);

    private final AbsoluteInteger integer;
    private final BigNumber layered;

    private DysonStorageAmount(AbsoluteInteger integer, BigNumber layered) {
        this.integer = integer;
        this.layered = layered;
    }

    static DysonStorageAmount legacy(AbsoluteInteger amount) {
        return amount.isZero() ? ZERO : new DysonStorageAmount(amount.copy(), null);
    }

    static DysonStorageAmount finite(long amount) {
        return amount <= 0 ? ZERO : new DysonStorageAmount(AbsoluteInteger.parse(Long.toString(amount)), null);
    }

    static DysonStorageAmount layered(BigNumber amount) {
        if (amount.signum() < 0) throw new IllegalArgumentException("Negative Dyson cell balance");
        return amount.isZero() ? ZERO : new DysonStorageAmount(null, amount.deepCopy());
    }

    static DysonStorageAmount fromLedger(BigNumber amount) {
        AbsoluteInteger exactInteger = FluxMath8.toLegacyTransferInteger(amount);
        return exactInteger.isZero() ? layered(amount) : new DysonStorageAmount(exactInteger, null);
    }

    boolean isZero() {
        return integer != null ? integer.isZero() : layered.isZero();
    }

    CompoundTag save() {
        return integer != null ? FluxMath8.toCompactTag(integer) : layered.toTag();
    }

    BigNumber displayNumber() {
        return integer != null ? FluxMath8.toBigNumber(integer) : layered.deepCopy();
    }

    String display() {
        return integer != null ? NumberUtils.getScientificInteger(integer) : NumberUtils.getCompactBigNumber(layered);
    }

    BigNumber exactNumber() {
        BigNumber number = operand();
        return number == null ? null : number.deepCopy();
    }

    private BigNumber operand() {
        return integer != null ? FluxMath8.toBigNumberLossless(integer) : layered;
    }

    private AbsoluteInteger exactInteger() {
        return integer != null ? integer : FluxMath8.toLegacyTransferInteger(layered);
    }

    long quote(long limit) {
        if (integer != null) return FluxMath8.quoteChunk(integer, limit);
        if (limit <= 0) return 0L;
        if (layered.compareTo(BigNumber.valueOf(limit)) >= 0) return limit;
        return Math.max(0L, Math.min(limit, layered.quoteChunk(limit)));
    }

    @Override
    public int compareTo(DysonStorageAmount other) {
        if (this == other) return 0;
        if (isZero() || other.isZero()) return Boolean.compare(other.isZero(), isZero());
        if (integer != null || other.integer != null) {
            AbsoluteInteger left = exactInteger();
            AbsoluteInteger right = other.exactInteger();
            if (!left.isZero() && !right.isZero()) return left.compareTo(right);
        }
        BigNumber left = operand();
        BigNumber right = other.operand();
        if (left == null || right == null) throw new IllegalArgumentException("Incompatible Dyson balances");
        return left.compareTo(right);
    }

    DysonStorageAmount credit(DysonStorageAmount incoming, boolean strict) {
        if (incoming.isZero()) return this;
        if (isZero()) return incoming;
        if (integer != null) {
            AbsoluteInteger addition = incoming.exactInteger();
            if (!addition.isZero()) {
                AbsoluteInteger result = integer.copy();
                try {
                    FluxMath8.addInPlace(result, addition);
                    return new DysonStorageAmount(result, null);
                } catch (IllegalArgumentException overflow) {
                    return null;
                }
            }
        }
        BigNumber before = operand();
        BigNumber increase = incoming.operand();
        if (before == null || increase == null) return null;
        BigNumber after = before.deepCopy().add(increase.deepCopy());
        int change = after.compareTo(before);
        if (change < 0 || (strict && (change == 0
                || after.deepCopy().subtract(before.deepCopy()).compareTo(increase) != 0
                || after.deepCopy().subtract(increase.deepCopy()).compareTo(before) != 0))) return null;
        return change == 0 ? this : new DysonStorageAmount(null, after);
    }

    Debit debit(DysonStorageAmount maximum, boolean strict) {
        if (isZero() || maximum.isZero()) return null;
        if (integer != null) {
            AbsoluteInteger requested = maximum.exactInteger();
            if (!requested.isZero()) {
                if (integer.compareTo(requested) <= 0) return new Debit(this, ZERO);
                return new Debit(maximum, new DysonStorageAmount(FluxMath8.subtract(integer, requested), null));
            }
        }
        BigNumber before = operand();
        BigNumber requested = maximum.operand();
        if (before == null || requested == null) return null;
        if (before.compareTo(requested) <= 0) return new Debit(this, ZERO);
        BigNumber after = before.deepCopy().subtract(requested.deepCopy());
        int change = after.compareTo(before);
        if (after.signum() < 0 || change > 0 || (strict && (change == 0
                || before.deepCopy().subtract(after.deepCopy()).compareTo(requested) != 0
                || after.deepCopy().add(requested.deepCopy()).compareTo(before) != 0))) return null;
        return new Debit(maximum, change == 0 ? this
                : after.isZero() ? ZERO : new DysonStorageAmount(null, after));
    }

    DysonStorageAmount subtract(DysonStorageAmount amount) {
        if (amount.isZero()) return this;
        Debit debit = debit(amount, true);
        if (debit == null || debit.amount().compareTo(amount) != 0) {
            throw new IllegalStateException("Dyson transfer amount cannot be subtracted exactly");
        }
        return debit.remaining();
    }

    static DysonStorageAmount sumForDisplay(Iterable<DysonStorageAmount> amounts) {
        AbsoluteInteger integers = new AbsoluteInteger();
        BigNumber layers = null;
        try {
            for (DysonStorageAmount amount : amounts) {
                if (amount.integer != null) {
                    FluxMath8.addInPlace(integers, amount.integer);
                } else {
                    if (layers == null) layers = new BigNumber(0L);
                    layers.add(amount.layered.deepCopy());
                }
            }
        } catch (IllegalArgumentException amountOverflow) {
            BigNumber approximate = new BigNumber(0L);
            amounts.forEach(amount -> approximate.add(amount.displayNumber()));
            return layered(approximate);
        }
        return layers == null ? new DysonStorageAmount(integers, null)
                : layered(layers.add(FluxMath8.toBigNumber(integers)));
    }

    record Debit(DysonStorageAmount amount, DysonStorageAmount remaining) {
    }
}
