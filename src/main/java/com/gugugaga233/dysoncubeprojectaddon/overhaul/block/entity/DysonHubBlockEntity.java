package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import com.gugugaga233.dysoncubeprojectaddon.DysonCubeProject;
import com.gugugaga233.dysoncubeprojectaddon.network.ClientboundOpenDysonHubPacket;
import com.gugugaga233.dysoncubeprojectaddon.network.DysonSphereSyncMessage;
import com.gugugaga233.dysoncubeprojectaddon.integration.ftbteams.FTBTeamsHubAccess;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.OverhaulContent;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.BigNumberNbt;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.UniverseHierarchy;
import com.gugugaga233.dysoncubeprojectaddon.util.NumberUtils;
import sonar.fluxnetworks.api.energy.BigNumber;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.StarData;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonSphereProgressSavedData;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonSphereStructure;
import com.gugugaga233.dysoncubeprojectaddon.world.HubOwnershipSavedData;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.energy.IEnergyStorage;
import sonar.fluxnetworks.api.energy.IBigNumberEnergyStorage;
import sonar.fluxnetworks.api.energy.IFNEnergyStorage;
import sonar.fluxnetworks.api.energy.AbsoluteInteger;

/**
 * 戴森寰宇中枢方块实体
 * <p>
 * 每 tick 同步最新星体数据。右键后由客户端网络处理器打开中枢界面。
 */
public class DysonHubBlockEntity extends BlockEntity {
    private static final String HUB_TYPE = "dyson_hub";

    private UUID ownerUuid;
    private String dysonSphereId = "";
    private StarData currentStar = StarData.SUN;
    private double totalPower = 0;
    private long totalWrapped = 0L;
    private String totalWrappedExact = "0";
    private AbsoluteInteger totalWrappedValue = new AbsoluteInteger();
    private String hierarchyLevel = "SINGLE_STAR";
    private boolean universeAwakened = false;
    private AbsoluteInteger darkMatterResonance = new AbsoluteInteger();
    private AbsoluteInteger hierarchyEffectLayers = new AbsoluteInteger();
    private boolean cosmicHeartActive = false;
    private double cosmicHeartProgress = 0;
    private boolean cosmicHeartComplete = false;
    private String cosmicHeartBatchDisplay = "0";
    private String queuedCosmicHeartDisplay = "0";
    private String cosmicHeartBeamDisplay = "0 / 0";
    private String cosmicHeartSailDisplay = "0 / 0";
    private String interactionMode = "DYSON_SPHERE";
    private double antimatterProgress = 0;

    /** 聚合缓存快照；真实能量仍由各个 DysonSphereStructure 持有，避免重复记账。 */
    public BigNumber rawEnergy = new BigNumber(0);
    private BigNumber generatedEnergy = new BigNumber(0);
    private BigNumber storedEnergy = new BigNumber(0);
    private final IBigNumberEnergyStorage bigEnergyStorage = new HubBigEnergyStorage();
    private final IFNEnergyStorage fluxEnergyStorage = new HubFluxEnergyStorage();
    private final IEnergyStorage forgeEnergyStorage = new HubForgeEnergyStorage();

    public DysonHubBlockEntity(BlockPos pos, BlockState state) {
        this(OverhaulContent.getDysonHubBEType(), pos, state);
    }

    DysonHubBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public void tick() {
        if (level == null || level.isClientSide) return;
        if (!isActiveHub()) return;
        if (level.getGameTime() % 20L != 0L) return;
        DysonSphereProgressSavedData data = DysonSphereProgressSavedData.get(level);
        if (data != null) {
            refreshSnapshot(data);
        }
    }

    private void refreshSnapshot(DysonSphereProgressSavedData data) {
        this.totalWrapped = data.getTotalWrapped();
        this.totalWrappedValue = data.getTotalWrappedExact();
        this.totalWrappedExact = this.totalWrappedValue.toCalculationString();
        this.currentStar = data.getCurrentStarData();
        this.universeAwakened = data.isUniverseAwakened();
        String sourceId = resolveEnergySourceId(data);
        DysonSphereStructure selectedSphere = data.getSpheres().get(sourceId);
        BigNumber totalGeneratedEnergy = selectedSphere == null
                ? new BigNumber(0) : selectedSphere.getRawEnergy();
        BigNumber totalStoredEnergy = selectedSphere == null
                ? new BigNumber(0) : selectedSphere.getStoredEnergy();
        double maxDoublePower = selectedSphere == null ? 0 : selectedSphere.getCachedTotalPowerFE();
        generatedEnergy = totalGeneratedEnergy;
        storedEnergy = totalStoredEnergy;
        rawEnergy = totalStoredEnergy.deepCopy();
        this.totalPower = maxDoublePower;
        this.darkMatterResonance = data.getMaximumDarkMatterResonanceExact();
        this.hierarchyEffectLayers = data.getCosmicHeart().getHierarchyEffectLayersExact();
        this.cosmicHeartActive = data.getCosmicHeart().isActive();
        this.cosmicHeartProgress = data.getCosmicHeart().getProgress().doubleValue();
        this.cosmicHeartComplete = data.isCosmicHeartComplete();
        this.cosmicHeartBatchDisplay = data.getCosmicHeart().getBatchCountDisplay();
        this.queuedCosmicHeartDisplay = NumberUtils.getDisplayAbsoluteInteger(
                data.getQueuedCosmicHeartsExact());
        this.cosmicHeartBeamDisplay = data.getCosmicHeart().getBeamProgressDisplay();
        this.cosmicHeartSailDisplay = data.getCosmicHeart().getSolarPanelProgressDisplay();
        this.hierarchyLevel = UniverseHierarchy.getUnlockedLevel(totalWrappedValue).name();
        if (selectedSphere != null) {
            this.interactionMode = selectedSphere.getInteractionMode().name();
            if (selectedSphere.isAntimatterStar() && selectedSphere.getAntimatterData() != null) {
                this.antimatterProgress = selectedSphere.getAntimatterData().getCurrentProgress();
            }
        }
    }

    public Component getDisplayName() {
        return Component.translatable("block.dysoncubeproject.dyson_hub");
    }

    public void openGui(Player player) {
        if (player instanceof ServerPlayer serverPlayer
                && (claimLegacyOwner(player) || canUse(player))) {
            DysonSphereProgressSavedData data = DysonSphereProgressSavedData.get(level);
            if (data != null) {
                data.subscribeForClientSync(serverPlayer.getStringUUID(), "*");
                refreshSnapshot(data);
            }
            DysonCubeProject.NETWORK.sendTo(new ClientboundOpenDysonHubPacket(
                    currentStar.serializeToString(),
                    totalPower,
                    totalWrapped,
                    totalWrappedExact,
                    hierarchyLevel,
                    NumberUtils.getDisplayAbsoluteInteger(
                            UniverseHierarchy.effectiveBatchSize(
                                    totalWrappedValue, hierarchyEffectLayers)),
                    NumberUtils.getDisplayAbsoluteInteger(
                            UniverseHierarchy.nextBatchThreshold(totalWrappedValue)),
                    UniverseHierarchy.isBatchSizeCapped(
                            totalWrappedValue, hierarchyEffectLayers),
                    universeAwakened,
                    darkMatterResonance.toCalculationString(),
                    cosmicHeartActive,
                    cosmicHeartProgress,
                    cosmicHeartComplete,
                    cosmicHeartBatchDisplay,
                    queuedCosmicHeartDisplay,
                    cosmicHeartBeamDisplay,
                    cosmicHeartSailDisplay,
                    getTotalPowerDisplay(),
                    getStoredEnergyDisplay(),
                    NumberUtils.getCompactBigNumberStorageCalculation(generatedEnergy),
                     NumberUtils.getCompactBigNumberStorageCalculation(storedEnergy),
                     worldPosition.asLong(), dysonSphereId,
                     String.join(";", data == null ? java.util.List.of() : data.getSphereIds())
            ), serverPlayer);
            if (data != null && serverPlayer.level().getServer() != null) {
                DysonCubeProject.NETWORK.sendTo(new DysonSphereSyncMessage(data.getCachedClientSyncTag(
                        serverPlayer.level().getServer().registryAccess())), serverPlayer);
            }
        }
    }

    // ====== Getters ======
    public StarData getCurrentStar() { return currentStar; }
    public double getTotalPower() { return totalPower; }
    public String getTotalPowerDisplay() {
        return NumberUtils.getCompactBigNumber(generatedEnergy);
    }
    public String getStoredEnergyDisplay() {
        return NumberUtils.getCompactBigNumber(storedEnergy);
    }
    public long getTotalWrapped() { return totalWrapped; }
    public boolean isUniverseAwakened() { return universeAwakened; }
    public AbsoluteInteger getDarkMatterResonanceExact() { return darkMatterResonance.copy(); }
    public boolean isCosmicHeartActive() { return cosmicHeartActive; }
    public double getCosmicHeartProgress() { return cosmicHeartProgress; }
    public String getInteractionMode() { return interactionMode; }
    public double getAntimatterProgress() { return antimatterProgress; }
    public String getEnergySourceId() {
        DysonSphereProgressSavedData data = energyData();
        return data == null ? dysonSphereId : resolveEnergySourceId(data);
    }

    public void setEnergySource(String sourceId) {
        if (level == null || level.isClientSide || sourceId == null) return;
        DysonSphereProgressSavedData data = DysonSphereProgressSavedData.get(level);
        if (data == null || !data.getSpheres().containsKey(sourceId)) return;
        if (!sourceId.equals(dysonSphereId)) {
            dysonSphereId = sourceId;
            setChanged();
            refreshSnapshot(data);
        }
    }

    public void cycleEnergySource() {
        if (level == null || level.isClientSide) return;
        DysonSphereProgressSavedData data = DysonSphereProgressSavedData.get(level);
        if (data == null) return;
        java.util.List<String> sourceIds = data.getSphereIds();
        if (sourceIds.isEmpty()) return;
        String current = resolveEnergySourceId(data);
        int next = (sourceIds.indexOf(current) + 1) % sourceIds.size();
        setEnergySource(sourceIds.get(next));
    }

    // ==================== 能量接口 ====================

    /** 获取寰宇能量 BigNumber */
    public BigNumber getRawEnergy() { return rawEnergy.deepCopy(); }

    public IBigNumberEnergyStorage getBigEnergyStorage() {
        return isActiveHub() ? bigEnergyStorage : null;
    }
    public IFNEnergyStorage getFluxEnergyStorage() {
        return isActiveHub() ? fluxEnergyStorage : null;
    }
    public IEnergyStorage getForgeEnergyStorage() {
        return isActiveHub() ? forgeEnergyStorage : null;
    }

    private BigNumber extractEnergyFromSpheres(BigNumber maximum, boolean simulate) {
        if (maximum == null || maximum.signum() <= 0 || !canExtractStoredEnergy()) {
            return new BigNumber(0);
        }
        DysonSphereProgressSavedData data = energyData();
        if (data == null) return new BigNumber(0);
        String sourceId = resolveEnergySourceId(data);
        BigNumber extractedTotal = data.extractStoredEnergy(sourceId, maximum, simulate);
        if (!simulate && !extractedTotal.isEmpty()) {
            this.storedEnergy = data.getStoredEnergy(sourceId);
            this.rawEnergy = this.storedEnergy.deepCopy();
        }
        return extractedTotal;
    }

    DysonSphereProgressSavedData energyData() {
        return DysonSphereProgressSavedData.get(level);
    }

    private boolean canExtractStoredEnergy() {
        return !isRemoved() && isActiveHub();
    }

    private BigNumber currentStoredEnergy() {
        if (level != null && level.isClientSide) return storedEnergy.deepCopy();
        if (!canExtractStoredEnergy()) return new BigNumber(0);
        DysonSphereProgressSavedData data = energyData();
        return currentEnergyForStorage(data,
                data == null ? dysonSphereId : resolveEnergySourceId(data), storedEnergy);
    }

    private final class HubBigEnergyStorage implements IBigNumberEnergyStorage {
        @Override public BigNumber receiveEnergy(BigNumber maximum, boolean simulate) { return new BigNumber(0); }
        @Override public BigNumber extractEnergy(BigNumber maximum, boolean simulate) {
            return extractEnergyFromSpheres(maximum, simulate);
        }
        @Override public BigNumber getEnergyStored() {
            return currentStoredEnergy();
        }
        @Override public boolean canExtract() { return canExtractStoredEnergy(); }
        @Override public boolean canReceive() { return false; }
    }

    private final class HubFluxEnergyStorage implements IFNEnergyStorage {
        @Override public long receiveEnergyL(long maximum, boolean simulate) { return 0; }
        @Override public long extractEnergyL(long maximum, boolean simulate) {
            return extractEnergyFromSpheres(BigNumber.valueOf(maximum), simulate).getEnergyStoredLong();
        }
        @Override public long getEnergyStoredL() { return currentStoredEnergy().getEnergyStoredLong(); }
        @Override public long getMaxEnergyStoredL() { return Long.MAX_VALUE; }
        @Override public boolean canExtract() { return canExtractStoredEnergy(); }
        @Override public boolean canReceive() { return false; }
    }

    private final class HubForgeEnergyStorage implements IEnergyStorage {
        @Override public int receiveEnergy(int maximum, boolean simulate) { return 0; }
        @Override public int extractEnergy(int maximum, boolean simulate) {
            long extracted = extractEnergyFromSpheres(BigNumber.valueOf(maximum), simulate).getEnergyStoredLong();
            return (int) Math.min(Integer.MAX_VALUE, extracted);
        }
        @Override public int getEnergyStored() {
            return (int) Math.min(Integer.MAX_VALUE, currentStoredEnergy().getEnergyStoredLong());
        }
        @Override public int getMaxEnergyStored() { return Integer.MAX_VALUE; }
        @Override public boolean canExtract() { return canExtractStoredEnergy(); }
        @Override public boolean canReceive() { return false; }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.saveAdditional(tag, provider);
        if (ownerUuid != null) tag.putUUID("ownerUuid", ownerUuid);
        tag.putString("dysonSphereId", dysonSphereId);
        tag.put("energy", storedEnergy.toTag());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.loadAdditional(tag, provider);
        ownerUuid = tag.hasUUID("ownerUuid") ? tag.getUUID("ownerUuid") : null;
        this.dysonSphereId = tag.getString("dysonSphereId");
        if (tag.contains("energy")) {
            storedEnergy = BigNumberNbt.read(tag, "energy", new BigNumber(0));
            if (storedEnergy.isImmutable()) storedEnergy = storedEnergy.deepCopy();
            rawEnergy = storedEnergy.deepCopy();
        }
    }

    public void setOwner(UUID ownerUuid) {
        if (ownerUuid == null || ownerUuid.equals(this.ownerUuid)) return;
        this.ownerUuid = ownerUuid;
        setChanged();
        isActiveHub();
    }

    public boolean canUse(Player player) {
        return player != null && ownerUuid != null
                && FTBTeamsHubAccess.canAccess(player, ownerUuid) && isActiveHub();
    }

    public boolean isActiveHub() {
        if (level == null || level.isClientSide || ownerUuid == null) return false;
        HubOwnershipSavedData ownership = HubOwnershipSavedData.get(level);
        return ownership != null && ownership.claim(HUB_TYPE, ownerUuid, level.dimension(), worldPosition);
    }

    public void releaseOwnership() {
        if (level == null || level.isClientSide || ownerUuid == null) return;
        HubOwnershipSavedData ownership = HubOwnershipSavedData.get(level);
        if (ownership != null) ownership.release(HUB_TYPE, ownerUuid, level.dimension(), worldPosition);
    }

    private boolean claimLegacyOwner(Player player) {
        if (ownerUuid != null || player == null || level == null || level.isClientSide) {
            return false;
        }
        setOwner(player.getUUID());
        return isActiveHub();
    }

    private String resolveEnergySourceId(DysonSphereProgressSavedData data) {
        if (data == null) return "";
        String configured = dysonSphereId;
        if (configured.isEmpty() && ownerUuid != null
                && data.getSpheres().containsKey(ownerUuid.toString())) {
            configured = ownerUuid.toString();
        }
        String resolved = data.resolveSphereId(configured);
        if (!resolved.equals(dysonSphereId)) {
            dysonSphereId = resolved;
            setChanged();
        }
        return resolved;
    }

    static BigNumber currentEnergyForStorage(DysonSphereProgressSavedData data,
                                             String sourceId, BigNumber snapshot) {
        if (data == null) return snapshot == null ? new BigNumber(0) : snapshot.deepCopy();
        return data.getStoredEnergy(sourceId);
    }
}

