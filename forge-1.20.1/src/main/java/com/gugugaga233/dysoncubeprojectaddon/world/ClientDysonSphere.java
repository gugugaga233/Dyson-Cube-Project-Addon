/*
 * Decompiled with CFR 0.152.
 */
package com.gugugaga233.dysoncubeprojectaddon.world;

import com.gugugaga233.dysoncubeprojectaddon.network.ClientboundOpenDysonHubPacket;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.UniverseHierarchy;
import com.gugugaga233.dysoncubeprojectaddon.util.NumberUtils;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.AbsoluteInteger;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.BigNumber;

public class ClientDysonSphere {
    public static DysonSphereProgressSavedData DYSON_SPHERE_PROGRESS = new DysonSphereProgressSavedData();

    public static ClientboundOpenDysonHubPacket createHubPacket() {
        DysonSphereProgressSavedData data = DYSON_SPHERE_PROGRESS;
        AbsoluteInteger totalWrapped = data.getTotalWrappedExact();
        AbsoluteInteger hierarchyLayers = data.getCosmicHeart().getHierarchyEffectLayersExact();
        BigNumber generatedEnergy = new BigNumber(0);
        BigNumber storedEnergy = new BigNumber(0);
        double totalPower = 0.0D;
        for (DysonSphereStructure sphere : data.getSpheres().values()) {
            generatedEnergy.addEnergy(sphere.getRawEnergy());
            storedEnergy.addEnergy(sphere.getStoredEnergy());
            totalPower = Math.max(totalPower, sphere.getCachedTotalPowerFE());
        }
        return new ClientboundOpenDysonHubPacket(
                data.getCurrentStarData().serializeToString(),
                totalPower,
                data.getTotalWrapped(),
                totalWrapped.toCalculationString(),
                UniverseHierarchy.getUnlockedLevel(totalWrapped).name(),
                NumberUtils.getDisplayAbsoluteInteger(UniverseHierarchy.effectiveBatchSize(
                        totalWrapped, hierarchyLayers)),
                NumberUtils.getDisplayAbsoluteInteger(UniverseHierarchy.nextBatchThreshold(totalWrapped)),
                UniverseHierarchy.isBatchSizeCapped(totalWrapped, hierarchyLayers),
                data.isUniverseAwakened(),
                data.getMaximumDarkMatterResonanceExact().toCalculationString(),
                data.getCosmicHeart().isActive(),
                data.getCosmicHeart().getProgress().doubleValue(),
                data.isCosmicHeartComplete(),
                data.getCosmicHeart().getBatchCountDisplay(),
                NumberUtils.getDisplayAbsoluteInteger(data.getQueuedCosmicHeartsExact()),
                data.getCosmicHeart().getBeamProgressDisplay(),
                data.getCosmicHeart().getSolarPanelProgressDisplay(),
                NumberUtils.getCompactBigNumber(generatedEnergy),
                NumberUtils.getCompactBigNumber(storedEnergy),
                NumberUtils.getCompactBigNumberStorageCalculation(generatedEnergy),
                NumberUtils.getCompactBigNumberStorageCalculation(storedEnergy));
    }
}


