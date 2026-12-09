package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import com.gugugaga233.dysoncubeprojectaddon.DysonCubeProject;
import com.gugugaga233.dysoncubeprojectaddon.DCPConfig;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2lt.LightningCapability;
import com.gugugaga233.dysoncubeprojectaddon.integration.botania.BotaniaManaBridge;
import com.gugugaga233.dysoncubeprojectaddon.integration.ftbteams.FTBTeamsHubAccess;
import com.gugugaga233.dysoncubeprojectaddon.network.ClientboundOpenCosmicMiningHubPacket;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.FluxMath8;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.OverhaulContent;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.AbsoluteMiningInventory;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.AE2StorageCellTarget;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingExportSettings;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.LaserPowerSystem;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.MiningTargetData;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.MiningStarTier;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetaryResource;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.MiningOreMode;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetaryLightning;
import com.gugugaga233.dysoncubeprojectaddon.util.NumberUtils;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonSphereProgressSavedData;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonSphereStructure;
import com.gugugaga233.dysoncubeprojectaddon.world.HubOwnershipSavedData;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingEnergy;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Random;
import java.util.UUID;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.energy.IEnergyStorage;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemStackHandler;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.BigNumber;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.AbsoluteInteger;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.IBigNumberEnergyStorage;
import sonar.fluxnetworks.api.energy.IFNEnergyStorage;

public class CosmicMiningHubBlockEntity extends MiningGridBlockEntity {
    private static final int OUTPUT_INTERVAL = 20;
    private static final String HUB_TYPE = "cosmic_mining_hub";
    private static Consumer<CosmicMiningHubBlockEntity> ae2Output = hub -> { };
    private static Function<CosmicMiningHubBlockEntity, List<AE2StorageCellTarget>> ae2Options = hub -> List.of();
    private static BiFunction<CosmicMiningHubBlockEntity, AE2StorageCellTarget, AE2StorageCellTarget> ae2Bind =
            (hub, target) -> null;

    private UUID ownerUuid;
    private String dysonSphereId = "";
    private final LaserPowerSystem laserPower = new LaserPowerSystem();
    private final AbsoluteMiningInventory inventory = new AbsoluteMiningInventory();
    private final PlanetaryLightning lightning = new PlanetaryLightning(this::setChanged);
    private final OreProcessingExportSettings ae2ExportSettings = new OreProcessingExportSettings();
    private final IItemHandler outputItems = new OutputItemHandler();
    private final IFluidHandler outputFluids = new OutputFluidHandler();
    private BigNumber energy = new BigNumber(0);
    private final IBigNumberEnergyStorage bigEnergyStorage = new MiningBigEnergyStorage();
    private final IFNEnergyStorage fluxEnergyStorage = new MiningFluxEnergyStorage();
    private final IEnergyStorage forgeEnergyStorage = new MiningForgeEnergyStorage();
    private boolean running = true;
    private MiningOreMode oreMode = MiningOreMode.NORMAL;
    private long targetIndex;
    private long cycle;
    private String status = "running";
    private MiningTargetData previewTarget;
    private MiningStarTier selectedStarTier = MiningStarTier.SINGLE_PLANET;
    private BigDecimal customStarEndEarthMass;
    private boolean cleanedLegacyTargets;
    private BigNumber storedMana = new BigNumber(0);

    public CosmicMiningHubBlockEntity(BlockPos pos, BlockState state) {
        this(OverhaulContent.getCosmicMiningHubBEType(), pos, state);
    }

    CosmicMiningHubBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public void tick() {
        if (level == null || level.isClientSide) return;
        if (ownerUuid != null && !isActiveHub()) return;
        cycle++;
        if (cycle % 5 == 0) {
            ae2Output.accept(this);
            pushOutputs();
            if (hasLightning()) LightningCapability.push(this);
            pushBotaniaMana();
        }
        MiningTargetData target = getTarget(false);
        if (target == null) {
            status = "no_target";
            return;
        }
        if (!running) {
            status = "stopped";
            return;
        }
        if (target.depleted()) {
            stopForDepletedTarget();
            return;
        }
        if (!PlanetaryResource.hasResources(target.planetType(), level.getServer(), oreMode)) {
            status = "no_resources";
            return;
        }
        if (!consumeLaserEnergy(target.starTier().energyCost())) {
            status = "no_energy";
            return;
        }
        if (cycle % OUTPUT_INTERVAL == 0) {
            status = "running";
            produce(target);
        } else if (!status.equals("output_full")) {
            status = "running";
        }
        setChanged();
    }

    private boolean consumeLaserEnergy(BigNumber amount) {
        return amount == null || amount.signum() <= 0 || consumeOreProcessingEnergy(amount);
    }

    public boolean consumeOreProcessingEnergy(BigNumber amount) {
        return drawOreProcessingEnergy(amount, false).compareTo(amount) == 0;
    }

    public BigNumber quoteOreProcessingEnergy(BigNumber amount) {
        return drawOreProcessingEnergy(amount, true);
    }

    public BigNumber getAvailableOreProcessingEnergy() {
        BigNumber available = energy.deepCopy().add(getExternalPortEnergy());
        DysonSphereStructure sphere = processingSphere(DysonSphereProgressSavedData.get(level));
        return sphere == null ? available : available.add(sphere.getStoredEnergy());
    }

    private BigNumber drawOreProcessingEnergy(BigNumber amount, boolean simulate) {
        if (level == null || amount.signum() <= 0) return new BigNumber(0);
        java.util.List<OreProcessingEnergy.Source> sources = new java.util.ArrayList<>();
        DysonSphereProgressSavedData data = DysonSphereProgressSavedData.get(level);
        DysonSphereStructure sphere = processingSphere(data);
        if (sphere != null) {
            sources.add(new OreProcessingEnergy.Source(sphere.getStoredEnergy(), debit -> {
                sphere.extractEnergy(debit, false);
                data.setDirty();
            }));
        }
        sources.add(new OreProcessingEnergy.Source(energy, debit -> {
            energy = energy.deepCopy().subtract(debit);
            setChanged();
        }));
        for (Direction direction : Direction.values()) {
            BlockPos adjacent = worldPosition.relative(direction);
            if (level.hasChunkAt(adjacent)
                    && level.getBlockEntity(adjacent) instanceof LaserEnergyInputPortBlockEntity port) {
                sources.add(new OreProcessingEnergy.Source(port.getStoredEnergy(), port::debitOreProcessingEnergy));
            }
        }
        return OreProcessingEnergy.transfer(amount, sources, simulate);
    }

    private DysonSphereStructure processingSphere(DysonSphereProgressSavedData data) {
        return data == null ? null : data.getSpheres().get(energySourceId(data));
    }

    private String energySourceId(DysonSphereProgressSavedData data) {
        if (data == null || ownerUuid == null) return "";
        return resolveEnergySourceId(dysonSphereId, ownerUuid, data.getSubscribedFor(ownerUuid.toString()),
                data.getSpheres().keySet(), FTBTeamsHubAccess::canAccess);
    }

    static String resolveEnergySourceId(String configured, UUID owner, String subscription,
                                        Set<String> available, BiPredicate<UUID, UUID> teamAccess) {
        if (owner == null) return "";
        if (!configured.isEmpty()) {
            return available.contains(configured) && canUseSphere(configured, owner, teamAccess) ? configured : "";
        }
        if (subscription != null && available.contains(subscription) && canUseSphere(subscription, owner, teamAccess)) {
            return subscription;
        }
        String ownSphere = owner.toString();
        return available.contains(ownSphere) ? ownSphere : "";
    }

    private static boolean canUseSphere(String sourceId, UUID owner, BiPredicate<UUID, UUID> teamAccess) {
        if (owner == null) return false;
        try {
            UUID sourceOwner = UUID.fromString(sourceId);
            return owner.equals(sourceOwner) || teamAccess.test(owner, sourceOwner);
        } catch (IllegalArgumentException invalidId) {
            return false;
        }
    }

    private List<String> energySources(DysonSphereProgressSavedData data) {
        if (data == null || ownerUuid == null) return List.of();
        return data.getSpheres().keySet().stream()
                .filter(id -> canUseSphere(id, ownerUuid, FTBTeamsHubAccess::canAccess))
                .sorted().toList();
    }

    public void cycleEnergySource() {
        DysonSphereProgressSavedData data = DysonSphereProgressSavedData.get(level);
        List<String> choices = energySources(data);
        if (choices.isEmpty()) return;
        dysonSphereId = choices.get((choices.indexOf(energySourceId(data)) + 1) % choices.size());
        setChanged();
    }

    public void setEnergySource(String sourceId) {
        if (!energySources(DysonSphereProgressSavedData.get(level)).contains(sourceId)) return;
        dysonSphereId = sourceId;
        setChanged();
    }

    public BigInteger getProcessingQiPoints() {
        DysonSphereStructure sphere = processingSphere(DysonSphereProgressSavedData.get(level));
        return sphere == null ? BigInteger.ZERO : FluxMath8.toBigInteger(sphere.getPrimordialQiCountExact());
    }

    public UUID ownerUuid() {
        return ownerUuid;
    }

    public boolean isActiveHub() {
        if (!(level instanceof ServerLevel) || ownerUuid == null) return false;
        HubOwnershipSavedData data = HubOwnershipSavedData.get(level);
        return data != null && data.claim(HUB_TYPE, ownerUuid, level.dimension(), worldPosition);
    }

    public boolean canUse(Player player) {
        return FTBTeamsHubAccess.canAccess(player.getUUID(), ownerUuid) && isActiveHub();
    }

    public void setOwner(Player player) {
        if (ownerUuid == null && level instanceof ServerLevel) {
            ownerUuid = player.getUUID();
            setChanged();
            isActiveHub();
        }
    }

    public void releaseOwnership() {
        HubOwnershipSavedData data = HubOwnershipSavedData.get(level);
        if (data != null) data.release(HUB_TYPE, ownerUuid, level.dimension(), worldPosition);
    }


    private BigNumber getExternalPortEnergy() {
        BigNumber total = new BigNumber(0);
        if (level == null) return total;
        for (Direction direction : Direction.values()) {
            if (level.getBlockEntity(worldPosition.relative(direction))
                    instanceof LaserEnergyInputPortBlockEntity port) {
                total.addEnergy(port.getStoredEnergy());
            }
        }
        return total;
    }

    private int getConnectedPortCount() {
        if (level == null) return 0;
        int count = 0;
        for (Direction direction : Direction.values()) {
            if (level.getBlockEntity(worldPosition.relative(direction))
                    instanceof LaserEnergyInputPortBlockEntity) count++;
        }
        return count;
    }

    private void produce(MiningTargetData target) {
        Random random = target.planetType() == com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetType.ROGUE
                ? new Random(target.seed())
                : new Random(target.seed() ^ cycle ^ worldPosition.asLong());
        PlanetaryResource.Output output = PlanetaryResource.roll(target.planetType(), random, level.getServer(), oreMode);
        if (output.item().isEmpty() && !output.isFluid()) return;
        PlanetaryResource.MassKind massKind = output.massKind();
        BigNumber remainingMass = target.remainingMass();
        BigNumber effectiveOutput = floorBigNumber(laserPower.effectiveOutput());
        if (effectiveOutput.signum() <= 0) return;

        BigNumber consumedMass = effectiveOutput.multiplySmallInteger(massKind.milliKgPerUnit());
        boolean depletesTarget = consumedMass.compareTo(remainingMass) >= 0;
        if (output.isFluid()) {
            inventory.addFluid(output.fluid(), effectiveOutput);
        } else {
            inventory.addItem(output.item(), effectiveOutput);
        }
        if (LightningCapability.available()) {
            lightning.produce(target.planetType(), effectiveOutput, lightningPerResource());
        }
        if (BotaniaManaBridge.available() && botaniaManaEnabled()
                && DCPConfig.BOTANIA_MANA_PLANETS.get().contains(target.planetType().id())) {
            int yield = DCPConfig.BOTANIA_MANA_PER_RESOURCE.get();
            if (yield > 0) storedMana.add(effectiveOutput.deepCopy().multiplySmallInteger(yield));
        }
        markOutputInventoryChanged();

        DysonSphereProgressSavedData data = DysonSphereProgressSavedData.get(level);
        if (data == null) return;
        if (depletesTarget) {
            target.discardRemainingMassExact();
        } else {
            target.consumeMass(consumedMass);
        }
        target = data.persistMiningTarget(targetKey(), target);
        previewTarget = target;
        data.setDirty();
        if (target.depleted()) stopForDepletedTarget();
    }

    private void stopForDepletedTarget() {
        boolean changed = running || !status.equals("depleted");
        running = false;
        status = "depleted";
        if (changed) setChanged();
    }

    private static boolean botaniaManaEnabled() {
        return DCPConfig.SPEC.isLoaded() && DCPConfig.BOTANIA_MANA_ENABLED.get();
    }

    public BigNumber getStoredMana() {
        return storedMana.deepCopy();
    }

    private void pushBotaniaMana() {
        if (storedMana.signum() <= 0 || !botaniaManaEnabled() || !BotaniaManaBridge.available()) return;
        int limit = DCPConfig.BOTANIA_MANA_OUTPUT_PER_CYCLE.get();
        if (limit <= 0) return;
        limit -= pushManaAt(worldPosition, limit);
        for (var face : Direction.values()) {
            if (limit <= 0 || storedMana.signum() <= 0) break;
            BlockPos adjacent = worldPosition.relative(face);
            if (level.hasChunkAt(adjacent)
                    && level.getBlockEntity(adjacent) instanceof ManaOutputPortBlockEntity port && port.findHub() == this) {
                limit -= pushManaAt(adjacent, limit);
            }
        }
    }

    private int pushManaAt(BlockPos origin, int limit) {
        long offer = storedMana.quoteChunk(limit);
        if (offer <= 0 || storedMana.deepCopy().subtract(BigNumber.valueOf(1)).compareTo(storedMana) >= 0) return 0;
        var moved = BotaniaManaBridge.pushToAdjacentPools(level, origin, BigNumber.valueOf(offer));
        if (moved.signum() <= 0) return 0;
        storedMana.subtract(moved);
        setChanged();
        return (int) moved.quoteChunk(offer);
    }

    static BigNumber floorBigNumber(BigNumber value) {
        if (value == null || value.signum() <= 0) return new BigNumber(0);
        BigInteger exponent = value.toBigIntegerExponent();
        int coefficientScale = value.getCoefficient().scale();
        if (exponent.compareTo(BigInteger.valueOf(coefficientScale)) >= 0) {
            return value.deepCopy();
        }
        if (exponent.signum() < 0) return new BigNumber(0);
        try {
            BigDecimal floored = value.getCoefficient()
                    .scaleByPowerOfTen(exponent.intValueExact())
                    .setScale(0, java.math.RoundingMode.DOWN);
            return new BigNumber(floored);
        } catch (ArithmeticException exception) {
            return new BigNumber(0);
        }
    }

    static boolean reachesMassLimit(BigNumber output, BigNumber remainingMass,
                                    PlanetaryResource.MassKind massKind) {
        return massKind != null && reachesMassLimit(output, remainingMass,
                massKind.milliKgPerUnit());
    }

    static boolean reachesMassLimit(BigNumber output, BigNumber remainingMass,
                                    long milliKgPerUnit) {
        if (output == null || output.signum() <= 0 || remainingMass == null
                || remainingMass.signum() <= 0 || milliKgPerUnit <= 0) {
            return false;
        }
        return output.multiplySmallInteger(milliKgPerUnit).compareTo(remainingMass) >= 0;
    }

    private void pushOutputs() {
        if (level == null) return;
        boolean outputChanged = false;
        for (Direction direction : Direction.values()) {
            BlockPos targetPos = worldPosition.relative(direction);
            if (!level.hasChunkAt(targetPos)) continue;
            BlockEntity targetEntity = level.getBlockEntity(targetPos);
            IItemHandler targetItems = targetEntity == null ? null
                    : targetEntity.getCapability(ForgeCapabilities.ITEM_HANDLER,
                            direction.getOpposite()).orElse(null);
            if (targetItems != null) {
                for (AbsoluteMiningInventory.ExactEntry entry : inventory.itemEntries()) {
                    if (!BuiltInRegistries.ITEM.containsKey(entry.id())) continue;
                    ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.get(entry.id()));
                    outputChanged |= inventory.exportItem(entry.id(), stack, targetItems);
                }
            }
            IFluidHandler targetFluids = targetEntity == null ? null
                    : targetEntity.getCapability(ForgeCapabilities.FLUID_HANDLER,
                            direction.getOpposite()).orElse(null);
            if (targetFluids != null) {
                for (AbsoluteMiningInventory.ExactEntry entry : inventory.fluidEntries()) {
                    var fluid = BuiltInRegistries.FLUID.get(entry.id());
                    if (fluid == net.minecraft.world.level.material.Fluids.EMPTY) continue;
                    outputChanged |= inventory.exportFluid(entry.id(), fluid, targetFluids);
                }
            }
        }
        if (outputChanged) markOutputInventoryChanged();
    }

    private String targetKey() {
        String dimension = level == null ? "unknown" : level.dimension().location().toString();
        return dimension + ":" + worldPosition.asLong() + ":" + targetIndex;
    }

    private String targetKeyPrefix() {
        String dimension = level == null ? "unknown" : level.dimension().location().toString();
        return dimension + ":" + worldPosition.asLong() + ":";
    }

    private long targetSeed() {
        long worldSeed = level instanceof ServerLevel serverLevel ? serverLevel.getSeed() : 0L;
        return worldSeed ^ worldPosition.asLong() ^ (0x9E3779B97F4A7C15L * (targetIndex + 1L));
    }

    private MiningTargetData getTarget(boolean persist) {
        if (level == null) return null;
        DysonSphereProgressSavedData data = DysonSphereProgressSavedData.get(level);
        if (data == null) return null;
        if (!cleanedLegacyTargets) {
            data.removeMiningTargetsExcept(targetKeyPrefix(), targetKey());
            cleanedLegacyTargets = true;
        }
        MiningTargetData saved = data.getMiningTarget(targetKey());
        if (saved != null) {
            selectedStarTier = saved.starTier();
            previewTarget = saved;
            return saved;
        }
        if (previewTarget == null || previewTarget.seed() != targetSeed()
                || previewTarget.starTier() != selectedStarTier) {
            previewTarget = selectedStarTier == MiningStarTier.STAR_END && customStarEndEarthMass != null
                    ? MiningTargetData.createWithEarthMass(targetSeed(), selectedStarTier, customStarEndEarthMass)
                    : MiningTargetData.create(targetSeed(), selectedStarTier);
        }
        return persist ? data.persistMiningTarget(targetKey(), previewTarget) : previewTarget;
    }

    public void setLaserPower(String input) {
        laserPower.setInput(input);
        setChanged();
    }

    public void toggleRunning() {
        MiningTargetData target = getTarget(false);
        if (target != null && target.depleted()) {
            stopForDepletedTarget();
            return;
        }
        running = !running;
        status = running ? "running" : "stopped";
        setChanged();
    }

    public boolean setStarTier(int level) {
        MiningTargetData target = getTarget(false);
        DysonSphereProgressSavedData data = DysonSphereProgressSavedData.get(this.level);
        if (target == null || data != null && data.getMiningTarget(targetKey()) != null) return false;
        MiningStarTier tier = MiningStarTier.byLevel(level);
        if (tier == selectedStarTier) return true;
        selectedStarTier = tier;
        previewTarget = null;
        if (tier == MiningStarTier.STAR_END) {
            running = false;
            status = "stopped";
        }
        setChanged();
        return true;
    }

    public boolean setStarEndMass(String input) {
        MiningTargetData target = getTarget(false);
        DysonSphereProgressSavedData data = DysonSphereProgressSavedData.get(level);
        if (target == null || selectedStarTier != MiningStarTier.STAR_END
                || data != null && data.getMiningTarget(targetKey()) != null) return false;
        customStarEndEarthMass = MiningStarTier.STAR_END.parseCustomEarthMass(input);
        previewTarget = MiningTargetData.createWithEarthMass(targetSeed(), selectedStarTier,
                customStarEndEarthMass);
        setChanged();
        return true;
    }

    public boolean selectNextTarget() {
        MiningTargetData target = getTarget(false);
        DysonSphereProgressSavedData data = DysonSphereProgressSavedData.get(level);
        boolean persisted = data != null && data.getMiningTarget(targetKey()) != null;
        if (target == null || persisted && !target.depleted()) return false;
        if (persisted) data.removeMiningTarget(targetKey());
        targetIndex++;
        previewTarget = null;
        running = false;
        status = "stopped";
        setChanged();
        return true;
    }

    public void extractSlot(Player player, int slot) {
        if (slot < 0 || slot >= inventory.getItemSlots()) return;
        ItemStack extracted = inventory.extractItem(slot, 64, false);
        if (!extracted.isEmpty()) {
            markOutputInventoryChanged();
            if (!player.getInventory().add(extracted)) player.drop(extracted, false);
        }
    }

    public void markExternalOutputChanged() {
        markOutputInventoryChanged();
    }

    private void markOutputInventoryChanged() {
        setChanged();
        refreshGridStorage();
        if (level == null || level.isClientSide) return;
        for (Direction direction : Direction.values()) {
            BlockPos pos = worldPosition.relative(direction);
            if (!level.hasChunkAt(pos)) continue;
            BlockEntity adjacent = level.getBlockEntity(pos);
            if (adjacent instanceof MiningItemOutputPortBlockEntity itemPort) {
                itemPort.refreshExternalStorage();
            } else if (adjacent instanceof MiningFluidOutputPortBlockEntity fluidPort) {
                fluidPort.refreshExternalStorage();
            }
        }
    }

    public void openGui(Player player) {
        if (player instanceof ServerPlayer serverPlayer) {
            setOwner(player);
            if (canUse(player)) sendSnapshot(serverPlayer);
        }
    }

    public void sendSnapshot(ServerPlayer player) {
        sendSnapshot(player, 0L);
    }

    public void setOreMode(String id) {
        MiningOreMode mode = MiningOreMode.byId(id);
        if (!mode.id().equals(id) || mode == oreMode
                || mode == MiningOreMode.GREGTECH && !PlanetaryResource.isGregTechMiningAvailable()) return;
        oreMode = mode;
        setChanged();
    }

    public void sendSnapshot(ServerPlayer player, long requestId) {
        if (!canUse(player)) return;
        MiningTargetData target = getTarget(false);
        if (target == null) return;
        StringBuilder items = new StringBuilder();
        for (AbsoluteMiningInventory.ItemSnapshot entry : inventory.itemSnapshots()) {
            if (!items.isEmpty()) items.append(';');
            items.append(entry.id()).append(',').append(entry.amount());
        }
        StringBuilder fluids = new StringBuilder();
        for (AbsoluteMiningInventory.FluidSnapshot entry : inventory.fluidSnapshots()) {
            if (!fluids.isEmpty()) fluids.append(';');
            fluids.append(entry.id()).append(',').append(entry.amount());
        }
        DysonSphereProgressSavedData data = DysonSphereProgressSavedData.get(level);
        boolean canSelectNext = data == null || data.getMiningTarget(targetKey()) == null || target.depleted();
        boolean canChangeTier = data == null || data.getMiningTarget(targetKey()) == null;
        String sourceId = energySourceId(data);
        DysonSphereStructure source = data == null ? null : data.getSpheres().get(sourceId);
        BigNumber dysonEnergy = source == null ? new BigNumber(0) : source.getStoredEnergy();
        BigNumber externalEnergy = energy.deepCopy();
        externalEnergy.addEnergy(getExternalPortEnergy());
        PlanetaryResource.ResourcePreview resources = PlanetaryResource.preview(target.planetType(), level.getServer(), oreMode);
        ClientboundOpenCosmicMiningHubPacket packet = new ClientboundOpenCosmicMiningHubPacket(
                worldPosition.asLong(), target.planetType().id(),
                NumberUtils.getCompactBigNumber(target.initialMass().divideSmallInteger(1000L)),
                NumberUtils.getCompactBigNumber(target.remainingMass().divideSmallInteger(1000L)),
                target.percentRemaining(), target.depleted(),
                laserPower.inputText(), laserPower.zeroCount(), laserPower.efficiencyPercent(),
                stripFe(laserPower.effectivePower().toCalculationString()),
                NumberUtils.getCompactBigNumber(dysonEnergy),
                NumberUtils.getCompactBigNumber(externalEnergy), getConnectedPortCount(),
                target.starTier().level(), target.starTier().id(),
                target.starTier().minimumEarthMass().toEngineeringString(),
                target.starTier().maximumEarthMass().toEngineeringString(),
                stripFe(target.starTier().energyMultiplier().toCalculationString()),
                stripFe(target.starTier().energyCost().toCalculationString()), canChangeTier,
                running, canSelectNext, status, items.toString(),
                fluids.toString(), joinIds(resources.items()), joinIds(resources.fluids()),
                sourceId, "", "", 0L, false, "", "", "", "", 0, requestId);
        packet.energySourceId = sourceId;
        packet.oreMode = oreMode.id();
        packet.gregTechMiningAvailable = PlanetaryResource.isGregTechMiningAvailable();
        packet.energySources = String.join(";", energySources(data));
        packet.botaniaManaAvailable = BotaniaManaBridge.available();
        packet.botaniaManaBuffer = NumberUtils.getCompactBigNumber(storedMana);
        packet.processedResourceItems = encodeExportIds(OreProcessingExportSettings.Kind.PROCESSED_ITEM);
        packet.ae2TargetDimension = ae2ExportSettings.targetDimension();
        packet.ae2TargetPosition = ae2ExportSettings.targetPosition();
        if (DysonCubeProject.isAE2IntegrationEnabled()) {
            packet.ae2TargetConnected = ae2Connection.test(this);
            packet.ae2ItemRules = ae2ExportSettings.encodeRules(OreProcessingExportSettings.Kind.MINED_ITEM);
            packet.ae2ProcessedItemRules = ae2ExportSettings.encodeRules(OreProcessingExportSettings.Kind.PROCESSED_ITEM);
            packet.ae2FluidRules = ae2ExportSettings.encodeRules(OreProcessingExportSettings.Kind.FLUID);
            packet.ae2StorageCells = getAE2CellOptions().stream().map(AE2StorageCellTarget::encode)
                    .collect(java.util.stream.Collectors.joining(";"));
        }
        if (LightningCapability.available()) {
            List<PlanetaryLightning.Tier> tiers = lightningPerResource() > 0
                    ? PlanetaryLightning.tiers(target.planetType()) : List.of();
            packet.resourceLightning = joinIds(tiers.stream().map(PlanetaryLightning.Tier::id).toList());
            packet.lightningInventory = java.util.Arrays.stream(PlanetaryLightning.Tier.values())
                    .map(tier -> tier.id() + "," + NumberUtils.getCompactBigNumber(lightning.stored(tier)))
                    .collect(java.util.stream.Collectors.joining(";"));
        }
        packet.minedExportItems = encodeExportIds(OreProcessingExportSettings.Kind.MINED_ITEM);
        packet.fluidExportItems = encodeExportIds(OreProcessingExportSettings.Kind.FLUID);
        var dimension = level.dimension().location().toString();
        for (var part : com.gugugaga233.dysoncubeprojectaddon.network.CosmicMiningHubSnapshotProtocol.split(
                packet, dimension)) DysonCubeProject.sendTo(part, player);
    }

    private String encodeExportIds(OreProcessingExportSettings.Kind kind) {
        return joinIds(List.copyOf(exportResources(kind)));
    }

    private static String joinIds(java.util.List<net.minecraft.resources.ResourceLocation> ids) {
        return ids.stream().map(net.minecraft.resources.ResourceLocation::toString)
                .collect(java.util.stream.Collectors.joining(";"));
    }

    private static String stripFe(String display) {
        return display.endsWith(" FE") ? display.substring(0, display.length() - 3) : display;
    }

    public IItemHandler getItemHandler() { return outputItems; }
    public IItemHandler getOutputItems() { return outputItems; }
    public IFluidHandler getOutputFluids() { return outputFluids; }
    public AbsoluteMiningInventory getAbsoluteMiningInventory() { return inventory; }
    public PlanetaryLightning lightningInventory() { return lightning; }

    private boolean hasLightning() {
        return lightning.hasStored() && LightningCapability.available();
    }

    private static long lightningPerResource() {
        return DCPConfig.SPEC.isLoaded() ? DCPConfig.GAS_GIANT_LIGHTNING_PER_RESOURCE.get() : 1L;
    }

    public static void setAE2OutputHandlers(Consumer<CosmicMiningHubBlockEntity> output,
                                            Function<CosmicMiningHubBlockEntity, List<AE2StorageCellTarget>> options,
                                            BiFunction<CosmicMiningHubBlockEntity, AE2StorageCellTarget,
                                                    AE2StorageCellTarget> bind) {
        ae2Output = output;
        ae2Options = options;
        ae2Bind = bind;
    }

    public OreProcessingExportSettings getAE2ExportSettings() { return ae2ExportSettings; }

    private static java.util.function.Predicate<CosmicMiningHubBlockEntity> ae2Connection = hub -> false;

    public static void setAE2ConnectionPredicate(java.util.function.Predicate<CosmicMiningHubBlockEntity> predicate) {
        ae2Connection = predicate;
    }

    public boolean configureAllAE2Rules(boolean fluid, boolean enabled, String amount) {
        if (!DysonCubeProject.isAE2IntegrationEnabled()) return false;
        var selected = new java.util.EnumMap<OreProcessingExportSettings.Kind, java.util.Set<ResourceLocation>>(
                OreProcessingExportSettings.Kind.class);
        var kinds = fluid ? List.of(OreProcessingExportSettings.Kind.FLUID)
                : List.of(OreProcessingExportSettings.Kind.MINED_ITEM, OreProcessingExportSettings.Kind.PROCESSED_ITEM);
        for (var kind : kinds) selected.put(kind, exportResources(kind));
        if (!ae2ExportSettings.configureAll(selected, enabled, amount)) return false;
        setChanged();
        return true;
    }

    public void configureAE2Rule(String value, OreProcessingExportSettings.Kind kind, boolean enabled, String amount) {
        ResourceLocation id = validExportResource(value, kind);
        if (id != null && ae2ExportSettings.configure(id, kind, enabled, amount)) setChanged();
    }

    public boolean configureAE2CellTarget(String value, OreProcessingExportSettings.Kind kind, String target) {
        ResourceLocation id = validExportResource(value, kind);
        return id != null && bindAE2Cell(id, kind, target);
    }

    public void resetAE2Count(String value, boolean fluid) {
        resetAE2Count(value, fluid ? OreProcessingExportSettings.Kind.FLUID : OreProcessingExportSettings.Kind.MINED_ITEM);
    }

    public void resetAE2Count(String value, OreProcessingExportSettings.Kind kind) {
        ResourceLocation id = validExportResource(value, kind);
        if (id != null && ae2ExportSettings.reset(id, kind)) setChanged();
    }

    private ResourceLocation validExportResource(String value, OreProcessingExportSettings.Kind kind) {
        if (!DysonCubeProject.isAE2IntegrationEnabled() || value.length() > 256) return null;
        ResourceLocation id = ResourceLocation.tryParse(value);
        return id != null && exportResources(kind).contains(id) ? id : null;
    }

    public List<AE2StorageCellTarget> getAE2CellOptions() { return ae2Options.apply(this); }

    public boolean bindAE2Cell(net.minecraft.resources.ResourceLocation id, OreProcessingExportSettings.Kind kind,
                              String encoded) {
        AE2StorageCellTarget bound = null;
        if (!encoded.isEmpty()) {
            var requested = AE2StorageCellTarget.decode(encoded);
            if (requested == null || (bound = ae2Bind.apply(this, requested)) == null) return false;
        }
        if (!ae2ExportSettings.setCellTarget(id, kind, bound)) return false;
        setChanged();
        return true;
    }

    public List<OreProcessingHubBlockEntity> getConnectedProcessingHubs() {
        if (level == null || !ae2ExportSettings.hasEnabledRules(OreProcessingExportSettings.Kind.PROCESSED_ITEM)) {
            return List.of();
        }
        return collectConnectedProcessingHubs();
    }

    public java.util.Set<ResourceLocation> exportResources(OreProcessingExportSettings.Kind kind) {
        var resources = new LinkedHashSet<>(ae2ExportSettings.rules(kind).keySet());
        switch (kind) {
            case MINED_ITEM, ITEM -> {
                inventory.itemEntries().forEach(entry -> resources.add(entry.id()));
                MiningTargetData target = getTarget(false);
                if (target != null) {
                    resources.addAll(PlanetaryResource.preview(target.planetType(), level.getServer(), oreMode).items());
                    if (LightningCapability.available() && lightningPerResource() > 0) {
                        PlanetaryLightning.tiers(target.planetType()).forEach(tier -> resources.add(tier.id()));
                    }
                }
                if (hasLightning()) {
                    for (PlanetaryLightning.Tier tier : PlanetaryLightning.Tier.values()) {
                        if (lightning.stored(tier).signum() > 0) resources.add(tier.id());
                    }
                }
            }
            case FLUID -> {
                inventory.fluidEntries().forEach(entry -> resources.add(entry.id()));
                MiningTargetData target = getTarget(false);
                if (target != null) {
                    resources.addAll(PlanetaryResource.preview(target.planetType(), level.getServer(), oreMode).fluids());
                }
            }
            case PROCESSED_ITEM -> collectConnectedProcessingHubs().forEach(
                    processor -> processor.getProductInventory().itemEntries().forEach(
                            entry -> resources.add(entry.id())));
        }
        return resources;
    }

    private List<OreProcessingHubBlockEntity> collectConnectedProcessingHubs() {
        var processors = new LinkedHashSet<OreProcessingHubBlockEntity>();
        for (Direction direction : Direction.values()) {
            BlockPos position = worldPosition.relative(direction);
            if (!level.hasChunkAt(position)) continue;
            BlockEntity adjacent = level.getBlockEntity(position);
            if (adjacent instanceof OreProcessingHubBlockEntity processor && processor.isSourcedBy(this)) {
                processors.add(processor);
            } else if (adjacent instanceof MiningItemOutputPortBlockEntity port && port.findHub() == this) {
                for (Direction portSide : Direction.values()) {
                    BlockPos candidate = position.relative(portSide);
                    if (level.hasChunkAt(candidate)
                            && level.getBlockEntity(candidate) instanceof OreProcessingHubBlockEntity processor
                            && processor.isSourcedBy(this)) {
                        processors.add(processor);
                    }
                }
            }
        }
        return List.copyOf(processors);
    }
    public BigNumber getStoredItemAmount() { return inventory.getTotalItemAmount(); }
    public BigNumber getStoredFluidAmount() { return inventory.getTotalFluidAmount(); }
    public IBigNumberEnergyStorage getBigEnergyStorage() { return bigEnergyStorage; }
    public IFNEnergyStorage getFluxEnergyStorage() { return fluxEnergyStorage; }
    public IEnergyStorage getForgeEnergyStorage() { return forgeEnergyStorage; }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        if (ownerUuid != null) tag.putUUID("ownerUuid", ownerUuid);
        if (!dysonSphereId.isEmpty()) tag.putString("dysonSphereId", dysonSphereId);
        tag.put("laserPowerBigNumber", laserPower.input().toTag());
        tag.putString("laserPowerInput", laserPower.inputText());
        tag.putBoolean("running", running);
        tag.putString("oreMode", oreMode.id());
        tag.putLong("targetIndex", targetIndex);
        tag.putLong("cycle", cycle);
        tag.putInt("selectedStarTier", selectedStarTier.level());
        if (customStarEndEarthMass != null) {
            tag.putString("customStarEndEarthMass", customStarEndEarthMass.toEngineeringString());
        }
        tag.put("energy", energy.toTag());
        tag.put("miningInventoryAbsolute", inventory.save());
        lightning.save(tag);
        tag.put("botaniaManaBuffer", storedMana.toTag());
        tag.put("ae2ExportSettings", ae2ExportSettings.save());
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        ae2ExportSettings.load(tag.getCompound("ae2ExportSettings"));
        lightning.load(tag);
        storedMana = tag.contains("botaniaManaBuffer")
                ? BigNumber.fromTag(tag.getCompound("botaniaManaBuffer")).deepCopy() : new BigNumber(0);
        ownerUuid = tag.hasUUID("ownerUuid") ? tag.getUUID("ownerUuid") : null;
        dysonSphereId = tag.getString("dysonSphereId");
        if (tag.contains("laserPowerBigNumber")) {
            laserPower.restore(BigNumber.fromTag(tag.getCompound("laserPowerBigNumber")),
                    tag.getString("laserPowerInput"));
        } else {
            try {
                laserPower.setInput(tag.getString("laserPower"));
            } catch (IllegalArgumentException ignored) {
                laserPower.setInput("1");
            }
        }
        running = !tag.contains("running") || tag.getBoolean("running");
        oreMode = MiningOreMode.byId(tag.getString("oreMode"));
        targetIndex = tag.getLong("targetIndex");
        cycle = tag.getLong("cycle");
        selectedStarTier = MiningStarTier.byLevel(tag.contains("selectedStarTier")
                ? tag.getInt("selectedStarTier") : 1);
        customStarEndEarthMass = null;
        if (tag.contains("customStarEndEarthMass")) {
            try {
                customStarEndEarthMass = MiningStarTier.STAR_END.parseCustomEarthMass(
                        tag.getString("customStarEndEarthMass"));
            } catch (IllegalArgumentException ignored) {
                customStarEndEarthMass = null;
            }
        }
        if (tag.contains("energy")) energy = BigNumber.fromTag(tag.getCompound("energy"));
        if (energy.isImmutable()) energy = energy.deepCopy();
        if (tag.contains("miningInventoryAbsolute")) {
            inventory.load(tag.getCompound("miningInventoryAbsolute"));
        } else if (tag.contains("miningInventoryBigNumber")) {
            inventory.loadLegacyBigNumber(tag.getCompound("miningInventoryBigNumber"));
        } else {
            ItemStackHandler legacyItems = new ItemStackHandler(9);
            if (tag.contains("inventory")) legacyItems.deserializeNBT(tag.getCompound("inventory"));
            inventory.migrateLegacyItems(legacyItems);
            if (tag.contains("fluid")) {
                net.minecraftforge.fluids.capability.templates.FluidTank legacyFluid =
                        new net.minecraftforge.fluids.capability.templates.FluidTank(10_000);
                legacyFluid.readFromNBT(tag.getCompound("fluid"));
                inventory.migrateLegacyFluid(legacyFluid.getFluid());
            }
        }
    }

    private final class MiningBigEnergyStorage implements IBigNumberEnergyStorage {
        @Override public BigNumber receiveEnergy(BigNumber maximum, boolean simulate) {
            if (maximum == null || maximum.signum() <= 0) return new BigNumber(0);
            BigNumber accepted = maximum.deepCopy();
            if (!simulate) { energy.addEnergy(accepted.deepCopy()); setChanged(); }
            return accepted;
        }
        @Override public BigNumber extractEnergy(BigNumber maximum, boolean simulate) { return new BigNumber(0); }
        @Override public BigNumber getEnergyStored() { return energy.deepCopy(); }
        @Override public boolean canExtract() { return false; }
        @Override public boolean canReceive() { return true; }
    }

    private final class MiningFluxEnergyStorage implements IFNEnergyStorage {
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

    private final class MiningForgeEnergyStorage implements IEnergyStorage {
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

    private final class OutputItemHandler implements IItemHandler {
        @Override public int getSlots() { return inventory.getItemSlots(); }
        @Override public ItemStack getStackInSlot(int slot) { return inventory.getItemInSlot(slot); }
        @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) { return stack; }
        @Override public ItemStack extractItem(int slot, int amount, boolean simulate) {
            ItemStack extracted = inventory.extractItem(slot, amount, simulate);
            if (!simulate && !extracted.isEmpty()) markOutputInventoryChanged();
            return extracted;
        }
        @Override public int getSlotLimit(int slot) { return Integer.MAX_VALUE; }
        @Override public boolean isItemValid(int slot, ItemStack stack) { return false; }
    }

    private final class OutputFluidHandler implements IFluidHandler {
        @Override public int getTanks() { return inventory.getFluidTanks(); }
        @Override public FluidStack getFluidInTank(int tank) { return inventory.getFluidInTank(tank); }
        @Override public int getTankCapacity(int tank) { return Integer.MAX_VALUE; }
        @Override public boolean isFluidValid(int tank, FluidStack stack) { return false; }
        @Override public int fill(FluidStack resource, FluidAction action) { return 0; }
        @Override public FluidStack drain(FluidStack resource, FluidAction action) {
            FluidStack drained = inventory.drainFluid(resource, action.simulate());
            if (action.execute() && !drained.isEmpty()) markOutputInventoryChanged();
            return drained;
        }
        @Override public FluidStack drain(int maxDrain, FluidAction action) {
            FluidStack drained = FluidStack.EMPTY;
            for (int tank = 0; tank < inventory.getStoredFluidTypes(); tank++) {
                drained = inventory.drainFluid(tank, maxDrain, action.simulate());
                if (!drained.isEmpty()) break;
            }
            if (action.execute() && !drained.isEmpty()) markOutputInventoryChanged();
            return drained;
        }
    }
}

