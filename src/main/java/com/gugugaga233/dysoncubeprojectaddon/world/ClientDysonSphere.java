/*
 * Decompiled with CFR 0.152.
 */
package com.gugugaga233.dysoncubeprojectaddon.world;

import com.gugugaga233.dysoncubeprojectaddon.network.ClientboundOpenDysonHubPacket;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.UniverseHierarchy;
import com.gugugaga233.dysoncubeprojectaddon.util.NumberUtils;
import sonar.fluxnetworks.api.energy.AbsoluteInteger;
import sonar.fluxnetworks.api.energy.BigNumber;

public class ClientDysonSphere {
    public static DysonSphereProgressSavedData DYSON_SPHERE_PROGRESS = new DysonSphereProgressSavedData();
    private static long activeHubBlockPos;
    private static String activeEnergySourceId = "";

    public static void rememberHubPacket(ClientboundOpenDysonHubPacket packet) {
        if (packet == null) return;
        activeHubBlockPos = packet.blockPos;
        activeEnergySourceId = packet.energySourceId == null ? "" : packet.energySourceId;
    }

    public static ClientboundOpenDysonHubPacket createHubPacket() {
        DysonSphereProgressSavedData data = DYSON_SPHERE_PROGRESS;
        AbsoluteInteger totalWrapped = data.getTotalWrappedExact();
        AbsoluteInteger hierarchyLayers = data.getCosmicHeart().getHierarchyEffectLayersExact();
        String sourceId = data.resolveSphereId(activeEnergySourceId);
        DysonSphereStructure selectedSphere = data.getSpheres().get(sourceId);
        BigNumber generatedEnergy = selectedSphere == null
                ? new BigNumber(0) : selectedSphere.getRawEnergy();
        BigNumber storedEnergy = selectedSphere == null
                ? new BigNumber(0) : selectedSphere.getStoredEnergy();
        double totalPower = selectedSphere == null ? 0.0D : selectedSphere.getCachedTotalPowerFE();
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
                NumberUtils.getCompactBigNumberStorageCalculation(storedEnergy),
                activeHubBlockPos, sourceId, String.join(";", data.getSphereIds()));
    }
}


