package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import com.gugugaga233.dysoncubeprojectaddon.integration.ftbteams.FTBTeamsHubAccess;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.BigNumberNbt;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.OverhaulContent;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.biology.BiologicalLootInventory;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.biology.BiologicalProgressSavedData;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.biology.BiologicalUpgradeMath;
import com.gugugaga233.dysoncubeprojectaddon.network.ClientboundOpenBiologicalHubPacket;
import com.gugugaga233.dysoncubeprojectaddon.util.NumberUtils;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.CosmicMiningHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingExportSettings;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingMath;
import com.gugugaga233.dysoncubeprojectaddon.world.HubOwnershipSavedData;
import java.math.BigInteger;
import java.util.UUID;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.items.IItemHandler;
import sonar.fluxnetworks.api.energy.BigNumber;
import sonar.fluxnetworks.api.energy.IBigNumberEnergyStorage;
import sonar.fluxnetworks.api.energy.IFNEnergyStorage;

/** Shared ownership, energy, upgrade and output state for the biological hubs. */
public abstract class BiologicalHubBlockEntity extends BlockEntity {
    private static final String AE2_NODE_TAG = "ae2GridNode";
    private final String ownershipType;
    private final BiologicalLootInventory output = new BiologicalLootInventory();
    private final OreProcessingExportSettings ae2ExportSettings = new OreProcessingExportSettings();
    private CompoundTag ae2NodeData = new CompoundTag();
    private AE2GridNodeBridge ae2GridBridge;
    private final IItemHandler outputHandler = new OutputHandler();
    private final IBigNumberEnergyStorage bigEnergyStorage = new BigEnergyStorage();
    private final IFNEnergyStorage fluxEnergyStorage = new FluxEnergyStorage();
    private final IEnergyStorage forgeEnergyStorage = new ForgeEnergyStorage();
    private UUID ownerUuid;
    private boolean ownershipReleased;
    private BigNumber energy = new BigNumber(0);
    private BigInteger parallelUpgradeLevel = BigInteger.ZERO;
    private BigInteger outputUpgradeLevel = BigInteger.ZERO;
    private BigInteger energyUpgradeLevel = BigInteger.ZERO;
    private long cycle;
    private boolean running = true;
    private boolean ascensionEnabled;
    private boolean legacyProgressImported;
    private UUID machineIdentity = UUID.randomUUID();
    private BlockPos jointController;

    protected BiologicalHubBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state,
                                       String ownershipType) {
        super(type, pos, state);
        this.ownershipType = ownershipType;
    }

    public AE2GridNodeBridge getAE2GridBridge() {
        return ae2GridBridge;
    }

    public void setAE2GridBridge(AE2GridNodeBridge bridge) {
        if (bridge == null || ae2GridBridge != null) return;
        ae2GridBridge = bridge;
        bridge.load(ae2NodeData.copy());
        if (level != null && !level.isClientSide) bridge.onLoad();
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (ae2GridBridge != null) ae2GridBridge.onLoad();
        else AE2GridBridgeLifecycle.initialize(this);
    }

    @Override
    public void onChunkUnloaded() {
        if (ae2GridBridge != null) ae2GridBridge.onChunkUnloaded();
        super.onChunkUnloaded();
    }

    @Override
    public void setRemoved() {
        if (ae2GridBridge != null) ae2GridBridge.setRemoved();
        super.setRemoved();
    }

    @Override
    public void clearRemoved() {
        super.clearRemoved();
        if (ae2GridBridge != null) ae2GridBridge.clearRemoved();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.saveAdditional(tag, provider);
        CompoundTag savedNode = ae2GridBridge == null ? ae2NodeData.copy() : ae2GridBridge.save();
        if (!savedNode.isEmpty()) tag.put(AE2_NODE_TAG, savedNode);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.loadAdditional(tag, provider);
        ae2NodeData = tag.contains(AE2_NODE_TAG, Tag.TAG_COMPOUND)
                ? tag.getCompound(AE2_NODE_TAG).copy() : new CompoundTag();
        if (ae2GridBridge != null) ae2GridBridge.load(ae2NodeData.copy());
    }

    public abstract void tick();

    protected void advanceCycle() {
        cycle++;
    }

    protected boolean consumeEnergy(BigNumber amount) {
        if (amount == null || amount.signum() <= 0) return true;
        if (getAvailableEnergy().compareTo(amount) < 0) return false;
        BigNumber remaining = amount.deepCopy();
        BigNumber local = energy.quote(remaining.deepCopy());
        remaining.subtract(local.deepCopy());
        BiologicalJointControllerBlockEntity controller = jointController();
        if (!remaining.isEmpty() && controller != null) {
            if (!controller.consumeEnergy(remaining)) return false;
            remaining = new BigNumber(0);
        }
        if (!remaining.isEmpty() && jointController == null) {
            CosmicMiningHubBlockEntity source = adjacentMiningHub();
            if (source == null || !source.consumeOreProcessingEnergy(remaining)) return false;
        }
        if (!local.isEmpty()) energy.extract(local.deepCopy());
        setChanged();
        return true;
    }

    public BigNumber getAvailableEnergy() {
        BigNumber result = energy.deepCopy();
        BiologicalJointControllerBlockEntity controller = jointController();
        if (controller != null) {
            result.add(controller.getAvailableEnergy());
            return result;
        }
        if (jointController != null) return result;
        CosmicMiningHubBlockEntity source = adjacentMiningHub();
        if (source != null) result.add(source.getAvailableOreProcessingEnergy());
        return result;
    }

    protected CosmicMiningHubBlockEntity adjacentMiningHub() {
        if (level == null) return null;
        return MiningHubSelection.firstAdjacent(worldPosition, level::hasChunkAt,
                pos -> level.getBlockEntity(pos) instanceof CosmicMiningHubBlockEntity hub ? hub : null,
                source -> sameOwnerOrTeam(ownerUuid, source.ownerUuid(),
                        () -> sameTeam(ownerUuid, source.ownerUuid())) && source.isActiveHub());
    }

    protected void saveBase(CompoundTag tag, HolderLookup.Provider provider) {
        tag.putUUID("biologicalMachineIdentity", machineIdentity);
        if (jointController != null) tag.putLong("biologicalJointController", jointController.asLong());
        if (ownerUuid != null) tag.putUUID("ownerUuid", ownerUuid);
        tag.put("energy", energy.toTag());
        tag.putString("parallelUpgradeLevelBig", parallelUpgradeLevel.toString());
        tag.putString("outputUpgradeLevelBig", outputUpgradeLevel.toString());
        tag.putString("energyUpgradeLevelBig", energyUpgradeLevel.toString());
        tag.putLong("cycle", cycle);
        tag.putBoolean("running", running);
        tag.putBoolean("biologicalAscensionEnabled", ascensionEnabled);
        tag.put("output", output.save(provider));
        tag.put("ae2ExportSettings", ae2ExportSettings.save());
    }

    protected void loadBase(CompoundTag tag, HolderLookup.Provider provider) {
        machineIdentity = tag.hasUUID("biologicalMachineIdentity")
                ? tag.getUUID("biologicalMachineIdentity") : UUID.randomUUID();
        jointController = tag.contains("biologicalJointController", Tag.TAG_LONG)
                ? BlockPos.of(tag.getLong("biologicalJointController")) : null;
        ownerUuid = tag.hasUUID("ownerUuid") ? tag.getUUID("ownerUuid") : null;
        legacyProgressImported = false;
        energy = BigNumberNbt.read(tag, "energy", new BigNumber(0));
        parallelUpgradeLevel = readBigInteger(tag, "parallelUpgradeLevelBig");
        outputUpgradeLevel = readBigInteger(tag, "outputUpgradeLevelBig");
        energyUpgradeLevel = readBigInteger(tag, "energyUpgradeLevelBig");
        cycle = tag.contains("cycle", Tag.TAG_LONG) ? tag.getLong("cycle") : 0L;
        running = !tag.contains("running", Tag.TAG_BYTE) || tag.getBoolean("running");
        ascensionEnabled = tag.getBoolean("biologicalAscensionEnabled");
        if (tag.contains("output", Tag.TAG_COMPOUND)) output.load(provider, tag.getCompound("output"));
        if (tag.contains("ae2ExportSettings", Tag.TAG_COMPOUND)) {
            try {
                ae2ExportSettings.load(tag.getCompound("ae2ExportSettings"));
            } catch (RuntimeException ignored) {
                ae2ExportSettings.clear();
            }
        }
    }

    private static BigInteger readBigInteger(CompoundTag tag, String key) {
        try {
            return tag.contains(key, Tag.TAG_STRING)
                    ? new BigInteger(tag.getString(key)).max(BigInteger.ZERO) : BigInteger.ZERO;
        } catch (RuntimeException ignored) {
            return BigInteger.ZERO;
        }
    }

    public void setOwner(UUID owner) {
        if (owner == null || isRemoved() || ownershipReleased) return;
        if (owner.equals(ownerUuid)) {
            ownershipReleased = false;
            return;
        }
        ownerUuid = owner;
        ownershipReleased = false;
        setChanged();
        isActiveHub();
    }

    public UUID ownerUuid() {
        return ownerUuid;
    }

    public UUID machineIdentity() { return machineIdentity; }

    public BlockPos jointControllerPosition() { return jointController; }

    public boolean isAvailableForJointBinding(BlockPos controller) {
        return jointController == null || controller != null && controller.equals(jointController);
    }

    public void bindJointController(BlockPos pos) {
        jointController = pos == null ? null : pos.immutable();
        setChanged();
    }

    public boolean canCoordinateWith(BiologicalHubBlockEntity other) {
        return other != null && level != null && level == other.level
                && !isRemoved() && !other.isRemoved()
                && sameOwnerOrTeam(ownerUuid, other.ownerUuid,
                        () -> sameTeam(ownerUuid, other.ownerUuid));
    }

    public BiologicalJointControllerBlockEntity jointController() {
        if (jointController == null || level == null || !level.hasChunkAt(jointController)) return null;
        return level.getBlockEntity(jointController) instanceof BiologicalJointControllerBlockEntity controller
                && controller.operates(this) ? controller : null;
    }

    public boolean canOperate() {
        return isActiveHub() && (jointController == null || jointController() != null);
    }

    public CompoundTag portableData(HolderLookup.Provider provider) {
        CompoundTag tag = saveWithFullMetadata(provider);
        tag.remove("biologicalJointController");
        if (!(this instanceof BiologicalJointControllerBlockEntity)) {
            tag.remove("jointAssembled");
            tag.remove("jointCaptureIdentity");
            tag.remove("jointProcessorIdentity");
        }
        tag.remove(AE2_NODE_TAG);
        return tag;
    }

    protected ClientboundOpenBiologicalHubPacket withMetrics(ClientboundOpenBiologicalHubPacket packet,
                                                             int intervalTicks) {
        boolean ascension = ascensionEnabled();
        packet.parallelLevel = parallelUpgradeLevel().toString();
        packet.outputLevel = outputUpgradeLevel().toString();
        packet.energyLevel = energyUpgradeLevel().toString();
        packet.parallelCapacity = NumberUtils.getCompactBigNumber(
                BiologicalUpgradeMath.parallel(parallelUpgradeLevel(), ascension));
        packet.outputMultiplier = NumberUtils.getCompactBigNumber(
                BiologicalUpgradeMath.output(outputUpgradeLevel(), ascension));
        packet.energyPerInput = NumberUtils.getCompactBigNumber(
                BiologicalUpgradeMath.energy(BigNumber.valueOf(1), energyUpgradeLevel(), ascension));
        packet.energyPerFullBatch = NumberUtils.getCompactBigNumber(BiologicalUpgradeMath.energy(
                BiologicalUpgradeMath.parallel(parallelUpgradeLevel(), ascension), energyUpgradeLevel(), ascension));
        packet.upgradeCost = NumberUtils.getCompactBigNumber(nextUpgradeCost());
        packet.upgradeAffordable = canOperate() && getAvailableEnergy().compareTo(nextUpgradeCost()) >= 0;
        packet.intervalTicks = intervalTicks;
        packet.jointBound = jointController != null;
        return packet;
    }

    protected ServerPlayer ownerPlayer() {
        if (level == null || level.getServer() == null || ownerUuid == null) return null;
        return level.getServer().getPlayerList().getPlayer(ownerUuid);
    }

    public boolean canUse(Player player) {
        return player != null && level != null && !level.isClientSide
                && canUse(player.getUUID(), () -> FTBTeamsHubAccess.canAccess(player, ownerUuid));
    }

    boolean canUse(UUID playerUuid, BooleanSupplier teamAccess) {
        return !ownershipReleased && !isRemoved() && ownerUuid != null && playerUuid != null
                && (ownerUuid.equals(playerUuid) || teamAccess.getAsBoolean());
    }

    public boolean isActiveHub() {
        if (ownershipReleased || isRemoved() || level == null || level.isClientSide || ownerUuid == null) return false;
        HubOwnershipSavedData ownership = HubOwnershipSavedData.get(level);
        if (ownership == null) return false;
        if (ownership.claim(ownershipType, ownerUuid, level.dimension(), worldPosition)) return true;
        boolean released = ownership.releaseIfKnownMissing(ownershipType, ownerUuid, active -> {
            if (level.getServer() == null) return false;
            var activeLevel = level.getServer().getLevel(active.dimension());
            if (activeLevel == null || !activeLevel.hasChunk(active.pos().getX() >> 4,
                    active.pos().getZ() >> 4)) return false;
            if (!activeLevel.getBlockState(active.pos()).is(getBlockState().getBlock())) return true;
            return activeLevel.getBlockEntity(active.pos()) instanceof BiologicalHubBlockEntity activeHub
                    && !activeHub.isRemoved() && activeHub.ownerUuid() != null
                    && (!ownershipType.equals(activeHub.ownershipType)
                    || !ownerUuid.equals(activeHub.ownerUuid()));
        });
        return released && ownership.claim(ownershipType, ownerUuid, level.dimension(), worldPosition);
    }

    public void releaseOwnership() {
        ownershipReleased = true;
        if (level == null || level.isClientSide || ownerUuid == null) return;
        HubOwnershipSavedData ownership = HubOwnershipSavedData.get(level);
        if (ownership != null) ownership.release(ownershipType, ownerUuid, level.dimension(), worldPosition);
    }

    public BiologicalLootInventory getOutputInventory() {
        return output;
    }

    public void takeOutput(ServerPlayer player) {
        if (!canUse(player) || !isActiveHub() || player.level() != level
                || player.blockPosition().distSqr(worldPosition) > 64.0) return;
        transferOutputTo(player);
    }

    void takeOutputFromController(ServerPlayer player, BiologicalJointControllerBlockEntity controller) {
        if (controller == null || !controller.canUse(player) || !canUse(player) || !isActiveHub()
                || !controller.canCoordinateWith(this) || player.level() != level
                || player.blockPosition().distSqr(controller.getBlockPos()) > 64.0
                || controller.capture() != this && controller.processor() != this) return;
        transferOutputTo(player);
    }

    private void transferOutputTo(ServerPlayer player) {
        try {
            output.transferFirstInsertable(player.getInventory()::add);
        } finally {
            setChanged();
        }
    }

    protected boolean canShareInventoryWith(BiologicalHubBlockEntity other) {
        return other != null && level != null && level == other.level
                && worldPosition.distManhattan(other.worldPosition) == 1
                && level.hasChunkAt(other.worldPosition)
                && level.getBlockEntity(worldPosition) == this
                && level.getBlockEntity(other.worldPosition) == other
                && isActiveHub() && other.isActiveHub()
                && sameOwnerOrTeam(ownerUuid, other.ownerUuid,
                        () -> sameTeam(ownerUuid, other.ownerUuid));
    }

    static boolean sameOwnerOrTeam(UUID first, UUID second, BooleanSupplier teamAccess) {
        return first != null && second != null
                && (first.equals(second) || teamAccess.getAsBoolean());
    }

    protected static boolean sameTeam(UUID first, UUID second) {
        try {
            Class<?> apiType = Class.forName("dev.ftb.mods.ftbteams.api.FTBTeamsAPI");
            Class<?> apiInterface = Class.forName("dev.ftb.mods.ftbteams.api.FTBTeamsAPI$API");
            Class<?> managerType = Class.forName("dev.ftb.mods.ftbteams.api.TeamManager");
            Class<?> teamType = Class.forName("dev.ftb.mods.ftbteams.api.Team");
            Class<?> rankType = Class.forName("dev.ftb.mods.ftbteams.api.TeamRank");
            Object api = apiType.getMethod("api").invoke(null);
            if (api == null || !(boolean) apiInterface.getMethod("isManagerLoaded").invoke(api)) return false;
            Object manager = apiInterface.getMethod("getManager").invoke(api);
            Optional<?> firstTeam = (Optional<?>) managerType
                    .getMethod("getTeamForPlayerID", UUID.class).invoke(manager, first);
            Optional<?> secondTeam = (Optional<?>) managerType
                    .getMethod("getTeamForPlayerID", UUID.class).invoke(manager, second);
            if (firstTeam.isEmpty() || secondTeam.isEmpty()) return false;
            Object team = firstTeam.get();
            if (!teamType.getMethod("getId").invoke(team)
                    .equals(teamType.getMethod("getId").invoke(secondTeam.get()))) return false;
            Object firstRank = teamType.getMethod("getRankForPlayer", UUID.class).invoke(team, first);
            Object secondRank = teamType.getMethod("getRankForPlayer", UUID.class).invoke(team, second);
            return rankType.isInstance(firstRank) && rankType.isInstance(secondRank)
                    && (boolean) rankType.getMethod("isMemberOrBetter").invoke(firstRank)
                    && (boolean) rankType.getMethod("isMemberOrBetter").invoke(secondRank);
        } catch (LinkageError | ReflectiveOperationException | RuntimeException exception) {
            return false;
        }
    }

    public IItemHandler getOutputHandler() {
        return isActiveHub() ? outputHandler : null;
    }

    public OreProcessingExportSettings getAE2ExportSettings() {
        return ae2ExportSettings;
    }

    public BigInteger parallelUpgradeLevel() { return parallelUpgradeLevel; }
    public BigInteger outputUpgradeLevel() { return outputUpgradeLevel; }
    public BigInteger energyUpgradeLevel() { return energyUpgradeLevel; }
    public long cycle() { return cycle; }
    public boolean isRunning() { return running; }
    public boolean ascensionUnlocked() {
        if (level == null || level.isClientSide || ownerUuid == null) return false;
        BiologicalProgressSavedData progress = BiologicalProgressSavedData.get(level);
        return progress != null && progress.isUnlocked(ownerUuid);
    }
    public boolean ascensionEnabled() { return ascensionEnabled && ascensionUnlocked(); }

    public void toggleRunning() {
        running = !running;
        setChanged();
    }

    public void setAscensionEnabled(boolean enabled) {
        ascensionEnabled = enabled && ascensionUnlocked();
        setChanged();
    }

    public void setUpgradeLevels(BigInteger parallel, BigInteger output, BigInteger energy) {
        parallelUpgradeLevel = nonNegative(parallel);
        outputUpgradeLevel = nonNegative(output);
        energyUpgradeLevel = nonNegative(energy);
        setChanged();
    }

    public BigNumber nextUpgradeCost() {
        return OreProcessingMath.replacementQiPointCost(
                parallelUpgradeLevel.add(outputUpgradeLevel).add(energyUpgradeLevel));
    }

    public boolean purchaseUpgrade(String upgrade) {
        if (!"parallel".equals(upgrade) && !"output".equals(upgrade) && !"energy".equals(upgrade)) return false;
        if (!canOperate() || !consumeEnergy(nextUpgradeCost())) return false;
        switch (upgrade) {
            case "parallel" -> parallelUpgradeLevel = parallelUpgradeLevel.add(BigInteger.ONE);
            case "output" -> outputUpgradeLevel = outputUpgradeLevel.add(BigInteger.ONE);
            case "energy" -> energyUpgradeLevel = energyUpgradeLevel.add(BigInteger.ONE);
            default -> throw new IllegalArgumentException(upgrade);
        }
        setChanged();
        return true;
    }

    protected void importLegacyProgress(BigNumber captured, BigNumber processed) {
        if (legacyProgressImported || ownerUuid == null || level == null || level.isClientSide) return;
        BiologicalProgressSavedData progress = BiologicalProgressSavedData.get(level);
        if (progress != null) {
            progress.mergeLegacyProgress(ownerUuid, captured, processed);
            legacyProgressImported = true;
        }
    }

    protected void recordCapture(BigNumber amount) {
        BiologicalProgressSavedData progress = BiologicalProgressSavedData.get(level);
        if (progress != null) progress.recordCapture(ownerUuid, amount);
    }

    protected void recordProcessing(BigNumber amount) {
        BiologicalProgressSavedData progress = BiologicalProgressSavedData.get(level);
        if (progress != null) progress.recordProcessing(ownerUuid, amount);
    }

    private static BigInteger nonNegative(BigInteger value) {
        return value == null ? BigInteger.ZERO : value.max(BigInteger.ZERO);
    }

    private final class OutputHandler implements IItemHandler {
        @Override public int getSlots() { return output.getSlots(); }
        @Override public net.minecraft.world.item.ItemStack getStackInSlot(int slot) {
            return isActiveHub() ? output.getStackInSlot(slot) : ItemStack.EMPTY;
        }
        @Override public net.minecraft.world.item.ItemStack insertItem(int slot,
                                                                         net.minecraft.world.item.ItemStack stack,
                                                                         boolean simulate) { return stack; }
        @Override public net.minecraft.world.item.ItemStack extractItem(int slot, int amount, boolean simulate) {
            if (!isActiveHub()) return ItemStack.EMPTY;
            net.minecraft.world.item.ItemStack stack = output.extract(slot, amount, simulate);
            if (!simulate && !stack.isEmpty()) setChanged();
            return stack;
        }
        @Override public int getSlotLimit(int slot) { return Integer.MAX_VALUE; }
        @Override public boolean isItemValid(int slot, net.minecraft.world.item.ItemStack stack) { return false; }
    }

    private final class BigEnergyStorage implements IBigNumberEnergyStorage {
        @Override public BigNumber receiveEnergy(BigNumber maximum, boolean simulate) {
            if (maximum == null || maximum.signum() <= 0) return new BigNumber(0);
            if (!simulate) { energy.add(maximum.deepCopy()); setChanged(); }
            return maximum.deepCopy();
        }
        @Override public BigNumber extractEnergy(BigNumber maximum, boolean simulate) { return new BigNumber(0); }
        @Override public BigNumber getEnergyStored() { return energy.deepCopy(); }
        @Override public boolean canExtract() { return false; }
        @Override public boolean canReceive() { return true; }
    }

    private final class FluxEnergyStorage implements IFNEnergyStorage {
        @Override public long receiveEnergyL(long maximum, boolean simulate) {
            if (maximum <= 0) return 0;
            if (!simulate) { energy.addEnergy(maximum); setChanged(); }
            return maximum;
        }
        @Override public long extractEnergyL(long maximum, boolean simulate) { return 0; }
        @Override public long getEnergyStoredL() { return energy.getEnergyStoredLong(); }
        @Override public long getMaxEnergyStoredL() { return Long.MAX_VALUE; }
        @Override public boolean canExtract() { return false; }
        @Override public boolean canReceive() { return true; }
    }

    private final class ForgeEnergyStorage implements IEnergyStorage {
        @Override public int receiveEnergy(int maximum, boolean simulate) {
            if (maximum <= 0) return 0;
            if (!simulate) { energy.addEnergy(maximum); setChanged(); }
            return maximum;
        }
        @Override public int extractEnergy(int maximum, boolean simulate) { return 0; }
        @Override public int getEnergyStored() { return (int) Math.min(Integer.MAX_VALUE, energy.getEnergyStoredLong()); }
        @Override public int getMaxEnergyStored() { return Integer.MAX_VALUE; }
        @Override public boolean canExtract() { return false; }
        @Override public boolean canReceive() { return true; }
    }

    public IBigNumberEnergyStorage getBigEnergyStorage() { return bigEnergyStorage; }
    public IFNEnergyStorage getFluxEnergyStorage() { return fluxEnergyStorage; }
    public IEnergyStorage getForgeEnergyStorage() { return forgeEnergyStorage; }
}
