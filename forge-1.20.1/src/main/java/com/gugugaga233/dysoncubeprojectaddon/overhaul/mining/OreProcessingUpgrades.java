package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.BigNumber;
import java.math.BigInteger;
import java.util.function.Predicate;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

public final class OreProcessingUpgrades {
    private static final BigInteger ZERO = BigInteger.ZERO;
    private BigInteger parallel = ZERO;
    private BigInteger output = ZERO;
    private BigInteger energy = ZERO;
    private BigInteger purchased = ZERO;
    private long purchaseRevision;

    public OreProcessingBatchTerms terms(long cost) {
        return new OreProcessingBatchTerms(cost, parallel, output, energy);
    }

    public BigInteger remaining(BigInteger qi) {
        return OreProcessingMath.remainingUpgradePoints(qi, purchased, parallel.add(output).add(energy));
    }

    public boolean allocate(String action, BigInteger qi, BigNumber demand, BigNumber availableEnergy, long cost) {
        BigInteger points = remaining(qi);
        if (points.signum() <= 0) return false;
        BigInteger[] updated = switch (action) {
            case "parallel", "output", "energy" ->
                    OreProcessingUpgradeAllocator.maximizeOne(parallel, output, energy, BigInteger.ONE, action);
            case "parallel_max", "output_max", "energy_max" ->
                    OreProcessingUpgradeAllocator.maximizeOne(parallel, output, energy, points,
                            action.substring(0, action.length() - 4));
            case "even" -> OreProcessingUpgradeAllocator.evenly(parallel, output, energy, points);
            case "smart" -> OreProcessingUpgradeAllocator.smart(parallel, output, energy, points,
                    demand, availableEnergy, cost);
            default -> null;
        };
        if (updated == null || updated[0].add(updated[1]).add(updated[2]).compareTo(qi.add(purchased)) > 0) {
            return false;
        }
        parallel = updated[0];
        output = updated[1];
        energy = updated[2];
        return true;
    }

    public BigNumber purchaseCost() {
        return OreProcessingMath.replacementQiPointCost(purchased);
    }

    public long purchaseRevision() {
        return purchaseRevision;
    }

    public BigInteger purchased() {
        return purchased;
    }

    public BigInteger remainingPurchased(BigInteger spherePoints) {
        return purchased.subtract(parallel.add(output).add(energy).subtract(spherePoints)
                .max(BigInteger.ZERO)).max(BigInteger.ZERO);
    }

    public boolean purchase(long expectedRevision, Predicate<BigNumber> charge) {
        if (expectedRevision != purchaseRevision || purchaseRevision == Long.MAX_VALUE) return false;
        BigNumber cost = purchaseCost();
        if (cost.signum() > 0 && !charge.test(cost)) return false;
        purchased = purchased.add(BigInteger.ONE);
        purchaseRevision++;
        return true;
    }

    public void load(CompoundTag tag) {
        parallel = readLevel(tag, "parallelUpgradeLevel");
        output = readLevel(tag, "outputUpgradeLevel");
        energy = readLevel(tag, "energyUpgradeLevel");
        purchased = readLevel(tag, "purchasedReplacementQiPoints");
        purchaseRevision = Math.max(0L, tag.getLong("qiPurchaseRevision"));
    }

    public void save(CompoundTag tag) {
        tag.putByteArray("parallelUpgradeLevel", parallel.toByteArray());
        tag.putByteArray("outputUpgradeLevel", output.toByteArray());
        tag.putByteArray("energyUpgradeLevel", energy.toByteArray());
        tag.putByteArray("purchasedReplacementQiPoints", purchased.toByteArray());
        tag.putLong("qiPurchaseRevision", purchaseRevision);
    }

    private static BigInteger readLevel(CompoundTag tag, String key) {
        if (tag.contains(key, Tag.TAG_BYTE_ARRAY)) {
            byte[] raw = tag.getByteArray(key);
            return raw.length == 0 ? ZERO : new BigInteger(raw).max(ZERO);
        }
        try {
            if (tag.contains(key + "Big", Tag.TAG_STRING)) {
                return new BigInteger(tag.getString(key + "Big")).max(ZERO);
            }
        } catch (NumberFormatException ignored) {
        }
        return BigInteger.valueOf(Math.max(0, tag.getInt(key)));
    }
}
