package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import com.gugugaga233.dysoncubeprojectaddon.integration.ae2lt.PlanetaryLightningBuffer;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetaryLightningResource;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import sonar.fluxnetworks.api.energy.BigNumber;

public final class MiningHubAE2LightningTestFixture extends CosmicMiningHubBlockEntity {
    private int extractionCalls;
    private BigNumber refunded = BigNumber.valueOf(0);

    public MiningHubAE2LightningTestFixture(PlanetaryLightningBuffer buffer) {
        super(BlockEntityType.CHEST, BlockPos.ZERO, Blocks.CHEST.defaultBlockState());
        CompoundTag tag = new CompoundTag();
        buffer.save(tag);
        tag.put("energy", BigNumber.valueOf(500).toTag());
        loadAdditional(tag, null);
    }

    @Override
    public boolean isActiveHub() {
        return true;
    }

    @Override
    public BigNumber extractLightning(PlanetaryLightningResource resource, BigNumber maximum, boolean simulate) {
        if (!simulate) extractionCalls++;
        return super.extractLightning(resource, maximum, simulate);
    }

    @Override
    public void refundLightning(PlanetaryLightningResource resource, BigNumber amount) {
        super.refundLightning(resource, amount);
        if (amount != null && amount.signum() > 0) refunded.addEnergy(amount.deepCopy());
    }

    public int extractionCalls() {
        return extractionCalls;
    }

    public BigNumber refundedLightning() {
        return refunded.deepCopy();
    }
}
