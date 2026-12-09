package com.gugugaga233.dysoncubeprojectaddon.util;

import com.gugugaga233.dysoncubeprojectaddon.world.DysonSphereStructure;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import sonar.fluxnetworks.api.FluxCapabilities;
import sonar.fluxnetworks.api.energy.BigNumber;
import sonar.fluxnetworks.api.energy.IBigNumberEnergyStorage;
import sonar.fluxnetworks.api.energy.IFNEnergyStorage;

public final class RayReceiverEnergySource implements IBigNumberEnergyStorage {
    private final BigNumberEnergyBuffer buffer;
    private final Supplier<Source> sharedSource;

    public RayReceiverEnergySource(BigNumberEnergyBuffer buffer, Supplier<Source> sharedSource) {
        this.buffer = buffer;
        this.sharedSource = sharedSource;
    }

    public record Source(Object key, IBigNumberEnergyStorage storage, Consumer<BigNumber> refund) {
    }

    public Source localSource(Object key) {
        return new Source(key, buffer, amount -> buffer.receiveEnergy(amount, false));
    }

    public List<Source> outputSources(Object localKey) {
        Source shared = sharedSource.get();
        return shared == null ? List.of(localSource(localKey)) : List.of(localSource(localKey), shared);
    }

    public static Source sphereSource(Object key, DysonSphereStructure sphere, Runnable onChange) {
        return sphereSource(key, null, sphere, onChange, () -> true);
    }

    public static Source sphereSource(Object key, IBigNumberEnergyStorage delegate,
                                      DysonSphereStructure sphere, Runnable onChange,
                                      BooleanSupplier available) {
        IBigNumberEnergyStorage storage = new IBigNumberEnergyStorage() {
            @Override public BigNumber receiveEnergy(BigNumber maximum, boolean simulate) {
                return new BigNumber(0);
            }
            @Override public BigNumber extractEnergy(BigNumber maximum, boolean simulate) {
                if (!canExtract()) return new BigNumber(0);
                BigNumber extracted = delegate == null
                        ? sphere.extractEnergy(maximum, simulate) : delegate.extractEnergy(maximum, simulate);
                if (!simulate && extracted != null && extracted.signum() > 0) onChange.run();
                return extracted;
            }
            @Override public BigNumber getEnergyStored() {
                return !canExtract() ? new BigNumber(0)
                        : delegate == null ? sphere.getStoredEnergy() : delegate.getEnergyStored();
            }
            @Override public boolean canExtract() {
                return available.getAsBoolean() && (delegate == null || delegate.canExtract());
            }
            @Override public boolean canReceive() { return false; }
        };
        return new Source(key, storage, amount -> {
            sphere.refundEnergy(amount);
            onChange.run();
        });
    }

    public BigNumber tick(Level level, BlockPos position, long legacyLimit) {
        BlockPos targetPosition = position.below();
        BlockState targetState = level.getBlockState(targetPosition);
        BlockEntity targetEntity = level.getBlockEntity(targetPosition);
        IBigNumberEnergyStorage big = level.getCapability(
                FluxCapabilities.BIG_NUMBER_BLOCK, targetPosition, targetState, targetEntity, Direction.UP);
        IFNEnergyStorage flux = level.getCapability(
                FluxCapabilities.BLOCK, targetPosition, targetState, targetEntity, Direction.UP);
        IEnergyStorage forge = level.getCapability(
                Capabilities.EnergyStorage.BLOCK, targetPosition, targetState, targetEntity, Direction.UP);
        return push(big, flux, forge, legacyLimit);
    }

    public BigNumber push(IBigNumberEnergyStorage big, IFNEnergyStorage flux,
                          IEnergyStorage forge, long legacyLimit) {
        return push(outputSources(this), big, flux, forge, legacyLimit);
    }

    @Override public BigNumber receiveEnergy(BigNumber maximum, boolean simulate) {
        return buffer.receiveEnergy(maximum, simulate);
    }

    @Override public BigNumber extractEnergy(BigNumber maximum, boolean simulate) {
        return extract(outputSources(this), maximum, simulate, null);
    }

    @Override public BigNumber getEnergyStored() {
        return total(outputSources(this));
    }

    @Override public boolean canExtract() { return true; }
    @Override public boolean canReceive() { return true; }

    public static BigNumber push(List<Source> sources, IBigNumberEnergyStorage big,
                                 IFNEnergyStorage flux, IEnergyStorage forge, long legacyLimit) {
        TransferStorage transfer = new TransferStorage(sources);
        return BigNumberEnergyTransfer.push(transfer, big, flux, forge, legacyLimit, transfer::refund);
    }

    private static BigNumber extract(List<Source> sources, BigNumber maximum, boolean simulate,
                                      List<Withdrawal> withdrawals) {
        if (maximum == null || maximum.signum() <= 0) return new BigNumber(0);
        BigNumber total = new BigNumber(0);
        for (Source source : sources) {
            BigNumber remaining = maximum.deepCopy().subtract(total.deepCopy());
            if (remaining.signum() <= 0) break;
            if (!source.storage().canExtract()) continue;
            BigNumber extracted = source.storage().extractEnergy(remaining.deepCopy(), simulate);
            if (extracted == null || extracted.signum() <= 0) continue;
            BigNumber amount = remaining.quote(extracted.deepCopy());
            total.addEnergy(amount.deepCopy());
            if (!simulate && withdrawals != null) withdrawals.add(new Withdrawal(source, amount));
        }
        return total;
    }

    private static BigNumber total(List<Source> sources) {
        BigNumber total = new BigNumber(0);
        for (Source source : sources) {
            BigNumber reported = source.storage().getEnergyStored();
            BigNumber maximum = reported == null || reported.signum() <= 0
                    ? BigNumber.valueOf(Long.MAX_VALUE) : reported;
            total.addEnergy(BigNumberEnergyTransfer.available(source.storage(), maximum));
        }
        return total;
    }

    private record Withdrawal(Source source, BigNumber amount) {
    }

    private static final class TransferStorage implements IBigNumberEnergyStorage {
        private final List<Source> sources;
        private final List<Withdrawal> withdrawals = new ArrayList<>();

        private TransferStorage(List<Source> sources) {
            this.sources = List.copyOf(sources);
        }

        @Override public BigNumber receiveEnergy(BigNumber maximum, boolean simulate) {
            return new BigNumber(0);
        }
        @Override public BigNumber extractEnergy(BigNumber maximum, boolean simulate) {
            return extract(sources, maximum, simulate, withdrawals);
        }
        @Override public BigNumber getEnergyStored() { return total(sources); }
        @Override public boolean canExtract() { return true; }
        @Override public boolean canReceive() { return false; }

        private void refund(BigNumber amount) {
            BigNumber remaining = amount.deepCopy();
            Throwable failure = null;
            try {
                for (int index = withdrawals.size() - 1; index >= 0 && remaining.signum() > 0; index--) {
                    Withdrawal withdrawal = withdrawals.get(index);
                    BigNumber returned = remaining.quote(withdrawal.amount().deepCopy());
                    remaining.subtract(returned.deepCopy());
                    try {
                        withdrawal.source().refund().accept(returned.deepCopy());
                    } catch (RuntimeException | Error refundFailure) {
                        if (failure == null) failure = refundFailure;
                        else if (failure != refundFailure) failure.addSuppressed(refundFailure);
                    }
                }
            } finally {
                withdrawals.clear();
            }
            if (failure instanceof RuntimeException runtime) throw runtime;
            if (failure instanceof Error error) throw error;
        }
    }
}
