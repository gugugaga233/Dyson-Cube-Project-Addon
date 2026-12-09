package com.gugugaga233.dysoncubeprojectaddon.integration.ae2lt;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.BigNumberNbt;
import net.minecraft.nbt.CompoundTag;
import sonar.fluxnetworks.api.energy.BigNumber;

public final class BigNumberLightningBuffer {
    private BigNumber stored = new BigNumber(0);

    public BigNumber getStored() {
        return stored.deepCopy();
    }

    public void add(BigNumber amount) {
        if (amount != null && amount.signum() > 0) {
            stored.addEnergy(amount.deepCopy());
        }
    }

    public BigNumber extract(BigNumber maximum, boolean simulate) {
        if (maximum == null || maximum.signum() <= 0) return new BigNumber(0);
        return simulate
                ? stored.quoteContainer(maximum.deepCopy())
                : stored.extractContainer(maximum.deepCopy());
    }

    public void save(CompoundTag tag, String key) {
        tag.put(key, stored.toTag());
    }

    public void load(CompoundTag tag, String key) {
        stored = BigNumberNbt.read(tag, key, new BigNumber(0));
    }
}
