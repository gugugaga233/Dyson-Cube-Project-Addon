package com.gugugaga233.dysoncubeprojectaddon.util;

import java.util.function.Consumer;
import net.neoforged.neoforge.energy.IEnergyStorage;
import sonar.fluxnetworks.api.energy.BigNumber;
import sonar.fluxnetworks.api.energy.IBigNumberEnergyStorage;
import sonar.fluxnetworks.api.energy.IFNEnergyStorage;

public final class BigNumberEnergyTransfer {
    private BigNumberEnergyTransfer() {
    }

    public static BigNumber available(IBigNumberEnergyStorage source, BigNumber maximum) {
        if (source == null || !source.canExtract() || maximum == null || maximum.signum() <= 0) {
            return new BigNumber(0);
        }
        return clamp(source.extractEnergy(maximum.deepCopy(), true), maximum);
    }

    public static BigNumber push(IBigNumberEnergyStorage source, IBigNumberEnergyStorage bigTarget,
                                 IFNEnergyStorage fluxTarget, IEnergyStorage forgeTarget,
                                 long legacyLimit, Consumer<BigNumber> refund) {
        if (source == null || !source.canExtract()) return new BigNumber(0);
        if (bigTarget != null && bigTarget.canReceive()) {
            BigNumber offered = available(source, source.getEnergyStored());
            if (offered.isEmpty()) return offered;
            BigNumber accepted = clamp(bigTarget.receiveEnergy(offered.deepCopy(), true), offered);
            if (accepted.isEmpty()) return accepted;
            BigNumber extracted = source.extractEnergy(accepted, false);
            if (extracted == null || extracted.signum() <= 0) return new BigNumber(0);
            BigNumber received = new BigNumber(0);
            Throwable failure = null;
            try {
                received = clamp(bigTarget.receiveEnergy(extracted.deepCopy(), false), extracted);
                return received.deepCopy();
            } catch (RuntimeException | Error transferFailure) {
                failure = transferFailure;
                throw transferFailure;
            } finally {
                refund(extracted, received, refund, failure);
            }
        }
        if (legacyLimit <= 0L) return new BigNumber(0);
        if (fluxTarget != null && fluxTarget.canReceive()) {
            long offered = quoteLong(source.extractEnergy(BigNumber.valueOf(legacyLimit), true), legacyLimit);
            if (offered <= 0L) return new BigNumber(0);
            long accepted = Math.max(0L, Math.min(offered, fluxTarget.receiveEnergyL(offered, true)));
            if (accepted <= 0L) return new BigNumber(0);
            BigNumber extracted = source.extractEnergy(BigNumber.valueOf(accepted), false);
            long amount = quoteLong(extracted, accepted);
            BigNumber received = new BigNumber(0);
            Throwable failure = null;
            try {
                received = BigNumber.valueOf(Math.max(0L, Math.min(amount,
                        fluxTarget.receiveEnergyL(amount, false))));
                return received.deepCopy();
            } catch (RuntimeException | Error transferFailure) {
                failure = transferFailure;
                throw transferFailure;
            } finally {
                refund(extracted, received, refund, failure);
            }
        }
        if (forgeTarget != null && forgeTarget.canReceive()) {
            int limit = (int) Math.min(Integer.MAX_VALUE, legacyLimit);
            int offered = (int) quoteLong(source.extractEnergy(BigNumber.valueOf(limit), true), limit);
            if (offered <= 0) return new BigNumber(0);
            int accepted = Math.max(0, Math.min(offered, forgeTarget.receiveEnergy(offered, true)));
            if (accepted <= 0) return new BigNumber(0);
            BigNumber extracted = source.extractEnergy(BigNumber.valueOf(accepted), false);
            int amount = (int) quoteLong(extracted, accepted);
            BigNumber received = new BigNumber(0);
            Throwable failure = null;
            try {
                received = BigNumber.valueOf(Math.max(0, Math.min(amount,
                        forgeTarget.receiveEnergy(amount, false))));
                return received.deepCopy();
            } catch (RuntimeException | Error transferFailure) {
                failure = transferFailure;
                throw transferFailure;
            } finally {
                refund(extracted, received, refund, failure);
            }
        }
        return new BigNumber(0);
    }

    private static BigNumber clamp(BigNumber amount, BigNumber maximum) {
        return amount == null || amount.signum() <= 0 ? new BigNumber(0) : maximum.quote(amount.deepCopy());
    }

    private static long quoteLong(BigNumber amount, long maximum) {
        if (amount == null || amount.signum() <= 0) return 0L;
        if (amount.compareTo(BigNumber.valueOf(maximum)) >= 0) return maximum;
        return Math.max(0L, Math.min(maximum, amount.getEnergyStoredLong()));
    }

    private static void refund(BigNumber extracted, BigNumber received, Consumer<BigNumber> refund,
                               Throwable transferFailure) {
        try {
            BigNumber remainder = extracted.deepCopy().subtract(received.deepCopy());
            if (remainder.signum() > 0) refund.accept(remainder);
        } catch (RuntimeException | Error refundFailure) {
            if (transferFailure == null) throw refundFailure;
            if (transferFailure != refundFailure) transferFailure.addSuppressed(refundFailure);
        }
    }
}
