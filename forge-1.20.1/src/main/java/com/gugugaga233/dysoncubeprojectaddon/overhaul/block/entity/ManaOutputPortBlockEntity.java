package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.OverhaulContent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public final class ManaOutputPortBlockEntity extends BlockEntity {
    public ManaOutputPortBlockEntity(BlockPos pos, BlockState state) {
        super(OverhaulContent.getManaOutputPortBEType(), pos, state);
    }

    public CosmicMiningHubBlockEntity findHub() {
        if (level == null || isRemoved()) return null;
        for (var face : Direction.values()) {
            var adjacent = worldPosition.relative(face);
            if (level.hasChunkAt(adjacent) && level.getBlockEntity(adjacent) instanceof CosmicMiningHubBlockEntity hub) {
                return hub;
            }
        }
        return null;
    }
}
