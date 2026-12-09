package com.gugugaga233.dysoncubeprojectaddon.integration.botania;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.BigNumberNbt;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import sonar.fluxnetworks.api.energy.BigNumber;

public final class ManaOutputBuffer {
    private BigNumber stored = new BigNumber(0);

    public BigNumber getStored() {
        return stored.deepCopy();
    }

    public void add(BigNumber amount) {
        if (amount == null || amount.signum() <= 0) return;
        stored.add(amount.deepCopy());
    }

    public BigNumber pushToAdjacentPools(Level level, BlockPos hubPos, BigNumber maximum) {
        return push(maximum, offered -> BotaniaManaBridge.pushToAdjacentPools(level, hubPos, offered));
    }

    public BigNumber push(BigNumber maximum, Function<BigNumber, BigNumber> output) {
        if (output == null) return new BigNumber(0);
        long limit = Math.min(ManaTransfer.boundedRequest(maximum), ManaTransfer.boundedRequest(getStored()));
        if (limit <= 0L) return new BigNumber(0);
        BigNumber received = output.apply(BigNumber.valueOf(limit));
        long accepted = Math.min(limit, ManaTransfer.boundedRequest(received));
        if (accepted <= 0L) return new BigNumber(0);
        stored.subtract(BigNumber.valueOf(accepted));
        return BigNumber.valueOf(accepted);
    }

    public void write(CompoundTag parent, String key) {
        parent.put(key, stored.toTag());
    }

    public void read(CompoundTag parent, String key) {
        stored = BigNumberNbt.read(parent, key, new BigNumber(0));
    }
}
