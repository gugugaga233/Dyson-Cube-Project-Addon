package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.OverhaulContent;
import com.gugugaga233.dysoncubeprojectaddon.integration.botania.BotaniaManaBridge;
import com.gugugaga233.dysoncubeprojectaddon.util.NumberUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import sonar.fluxnetworks.api.energy.BigNumber;

public class ManaOutputPortBlockEntity extends BlockEntity {
    private final MiningHubLookupCache<CosmicMiningHubBlockEntity> hubCache = new MiningHubLookupCache<>();

    public ManaOutputPortBlockEntity(BlockPos pos, BlockState state) {
        super(OverhaulContent.getManaOutputPortBEType(), pos, state);
    }

    public CosmicMiningHubBlockEntity findHub() {
        if (level == null || isRemoved()) return null;
        return hubCache.get(level.getGameTime(), null,
                owner -> MiningConnectionResolver.findHub(this, owner));
    }

    public boolean isConnected() {
        return findHub() != null;
    }

    public String getManaDisplay() {
        CosmicMiningHubBlockEntity hub = findHub();
        return hub == null ? "0" : NumberUtils.getCompactBigNumber(hub.getStoredMana());
    }

    public BigNumber pushToAdjacentPools(BigNumber requested) {
        return BotaniaManaBridge.pushToAdjacentPools(level, worldPosition, requested);
    }

    @Override
    public void onLoad() {
        hubCache.invalidate();
        super.onLoad();
    }

    @Override
    public void setRemoved() {
        hubCache.invalidate();
        super.setRemoved();
    }

    @Override
    public void clearRemoved() {
        super.clearRemoved();
        hubCache.invalidate();
    }

    @Override
    public void onChunkUnloaded() {
        hubCache.invalidate();
        super.onChunkUnloaded();
    }
}
