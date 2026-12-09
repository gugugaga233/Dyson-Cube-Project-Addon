package com.gugugaga233.dysoncubeprojectaddon.util;

import com.gugugaga233.dysoncubeprojectaddon.Config;
import com.gugugaga233.dysoncubeprojectaddon.DCPFluxCapabilities;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonSphereProgressSavedData;
import com.mojang.logging.LogUtils;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.BigNumber;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.IBigNumberEnergyStorage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.energy.IEnergyStorage;
import sonar.fluxnetworks.api.FluxCapabilities;
import sonar.fluxnetworks.api.energy.IFNEnergyStorage;

public final class RayReceiverEnergy implements IBigNumberEnergyStorage {
    private final BigNumberEnergyBuffer buffer;
    private long nextPushAttempt;

    public RayReceiverEnergy(Runnable onChanged) {
        buffer = new BigNumberEnergyBuffer(onChanged);
    }

    public BigNumberEnergyBuffer buffer() {
        return buffer;
    }

    public void collectAndPush(Level level, BlockPos pos, String sphereId) {
        if (level.isDay() && !level.isRaining() && level.canSeeSky(pos.above())) {
            DysonSphereProgressSavedData data = DysonSphereProgressSavedData.get(level);
            if (data != null) data.chargeRayReceiver(sphereId, buffer);
        }
        BlockPos targetPos = pos.below();
        if (buffer.isEmpty() || !level.hasChunkAt(targetPos)) return;
        var target = level.getBlockEntity(targetPos);
        if (target == null || target.isRemoved()) return;
        long tick = level.getGameTime();
        if (tick < nextPushAttempt) return;
        try {
            pushTo(target);
        } catch (RuntimeException failure) {
            nextPushAttempt = tick + 200L;
            LogUtils.getLogger().error("Ray receiver output failed at {} towards {}", pos, targetPos, failure);
        }
    }

    private void pushTo(BlockEntity target) {
        var big = target.getCapability(DCPFluxCapabilities.BIG_NUMBER_ENERGY, Direction.UP).orElse(null);
        if (big != null && big.canReceive()) {
            buffer.push(null, big::receiveEnergy);
            return;
        }
        var flux = target.getCapability(FluxCapabilities.FN_ENERGY_STORAGE, Direction.UP).orElse(null);
        if (flux != null && flux.canReceive()) {
            buffer.push(BigNumber.valueOf(Config.RAY_RECEIVER_EXTRACT_POWER), (offered, simulate) ->
                    BigNumber.valueOf(flux.receiveEnergyL(offered.getEnergyStoredLong(), simulate)));
            return;
        }
        var forge = target.getCapability(ForgeCapabilities.ENERGY, Direction.UP).orElse(null);
        if (forge != null && forge.canReceive()) {
            buffer.push(BigNumber.valueOf(Math.min(Integer.MAX_VALUE, Config.RAY_RECEIVER_EXTRACT_POWER)),
                    (offered, simulate) -> BigNumber.valueOf(
                            forge.receiveEnergy((int) offered.getEnergyStoredLong(), simulate)));
        }
    }

    @Override public BigNumber receiveEnergy(BigNumber amount, boolean simulate) {
        return buffer.receive(amount, simulate);
    }

    @Override public BigNumber extractEnergy(BigNumber amount, boolean simulate) {
        return buffer.extract(amount, simulate);
    }

    @Override public BigNumber getEnergyStored() { return buffer.balance(); }
    @Override public boolean canExtract() { return true; }
    @Override public boolean canReceive() { return true; }

    public final IFNEnergyStorage flux = new IFNEnergyStorage() {
        @Override public long receiveEnergyL(long amount, boolean simulate) {
            return receiveEnergy(BigNumber.valueOf(amount), simulate).getEnergyStoredLong();
        }
        @Override public long extractEnergyL(long amount, boolean simulate) {
            return extractEnergy(BigNumber.valueOf(amount), simulate).getEnergyStoredLong();
        }
        @Override public long getEnergyStoredL() { return getEnergyStored().getEnergyStoredLong(); }
        @Override public long getMaxEnergyStoredL() { return Long.MAX_VALUE; }
        @Override public boolean canExtract() { return true; }
        @Override public boolean canReceive() { return true; }
    };

    public final IEnergyStorage forge = new IEnergyStorage() {
        @Override public int receiveEnergy(int amount, boolean simulate) {
            return (int) RayReceiverEnergy.this.receiveEnergy(
                    BigNumber.valueOf(amount), simulate).getEnergyStoredLong();
        }
        @Override public int extractEnergy(int amount, boolean simulate) {
            return (int) RayReceiverEnergy.this.extractEnergy(
                    BigNumber.valueOf(amount), simulate).getEnergyStoredLong();
        }
        @Override public int getEnergyStored() {
            return (int) Math.min(Integer.MAX_VALUE, RayReceiverEnergy.this.getEnergyStored().getEnergyStoredLong());
        }
        @Override public int getMaxEnergyStored() { return Integer.MAX_VALUE; }
        @Override public boolean canExtract() { return true; }
        @Override public boolean canReceive() { return true; }
    };
}
