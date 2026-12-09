package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.placement.PlacementModifier;

final class NaturalResourcePlacement {
    private static final String MEKANISM_GENERATION_SWITCH =
            "mekanism.common.world.DisableableFeaturePlacement";

    private NaturalResourcePlacement() {
    }

    static boolean allowsScan(PlacedFeature feature) {
        for (PlacementModifier modifier : feature.placement()) {
            if (!modifier.getClass().getName().equals(MEKANISM_GENERATION_SWITCH)) continue;
            try (var positions = modifier.getPositions(null, RandomSource.create(0L), BlockPos.ZERO)) {
                if (positions.findAny().isEmpty()) return false;
            } catch (RuntimeException | LinkageError failure) {
                LogUtils.getLogger().debug("Skipping natural resource placement with an unreadable Mekanism switch",
                        failure);
                return false;
            }
        }
        return true;
    }
}
