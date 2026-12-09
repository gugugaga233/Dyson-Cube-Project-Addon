package com.gugugaga233.dysoncubeprojectaddon.util;

import net.minecraft.nbt.CompoundTag;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.BigNumberNbt;
import sonar.fluxnetworks.api.energy.BigNumber;
import sonar.fluxnetworks.api.energy.IBigNumberEnergyStorage;

public final class BigNumberEnergyBuffer implements IBigNumberEnergyStorage {
    private final Runnable onChange;
    private BigNumber energy = new BigNumber(0);

    public BigNumberEnergyBuffer(Runnable onChange) {
        this.onChange = onChange;
    }

    @Override
    public BigNumber getEnergyStored() {
        return energy.deepCopy();
    }

    @Override
    public BigNumber receiveEnergy(BigNumber maximum, boolean simulate) {
        if (maximum == null || maximum.signum() <= 0) return new BigNumber(0);
        BigNumber accepted = maximum.deepCopy();
        if (!simulate) {
            energy.addEnergy(accepted.deepCopy());
            onChange.run();
        }
        return accepted;
    }

    @Override
    public BigNumber extractEnergy(BigNumber maximum, boolean simulate) {
        if (maximum == null || maximum.signum() <= 0) return new BigNumber(0);
        BigNumber extracted = simulate
                ? energy.quoteContainer(maximum.deepCopy())
                : energy.extractContainer(maximum.deepCopy());
        if (!simulate && extracted.signum() > 0) onChange.run();
        return extracted;
    }

    @Override
    public boolean canExtract() {
        return true;
    }

    @Override
    public boolean canReceive() {
        return true;
    }

    public void save(CompoundTag tag, String key) {
        tag.put(key, energy.toTag());
    }

    public void load(CompoundTag tag, String key) {
        load(tag, key, 0L);
    }

    public void load(CompoundTag tag, String key, long legacyEnergy) {
        energy = BigNumberNbt.read(tag, key, BigNumber.valueOf(Math.max(0L, legacyEnergy)));
    }
}
