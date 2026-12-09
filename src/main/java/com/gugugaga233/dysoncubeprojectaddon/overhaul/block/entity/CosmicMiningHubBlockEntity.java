package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import com.gugugaga233.dysoncubeprojectaddon.DysonCubeProject;
import com.gugugaga233.dysoncubeprojectaddon.network.ClientboundOpenCosmicMiningHubPacket;
import com.gugugaga233.dysoncubeprojectaddon.network.ClientboundCosmicMiningHubSnapshotPartPacket;
import com.gugugaga233.dysoncubeprojectaddon.network.CosmicMiningHubSnapshotProtocol;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.BigNumberNbt;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.OverhaulContent;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.AbsoluteMiningInventory;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingEnergyTransactions;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingEnergyReservations;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingInputTransactions;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.LaserPowerSystem;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.MiningTargetData;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.MiningStarTier;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetaryResource;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetaryLightningResource;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingExportSettings;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingMath;
import com.gugugaga233.dysoncubeprojectaddon.integration.ftbteams.FTBTeamsHubAccess;
import com.gugugaga233.dysoncubeprojectaddon.integration.botania.BotaniaManaBridge;
import com.gugugaga233.dysoncubeprojectaddon.integration.botania.ManaOutputBuffer;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2lt.AE2LightningOutputBridge;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2lt.PlanetaryLightningBuffer;
import com.gugugaga233.dysoncubeprojectaddon.DCPConfig;
import com.gugugaga233.dysoncubeprojectaddon.util.NumberUtils;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonSphereProgressSavedData;
import com.gugugaga233.dysoncubeprojectaddon.world.HubOwnershipSavedData;
import com.mojang.logging.LogUtils;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.ItemStackHandler;
import sonar.fluxnetworks.api.energy.BigNumber;
import sonar.fluxnetworks.api.energy.AbsoluteInteger;
import sonar.fluxnetworks.api.energy.IBigNumberEnergyStorage;
import sonar.fluxnetworks.api.energy.IFNEnergyStorage;
import org.slf4j.Logger;

public class CosmicMiningHubBlockEntity extends BlockEntity {
    private static final Logger LOAD_LOGGER = LogUtils.getLogger();
    private static final String AE2_NODE_TAG = "ae2GridNode";
    private static final int OUTPUT_INTERVAL = 20;
    private static final int MAX_MANA_PORTS_PER_OUTPUT_CYCLE = 6;
    private static final String HUB_TYPE = "cosmic_mining_hub";
    private static Consumer<CosmicMiningHubBlockEntity> ae2OutputHandler = ignored -> { };
    private static Predicate<CosmicMiningHubBlockEntity> ae2TargetConnected = ignored -> false;

    private UUID ownerUuid;
    private String dysonSphereId = "";
    private final LaserPowerSystem laserPower = new LaserPowerSystem();
    private final AbsoluteMiningInventory inventory = new AbsoluteMiningInventory();
    private final ManaOutputBuffer manaOutputBuffer = new ManaOutputBuffer();
    private final PlanetaryLightningBuffer lightningOutputBuffer = new PlanetaryLightningBuffer();
    private Object lightningCapabilityHandler;
    private final OreProcessingExportSettings ae2ExportSettings = new OreProcessingExportSettings();
    private CompoundTag ae2NodeData = new CompoundTag();
    private AE2GridNodeBridge ae2GridBridge;
    private final Set<Long> ae2MigratedProcessorPositions = new HashSet<>();
    private final Set<Long> ae2LegacyTargetConflicts = new HashSet<>();
    private final Set<Long> ae2LegacyEnabledConflicts = new HashSet<>();
    private final IItemHandler outputItems = new OutputItemHandler();
    private final IFluidHandler outputFluids = new OutputFluidHandler();
    private BigNumber energy = new BigNumber(0);
    private Tag unreadableEnergy;
    private boolean energyMissingWithReceipt;
    private OreProcessingEnergyTransactions processingEnergyTransactions = new OreProcessingEnergyTransactions();
    private OreProcessingEnergyReservations processingEnergyReservations = new OreProcessingEnergyReservations();
    private final IBigNumberEnergyStorage bigEnergyStorage = new MiningBigEnergyStorage();
    private final IFNEnergyStorage fluxEnergyStorage = new MiningFluxEnergyStorage();
    private final IEnergyStorage forgeEnergyStorage = new MiningForgeEnergyStorage();
    private boolean running = true;
    private long targetIndex;
    private long cycle;
    private String status = "running";
    private MiningTargetData previewTarget;
    private MiningStarTier selectedStarTier = MiningStarTier.SINGLE_PLANET;
    private BigDecimal customStarEndEarthMass;
    private boolean cleanedLegacyTargets;

    public CosmicMiningHubBlockEntity(BlockPos pos, BlockState state) {
        this(OverhaulContent.getCosmicMiningHubBEType(), pos, state);
    }

    CosmicMiningHubBlockEntity(net.minecraft.world.level.block.entity.BlockEntityType<?> type,
                               BlockPos pos, BlockState state) {
        super(type, pos, state);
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

    public void tick() {
        if (level == null || level.isClientSide) return;
        if (!isActiveHub()) return;
        cycle++;
        if (cycle % 5 == 0) {
            pushBotaniaMana();
            pushOutputs();
            for (OreProcessingHubBlockEntity processor : getConnectedProcessingHubs()) {
                if (!ae2MigratedProcessorPositions.contains(processor.getBlockPos().asLong())
                        && !ae2LegacyTargetConflicts.contains(processor.getBlockPos().asLong())) {
                    migrateLegacyAE2Settings(processor);
                } else {
                    processor.disableLegacyAE2Output();
                }
            }
            ae2OutputHandler.accept(this);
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
        if (!isActiveHub()) return false;
        if (amount == null || amount.signum() <= 0) return true;
        DysonSphereProgressSavedData data = DysonSphereProgressSavedData.get(level);
        if (!drawLaserEnergy(amount.deepCopy(), data, true).isEmpty()) return false;
        return drawLaserEnergy(amount.deepCopy(), data, false).isEmpty();
    }

    public boolean consumeOreProcessingEnergy(BigNumber amount) {
        return isActiveHub() && consumeLaserEnergy(amount);
    }

    public UUID localProcessingEnergyAccountId() {
        return energyAvailableForProcessing() ? processingEnergyTransactions.identity() : null;
    }

    public OreProcessingInputTransactions.Receipt localProcessingEnergyReceipt(UUID accountId, UUID transactionId) {
        return accountId != null && accountId.equals(localProcessingEnergyAccountId())
                ? processingEnergyTransactions.receipt(transactionId) : null;
    }

    public boolean retainLocalProcessingEnergy(UUID accountId, UUID transactionId, boolean protect) {
        if (!hasLoadedProcessingEnergyOwner() || !energyAvailableForProcessing()
                || !processingEnergyTransactions.retain(accountId, transactionId, protect)) return false;
        setChanged();
        return true;
    }

    public boolean applyLocalProcessingEnergy(UUID accountId, UUID transactionId, BigNumber amount,
                                              OreProcessingInputTransactions.Action action) {
        if (!energyAvailableForProcessing() || isRemoved() || level != null && (level.isClientSide
                || !level.hasChunkAt(worldPosition) || level.getBlockEntity(worldPosition) != this)) return false;
        var result = processingEnergyTransactions.apply(energy, accountId, transactionId, amount, action);
        if (!result.accepted()) return false;
        energy = result.remaining();
        setChanged();
        return true;
    }

    public BigNumber getAvailableOreProcessingEnergy() {
        BigNumber available = new BigNumber(0);
        DysonSphereProgressSavedData data = DysonSphereProgressSavedData.get(level);
        if (data != null) available.addEnergy(data.getStoredEnergy(resolveEnergySourceId(data)));
        available.addEnergy(energy.deepCopy());
        available.addEnergy(getExternalPortEnergy());
        return available;
    }

    public UUID prepareOreProcessingEnergy(BigNumber amount) {
        if (!hasLoadedProcessingEnergyOwner() || !isRegisteredActiveHub()) return null;
        retryProcessingEnergyReleases();
        return processingEnergyReservations.prepare(amount,
                OreProcessingHubEnergySources.capture(this), this::setChanged);
    }

    public boolean prepareOreProcessingEnergy(UUID request, BigNumber amount) {
        if (!hasLoadedProcessingEnergyOwner() || request == null
                || processingEnergyReservations.get(request) == null && !isRegisteredActiveHub()) return false;
        retryProcessingEnergyReleases();
        return processingEnergyReservations.prepare(request, amount,
                OreProcessingHubEnergySources.capture(this), this::setChanged);
    }

    public OreProcessingEnergyReservations.Reservation processingEnergyReservation(UUID id) {
        return processingEnergyReservations.get(id);
    }

    public boolean retainProcessingEnergyReservation(UUID id, boolean protect) {
        if (!hasLoadedProcessingEnergyOwner()) return false;
        if (!protect) retryProcessingEnergyReleases();
        if (!(protect ? processingEnergyReservations.protect(id) : processingEnergyReservations.release(id))) return false;
        setChanged();
        return true;
    }

    public boolean retryProcessingEnergyReleases() {
        if (!hasLoadedProcessingEnergyOwner()) return false;
        return processingEnergyReservations.pendingReleases().isEmpty()
                || processingEnergyReservations.retryReleases(
                source -> OreProcessingHubEnergySources.resolve(this, source), this::setChanged);
    }

    public OreProcessingEnergyReservations.Result applyOreProcessingEnergyReservation(
            UUID id, OreProcessingInputTransactions.Action action) {
        if (!hasLoadedProcessingEnergyOwner()
                || action == OreProcessingInputTransactions.Action.DEBIT && !isRegisteredActiveHub()) {
            var current = processingEnergyReservations.get(id);
            return new OreProcessingEnergyReservations.Result(current == null ? null : current.phase(),
                    OreProcessingEnergyReservations.Blocked.SOURCE_UNAVAILABLE);
        }
        retryProcessingEnergyReleases();
        return processingEnergyReservations.apply(id, action,
                source -> OreProcessingHubEnergySources.resolve(this, source), this::setChanged);
    }

    private boolean hasLoadedProcessingEnergyOwner() {
        return level instanceof ServerLevel && !isRemoved() && level.hasChunkAt(worldPosition)
                && level.getBlockEntity(worldPosition) == this;
    }

    String previewProcessingEnergySphereId() {
        return resolveEnergySourceId(dysonSphereId, ownerUuid, DysonSphereProgressSavedData.getExisting(level));
    }

    ProcessingEnergyQuote previewOreProcessingEnergy() {
        BigNumber available = energy.deepCopy();
        DysonSphereProgressSavedData data = DysonSphereProgressSavedData.getExisting(level);
        String sourceId = resolveEnergySourceId(dysonSphereId, ownerUuid, data);
        if (data != null) {
            available.addEnergy(data.getStoredEnergy(sourceId));
        }
        if (level != null) {
            for (Direction direction : Direction.values()) {
                BlockPos adjacent = worldPosition.relative(direction);
                if (level.hasChunkAt(adjacent) && level.getBlockEntity(adjacent)
                        instanceof LaserEnergyInputPortBlockEntity port) {
                    available.addEnergy(port.getStoredEnergy());
                }
            }
        }
        return new ProcessingEnergyQuote(sourceId, available);
    }

    record ProcessingEnergyQuote(String sourceId, BigNumber availableFe) {
        ProcessingEnergyQuote {
            availableFe = availableFe.deepCopy();
        }

        @Override public BigNumber availableFe() { return availableFe.deepCopy(); }
    }

    public BigNumber getLocalUpgradeEnergy() {
        return energy.deepCopy();
    }

    public boolean consumeLocalUpgradeEnergy(BigNumber amount) {
        if (!energyAvailableForProcessing() || !isActiveHub() || level == null || level.isClientSide || amount == null
                || amount.signum() < 0) return false;
        if (amount.signum() == 0) return true;
        BigNumber remaining = OreProcessingMath.energyAfterReplacementQiPurchase(energy, amount);
        if (remaining == null) return false;
        energy = remaining;
        setChanged();
        return true;
    }

    public AbsoluteInteger getPrimordialQiCountExact() {
        DysonSphereProgressSavedData data = DysonSphereProgressSavedData.get(level);
        if (data == null) return new AbsoluteInteger();
        var sphere = data.getSpheres().get(resolveEnergySourceId(data));
        return sphere == null ? new AbsoluteInteger() : sphere.getPrimordialQiCountExact();
    }

    /** Returns the unpaid remainder while preserving Dyson -> local buffer -> adjacent port priority. */
    private BigNumber drawLaserEnergy(BigNumber remaining, DysonSphereProgressSavedData data, boolean simulate) {
        if (data != null && !remaining.isEmpty()) {
            BigNumber extracted = data.extractStoredEnergy(resolveEnergySourceId(data), remaining.deepCopy(), simulate);
            remaining.subtract(extracted);
        }
        if (!remaining.isEmpty()) {
            BigNumber extracted = simulate
                    ? energy.quote(remaining.deepCopy())
                    : energy.extract(remaining.deepCopy());
            remaining.subtract(extracted);
            if (!simulate && !extracted.isEmpty()) setChanged();
        }
        if (!remaining.isEmpty()) {
            for (Direction direction : Direction.values()) {
                if (level.getBlockEntity(worldPosition.relative(direction))
                        instanceof LaserEnergyInputPortBlockEntity port) {
                    remaining.subtract(port.extractForHub(remaining.deepCopy(), simulate));
                    if (remaining.isEmpty()) break;
                }
            }
        }
        return remaining;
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
        PlanetaryResource.Output output = PlanetaryResource.roll(target.planetTypeId(), random, level.registryAccess());
        PlanetaryResource.MassKind massKind = output.massKind();
        BigNumber remainingMass = target.remainingMass();
        BigNumber requestedOutput = floorBigNumber(laserPower.effectiveOutput());
        if (requestedOutput.signum() <= 0) return;
        boolean depletesTarget = reachesMassLimit(requestedOutput, remainingMass, massKind);
        BigNumber effectiveOutput = capOutputToRemainingMass(requestedOutput, remainingMass, massKind);
        if (effectiveOutput.signum() <= 0) {
            if (!depletesTarget) return;
            DysonSphereProgressSavedData data = DysonSphereProgressSavedData.get(level);
            if (data == null) return;
            target.discardRemainingMassExact();
            target = data.persistMiningTarget(targetKey(), target);
            previewTarget = target;
            data.setDirty();
            stopForDepletedTarget();
            return;
        }

        BigNumber consumedMass = effectiveOutput.multiplySmallInteger(massKind.milliKgPerUnit());
        if (output.isFluid()) {
            inventory.addFluid(output.fluid(), effectiveOutput);
        } else {
            inventory.addItem(output.item(), effectiveOutput);
        }
        lightningOutputBuffer.produce(target.definition(), effectiveOutput,
                DCPConfig.gasGiantLightningPerResourceUnit());
        if (BotaniaManaBridge.available()) {
            manaOutputBuffer.add(botaniaManaYield(target.planetTypeId(), effectiveOutput));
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

    static BigNumber botaniaManaYield(String planetId, BigNumber resourceOutput) {
        if (!DCPConfig.botaniaManaEnabled() || !DCPConfig.botaniaManaPlanet(planetId)
                || resourceOutput == null || resourceOutput.signum() <= 0) {
            return new BigNumber(0);
        }
        int manaPerUnit = DCPConfig.botaniaManaPerResourceUnit();
        return manaPerUnit <= 0 ? new BigNumber(0)
                : resourceOutput.deepCopy().multiplySmallInteger(manaPerUnit);
    }

    static BigNumber gasGiantLightningYield(
            com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetType.Category category,
            BigNumber resourceOutput, long lightningPerResourceUnit) {
        return PlanetaryResource.lightningYield(category, resourceOutput, lightningPerResourceUnit);
    }

    private void pushBotaniaMana() {
        if (!DCPConfig.botaniaManaEnabled() || !BotaniaManaBridge.available()
                || manaOutputBuffer.getStored().signum() <= 0) return;
        BigNumber accepted = manaOutputBuffer.pushToAdjacentPools(level, worldPosition,
                BigNumber.valueOf(DCPConfig.botaniaManaOutputPerCycle()));
        if (accepted.signum() > 0) setChanged();
        BigNumber remaining = BigNumber.valueOf(DCPConfig.botaniaManaOutputPerCycle()).subtract(accepted);
        if (remaining.signum() <= 0 || manaOutputBuffer.getStored().signum() <= 0) return;
        java.util.List<ManaOutputPortBlockEntity> manaPorts = new java.util.ArrayList<>(
                MiningConnectionResolver.findManaOutputPorts(this));
        for (ManaOutputPortBlockEntity port : MiningConnectionResolver.selectPortBatch(
                manaPorts, cycle / 5L, MAX_MANA_PORTS_PER_OUTPUT_CYCLE)) {
            BigNumber moved = manaOutputBuffer.push(remaining, port::pushToAdjacentPools);
            if (moved.signum() > 0) setChanged();
            remaining.subtract(moved);
            if (remaining.signum() <= 0 || manaOutputBuffer.getStored().signum() <= 0) break;
        }
    }

    private void stopForDepletedTarget() {
        boolean changed = running || !status.equals("depleted");
        running = false;
        status = "depleted";
        if (changed) setChanged();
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

    static BigNumber capOutputToRemainingMass(BigNumber output, BigNumber remainingMass,
                                               PlanetaryResource.MassKind massKind) {
        BigNumber flooredOutput = floorBigNumber(output);
        if (massKind == null || !reachesMassLimit(flooredOutput, remainingMass, massKind)) {
            return flooredOutput;
        }
        BigNumber massLimitedOutput = floorBigNumber(remainingMass.deepCopy()
                .divideSmallInteger(massKind.milliKgPerUnit()));
        return massLimitedOutput.compareTo(flooredOutput) < 0 ? massLimitedOutput : flooredOutput;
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
        java.util.List<AbsoluteMiningInventory.ExactEntry> itemEntries = inventory.itemEntries();
        java.util.List<AbsoluteMiningInventory.ExactEntry> fluidEntries = inventory.fluidEntries();
        if (itemEntries.isEmpty() && fluidEntries.isEmpty()) return;
        boolean outputChanged = false;
        for (Direction direction : Direction.values()) {
            BlockPos targetPos = worldPosition.relative(direction);
            BlockEntity targetEntity = level.getBlockEntity(targetPos);
            if (!itemEntries.isEmpty()) {
                IItemHandler targetItems = level.getCapability(Capabilities.ItemHandler.BLOCK, targetPos,
                        level.getBlockState(targetPos), targetEntity, direction.getOpposite());
                if (targetItems != null) {
                    for (AbsoluteMiningInventory.ExactEntry entry : itemEntries) {
                        int available = (int) inventory.quoteItem(entry.id(), Integer.MAX_VALUE);
                        if (available <= 0) continue;
                        Item item = BuiltInRegistries.ITEM.get(entry.id());
                        if (item == null) continue;
                        ItemStack stack = new ItemStack(item, available);
                        ItemStack simulatedRemainder = ItemHandlerHelper.insertItemStacked(
                                targetItems, stack, true);
                        int simulatedMoved = stack.getCount() - simulatedRemainder.getCount();
                        if (simulatedMoved <= 0) continue;
                        ItemStack remainder = ItemHandlerHelper.insertItemStacked(
                                targetItems, new ItemStack(item, simulatedMoved), false);
                        int moved = simulatedMoved - remainder.getCount();
                    if (moved > 0) {
                            inventory.extractItemExact(entry.id(), BigNumber.valueOf(moved), false);
                            outputChanged = true;
                        }
                    }
                }
            }
            if (!fluidEntries.isEmpty()) {
                IFluidHandler targetFluids = level.getCapability(Capabilities.FluidHandler.BLOCK, targetPos,
                        level.getBlockState(targetPos), targetEntity, direction.getOpposite());
                if (targetFluids != null) {
                    for (AbsoluteMiningInventory.ExactEntry entry : fluidEntries) {
                        int available = (int) inventory.quoteFluid(entry.id(), Integer.MAX_VALUE);
                        if (available <= 0) continue;
                        Fluid fluid = BuiltInRegistries.FLUID.get(entry.id());
                        if (fluid == null || fluid == Fluids.EMPTY) continue;
                        FluidStack offered = new FluidStack(fluid, available);
                        int simulated = targetFluids.fill(offered, IFluidHandler.FluidAction.SIMULATE);
                        if (simulated <= 0) continue;
                        int requested = Math.min(available, simulated);
                        int accepted = targetFluids.fill(new FluidStack(fluid, requested),
                                IFluidHandler.FluidAction.EXECUTE);
                        int drained = Math.min(requested, Math.max(0, accepted));
                        if (drained > 0) {
                            inventory.extractFluidExact(entry.id(), BigNumber.valueOf(drained), false);
                        outputChanged = true;
                        }
                    }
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

    public static void setAE2OutputHandler(Consumer<CosmicMiningHubBlockEntity> handler,
                                           Predicate<CosmicMiningHubBlockEntity> targetConnected) {
        ae2OutputHandler = handler == null ? ignored -> { } : handler;
        ae2TargetConnected = targetConnected == null ? ignored -> false : targetConnected;
    }

    public OreProcessingExportSettings getAE2ExportSettings() { return ae2ExportSettings; }

    private static java.util.function.Function<CosmicMiningHubBlockEntity, String> ae2CellOptions =
            ignored -> "";
    private static java.util.function.BiFunction<CosmicMiningHubBlockEntity,
            com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.AE2StorageCellTarget,
            com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.AE2StorageCellTarget> ae2CellBinder =
            (ignored, target) -> null;

    public static void setAE2CellTargetHandlers(
            java.util.function.Function<CosmicMiningHubBlockEntity, String> options,
            java.util.function.BiFunction<CosmicMiningHubBlockEntity,
                    com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.AE2StorageCellTarget,
                    com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.AE2StorageCellTarget> binder) {
        ae2CellOptions = options;
        ae2CellBinder = binder;
    }

    public boolean configureAE2CellTarget(String resourceId, OreProcessingExportSettings.Kind kind,
                                          String encoded) {
        if (resourceId == null || resourceId.isBlank() || kind == null || encoded == null) return false;
        var id = net.minecraft.resources.ResourceLocation.tryParse(resourceId);
        if (id == null || id.getPath().isEmpty()) return false;
        boolean lightning = kind == OreProcessingExportSettings.Kind.MINED_ITEM
                && PlanetaryLightningResource.fromId(id) != null;
        if (kind == OreProcessingExportSettings.Kind.FLUID
                ? !BuiltInRegistries.FLUID.containsKey(id)
                : !lightning && !BuiltInRegistries.ITEM.containsKey(id)) return false;
        var target = com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.AE2StorageCellTarget.decode(encoded);
        if (!encoded.isEmpty()) {
            if (target == null) return false;
            target = ae2CellBinder.apply(this, target);
            if (target == null) return false;
        }
        if (!ae2ExportSettings.setCellTarget(id, kind, target)) return false;
        setChanged();
        return true;
    }

    public java.util.List<OreProcessingHubBlockEntity> getConnectedProcessingHubs() {
        if (level == null || level.isClientSide) return java.util.List.of();
        return MiningConnectionResolver.findProcessors(this);
    }

    public boolean migrateLegacyAE2Settings(OreProcessingHubBlockEntity processor) {
        if (processor == null || !processor.isConnectedTo(this)) return false;
        return migrateConnectedLegacyAE2Settings(processor);
    }

    boolean migrateConnectedLegacyAE2Settings(OreProcessingHubBlockEntity processor) {
        if (processor == null) return false;
        long processorPosition = processor.getBlockPos().asLong();
        if (ae2MigratedProcessorPositions.contains(processorPosition)
                || ae2LegacyTargetConflicts.contains(processorPosition)) {
            processor.disableLegacyAE2Output();
            return true;
        }

        OreProcessingExportSettings legacy = processor.legacyAE2ExportSettings();
        boolean legacyEnabled = processor.legacyAE2OutputEnabled()
                || ae2LegacyEnabledConflicts.contains(processorPosition);
        if (ae2ExportSettings.mergeLegacyProcessorSettings(legacy, legacyEnabled)) {
            ae2LegacyTargetConflicts.add(processorPosition);
            if (legacyEnabled) ae2LegacyEnabledConflicts.add(processorPosition);
            processor.disableLegacyAE2Output();
            setChanged();
            return true;
        }
        ae2MigratedProcessorPositions.add(processorPosition);
        ae2LegacyEnabledConflicts.remove(processorPosition);
        processor.completeLegacyAE2Migration();
        setChanged();
        return true;
    }

    public int getAE2LegacyTargetConflictCount() {
        return ae2LegacyTargetConflicts.size();
    }

    public boolean combineAE2LegacyConflicts() {
        if (level == null || level.isClientSide || ae2LegacyTargetConflicts.isEmpty()) return false;
        boolean changed = false;
        for (long processorPosition : java.util.List.copyOf(ae2LegacyTargetConflicts)) {
            if (!(level.getBlockEntity(BlockPos.of(processorPosition))
                    instanceof OreProcessingHubBlockEntity processor)
                    || !processor.isConnectedTo(this)
                    || !combineConnectedLegacyAE2Conflict(processor)) {
                continue;
            }
            changed = true;
        }
        return changed;
    }

    boolean combineConnectedLegacyAE2Conflict(OreProcessingHubBlockEntity processor) {
        if (processor == null) return false;
        long processorPosition = processor.getBlockPos().asLong();
        if (!ae2LegacyTargetConflicts.contains(processorPosition)
                || !ae2ExportSettings.combineLegacyProcessorSettings(
                processor.legacyAE2ExportSettings(),
                ae2LegacyEnabledConflicts.contains(processorPosition))) {
            return false;
        }
        ae2MigratedProcessorPositions.add(processorPosition);
        ae2LegacyTargetConflicts.remove(processorPosition);
        ae2LegacyEnabledConflicts.remove(processorPosition);
        processor.completeLegacyAE2Migration();
        setChanged();
        return true;
    }

    public void clearAE2Target() {
        ae2ExportSettings.clearTarget();
        ae2LegacyTargetConflicts.clear();
        setChanged();
    }

    public void configureAE2Rule(String resourceId, boolean fluid, boolean enabled, String amount) {
        OreProcessingExportSettings.Kind kind = fluid
                ? OreProcessingExportSettings.Kind.FLUID : OreProcessingExportSettings.Kind.MINED_ITEM;
        configureAE2Rule(resourceId, kind, enabled, amount);
    }

    public void configureAE2Rule(String resourceId, OreProcessingExportSettings.Kind kind,
                                 boolean enabled, String amount) {
        net.minecraft.resources.ResourceLocation id = net.minecraft.resources.ResourceLocation.tryParse(resourceId);
        boolean fluid = kind == OreProcessingExportSettings.Kind.FLUID;
        boolean lightning = kind == OreProcessingExportSettings.Kind.MINED_ITEM
                && PlanetaryLightningResource.fromId(id) != null;
        if (id == null || fluid && !BuiltInRegistries.FLUID.containsKey(id)
                || !fluid && !lightning && !BuiltInRegistries.ITEM.containsKey(id)) return;
        if (ae2ExportSettings.configure(id, kind, enabled, amount)) setChanged();
    }

    public void resetAE2Count(String resourceId, boolean fluid) {
        resetAE2Count(resourceId, fluid ? OreProcessingExportSettings.Kind.FLUID
                : OreProcessingExportSettings.Kind.MINED_ITEM);
    }

    public boolean configureAllAE2Rules(boolean fluid, boolean enabled, String amount) {
        if (level == null || level.isClientSide) return false;
        MiningTargetData target = getTarget(false);
        if (target == null) return false;
        var preview = com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetaryResource.preview(
                target.planetTypeId(), level.registryAccess());
        var minedResources = new java.util.LinkedHashSet<>(preview.items());
        PlanetaryResource.lightningResources(target.definition().category()).stream()
                .map(PlanetaryLightningResource::id).forEach(minedResources::add);
        for (PlanetaryLightningResource resource : PlanetaryLightningResource.values()) {
            if (getStoredLightning(resource).signum() > 0) minedResources.add(resource.id());
        }
        java.util.Map<OreProcessingExportSettings.Kind,
                java.util.Collection<net.minecraft.resources.ResourceLocation>> resources = ae2RuleTargets(
                fluid, minedResources, inventory.itemEntries().stream()
                        .map(AbsoluteMiningInventory.ExactEntry::id).toList(),
                preview.fluids(), inventory.fluidEntries().stream()
                        .map(AbsoluteMiningInventory.ExactEntry::id).toList(),
                processedAE2Resources());
        if (!ae2ExportSettings.configureAll(resources, enabled, amount)) return false;
        setChanged();
        return true;
    }

    static java.util.Map<OreProcessingExportSettings.Kind,
            java.util.Collection<net.minecraft.resources.ResourceLocation>> ae2RuleTargets(
            boolean fluid,
            java.util.Collection<net.minecraft.resources.ResourceLocation> previewItems,
            java.util.Collection<net.minecraft.resources.ResourceLocation> storedItems,
            java.util.Collection<net.minecraft.resources.ResourceLocation> previewFluids,
            java.util.Collection<net.minecraft.resources.ResourceLocation> storedFluids,
            java.util.Collection<net.minecraft.resources.ResourceLocation> processedItems) {
        var targets = new java.util.EnumMap<OreProcessingExportSettings.Kind,
                java.util.Collection<net.minecraft.resources.ResourceLocation>>(
                OreProcessingExportSettings.Kind.class);
        if (fluid) {
            var fluidIds = new java.util.LinkedHashSet<>(previewFluids);
            fluidIds.addAll(storedFluids);
            targets.put(OreProcessingExportSettings.Kind.FLUID, fluidIds);
        } else {
            var minedIds = new java.util.LinkedHashSet<>(previewItems);
            minedIds.addAll(storedItems);
            targets.put(OreProcessingExportSettings.Kind.MINED_ITEM, minedIds);
            targets.put(OreProcessingExportSettings.Kind.PROCESSED_ITEM,
                    new java.util.LinkedHashSet<>(processedItems));
        }
        return targets;
    }

    public void resetAE2Count(String resourceId, OreProcessingExportSettings.Kind kind) {
        net.minecraft.resources.ResourceLocation id = net.minecraft.resources.ResourceLocation.tryParse(resourceId);
        if (ae2ExportSettings.reset(id, kind)) setChanged();
    }

    private void markOutputInventoryChanged() {
        setChanged();
        invalidateCapabilities();
        if (level == null || level.isClientSide) return;
        for (BlockEntity connected : MiningConnectionResolver.findOutputPorts(this)) {
            if (connected instanceof MiningItemOutputPortBlockEntity itemPort) {
                itemPort.refreshExternalStorage();
            } else if (connected instanceof MiningFluidOutputPortBlockEntity fluidPort) {
                fluidPort.refreshExternalStorage();
            }
        }
    }

    public void openGui(Player player) {
        if (player instanceof ServerPlayer serverPlayer
                && (claimLegacyOwner(player) || canUse(player))) {
            sendSnapshot(serverPlayer);
        }
    }

    public void sendSnapshot(ServerPlayer player) {
        sendSnapshot(player, 0L);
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
        String sourceId = resolveEnergySourceId(data);
        BigNumber dysonEnergy = data == null ? new BigNumber(0) : data.getStoredEnergy(sourceId);
        BigNumber externalEnergy = energy.deepCopy();
        externalEnergy.addEnergy(getExternalPortEnergy());
        com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetaryResource.ResourcePreview resources =
                com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetaryResource.preview(
                        target.planetTypeId(), level.registryAccess());
        ClientboundOpenCosmicMiningHubPacket snapshot = new ClientboundOpenCosmicMiningHubPacket(
                worldPosition.asLong(), target.planetTypeId(),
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
                 sourceId, data == null ? "" : String.join(";", data.getSphereIds()),
                 ae2ExportSettings.targetDimension(), ae2ExportSettings.targetPosition(),
                 ae2TargetConnected.test(this),
                 ae2ExportSettings.encodeRules(OreProcessingExportSettings.Kind.MINED_ITEM),
                 ae2ExportSettings.encodeRules(OreProcessingExportSettings.Kind.FLUID),
                 processedAE2ResourceIds(),
                 ae2ExportSettings.encodeRules(OreProcessingExportSettings.Kind.PROCESSED_ITEM),
                 getAE2LegacyTargetConflictCount(), requestId);
        snapshot.ae2StorageCells = ae2CellOptions.apply(this);
        snapshot.botaniaManaAvailable = BotaniaManaBridge.available();
        snapshot.botaniaManaBuffer = NumberUtils.getCompactBigNumber(manaOutputBuffer.getStored());
        populateLightningSnapshot(snapshot, target);
        String dimension = level.dimension().location().toString();
        for (ClientboundCosmicMiningHubSnapshotPartPacket part
                : CosmicMiningHubSnapshotProtocol.split(snapshot, dimension)) {
            DysonCubeProject.NETWORK.sendTo(part, player);
        }
    }

    void populateLightningSnapshot(ClientboundOpenCosmicMiningHubPacket snapshot, MiningTargetData target) {
        snapshot.resourceLightning = joinIds(PlanetaryResource.lightningResources(target.definition().category())
                .stream().map(PlanetaryLightningResource::id).toList());
        StringBuilder stored = new StringBuilder();
        for (PlanetaryLightningResource resource : PlanetaryLightningResource.values()) {
            if (!stored.isEmpty()) stored.append(';');
            stored.append(resource.id()).append(',')
                    .append(NumberUtils.getCompactBigNumber(lightningOutputBuffer.getDedicatedStored(resource)));
        }
        snapshot.lightningInventory = stored.toString();
        snapshot.legacyLightningInventory = NumberUtils.getCompactBigNumber(getLegacyStoredLightning());
    }

    private String processedAE2ResourceIds() {
        return joinIds(processedAE2Resources());
    }

    private java.util.Set<net.minecraft.resources.ResourceLocation> processedAE2Resources() {
        java.util.Set<net.minecraft.resources.ResourceLocation> ids = new java.util.LinkedHashSet<>(
                ae2ExportSettings.rules(OreProcessingExportSettings.Kind.PROCESSED_ITEM).keySet());
        for (OreProcessingHubBlockEntity processor : getConnectedProcessingHubs()) {
            for (AbsoluteMiningInventory.ExactEntry entry : processor.getProductInventory().itemEntries()) {
                ids.add(entry.id());
            }
        }
        return ids;
    }

    static String joinIds(java.util.Collection<net.minecraft.resources.ResourceLocation> ids) {
        StringBuilder encoded = new StringBuilder();
        for (net.minecraft.resources.ResourceLocation id : ids) {
            if (!encoded.isEmpty()) encoded.append(';');
            encoded.append(id);
        }
        return encoded.toString();
    }

    private static String stripFe(String display) {
        return display.endsWith(" FE") ? display.substring(0, display.length() - 3) : display;
    }

    public IItemHandler getItemHandler() { return outputItems; }
    public IItemHandler getOutputItems() { return isActiveHub() ? outputItems : null; }
    public IFluidHandler getOutputFluids() { return isActiveHub() ? outputFluids : null; }
    public AbsoluteMiningInventory getAbsoluteMiningInventory() { return inventory; }
    public BigNumber getStoredItemAmount() { return inventory.getTotalItemAmount(); }
    public BigNumber getStoredFluidAmount() { return inventory.getTotalFluidAmount(); }
    public BigNumber getStoredMana() { return manaOutputBuffer.getStored(); }
    public BigNumber getStoredLightning() { return lightningOutputBuffer.getStored(); }
    public BigNumber getStoredLightning(PlanetaryLightningResource resource) {
        return lightningOutputBuffer.getStored(resource);
    }
    public BigNumber getStoredLightningResource(PlanetaryLightningResource resource) {
        return lightningOutputBuffer.getDedicatedStored(resource);
    }
    public BigNumber getLegacyStoredLightning() {
        return lightningOutputBuffer.getLegacyStored();
    }
    public BigNumber extractLightning(PlanetaryLightningResource resource, BigNumber maximum, boolean simulate) {
        if (isRemoved() || !isActiveHub()) return new BigNumber(0);
        BigNumber extracted = lightningOutputBuffer.extract(resource, maximum, simulate);
        if (!simulate && extracted.signum() > 0) setChanged();
        return extracted;
    }
    public void refundLightning(PlanetaryLightningResource resource, long amount) {
        refundLightning(resource, BigNumber.valueOf(amount));
    }
    public void refundLightning(PlanetaryLightningResource resource, BigNumber amount) {
        if (amount == null || amount.signum() <= 0) return;
        lightningOutputBuffer.refund(resource, amount);
        setChanged();
    }
    public Object getLightningCapabilityHandler() {
        if (isRemoved() || !isActiveHub()) return null;
        if (lightningCapabilityHandler == null) {
            lightningCapabilityHandler = AE2LightningOutputBridge.createHandler(this);
        }
        return lightningCapabilityHandler;
    }
    public IBigNumberEnergyStorage getBigEnergyStorage() {
        return isActiveHub() ? bigEnergyStorage : null;
    }
    public IFNEnergyStorage getFluxEnergyStorage() {
        return isActiveHub() ? fluxEnergyStorage : null;
    }
    public IEnergyStorage getForgeEnergyStorage() {
        return isActiveHub() ? forgeEnergyStorage : null;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.saveAdditional(tag, provider);
        if (ownerUuid != null) tag.putUUID("ownerUuid", ownerUuid);
        tag.putString("dysonSphereId", dysonSphereId);
        tag.put("laserPowerBigNumber", laserPower.input().toTag());
        tag.putString("laserPowerInput", laserPower.inputText());
        tag.putBoolean("running", running);
        tag.putLong("targetIndex", targetIndex);
        tag.putLong("cycle", cycle);
        tag.putInt("selectedStarTier", selectedStarTier.level());
        if (customStarEndEarthMass != null) {
            tag.putString("customStarEndEarthMass", customStarEndEarthMass.toEngineeringString());
        }
        if (unreadableEnergy != null) tag.put("energy", unreadableEnergy.copy());
        else if (!energyMissingWithReceipt) tag.put("energy", energy.toTag());
        else tag.remove("energy");
        processingEnergyTransactions.write(tag);
        processingEnergyReservations.write(tag);
        manaOutputBuffer.write(tag, "botaniaManaBuffer");
        lightningOutputBuffer.save(tag);
        tag.put("miningInventoryAbsolute", inventory.save());
        tag.put("ae2ExportSettings", ae2ExportSettings.save());
        CompoundTag savedNode = ae2GridBridge == null ? ae2NodeData.copy() : ae2GridBridge.save();
        if (!savedNode.isEmpty()) tag.put(AE2_NODE_TAG, savedNode);
        tag.putLongArray("ae2MigratedProcessorPositions",
                ae2MigratedProcessorPositions.stream().mapToLong(Long::longValue).toArray());
        tag.putLongArray("ae2LegacyTargetConflicts",
                ae2LegacyTargetConflicts.stream().mapToLong(Long::longValue).toArray());
        tag.putLongArray("ae2LegacyEnabledConflicts",
                ae2LegacyEnabledConflicts.stream().mapToLong(Long::longValue).toArray());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.loadAdditional(tag, provider);
        processingEnergyTransactions = OreProcessingEnergyTransactions.read(tag);
        processingEnergyReservations = OreProcessingEnergyReservations.read(tag);
        ae2NodeData = tag.contains(AE2_NODE_TAG, Tag.TAG_COMPOUND)
                ? tag.getCompound(AE2_NODE_TAG).copy() : new CompoundTag();
        if (ae2GridBridge != null) ae2GridBridge.load(ae2NodeData.copy());
        ownerUuid = tag.hasUUID("ownerUuid") ? tag.getUUID("ownerUuid") : null;
        dysonSphereId = readString(tag, "dysonSphereId", "");
        if (tag.contains("laserPowerBigNumber", Tag.TAG_COMPOUND)) {
            laserPower.restore(BigNumberNbt.read(tag, "laserPowerBigNumber", BigNumber.valueOf(1L)),
                    readString(tag, "laserPowerInput", "1"));
        } else {
            try {
                laserPower.setInput(readString(tag, "laserPower", "1"));
            } catch (IllegalArgumentException ignored) {
                laserPower.setInput("1");
            }
        }
        running = !tag.contains("running", Tag.TAG_BYTE) || tag.getBoolean("running");
        targetIndex = readLong(tag, "targetIndex", 0L);
        cycle = readLong(tag, "cycle", 0L);
        selectedStarTier = MiningStarTier.byLevel(readInt(tag, "selectedStarTier", 1));
        customStarEndEarthMass = null;
        if (tag.contains("customStarEndEarthMass", Tag.TAG_STRING)) {
            try {
                customStarEndEarthMass = MiningStarTier.STAR_END.parseCustomEarthMass(
                        tag.getString("customStarEndEarthMass"));
            } catch (IllegalArgumentException ignored) {
                customStarEndEarthMass = null;
            }
        }
        unreadableEnergy = null;
        energyMissingWithReceipt = !tag.contains("energy")
                && (tag.contains(OreProcessingEnergyTransactions.NBT_KEY)
                || tag.contains(OreProcessingEnergyReservations.NBT_KEY));
        energy = new BigNumber(0);
        if (tag.contains("energy")) {
            try {
                energy = BigNumberNbt.readStrict(tag.get("energy"));
            } catch (RuntimeException malformed) {
                unreadableEnergy = tag.get("energy").copy();
            }
        }
        manaOutputBuffer.read(tag, "botaniaManaBuffer");
        lightningOutputBuffer.load(tag);
        try {
            ae2ExportSettings.load(readCompound(tag, "ae2ExportSettings"));
        } catch (RuntimeException exception) {
            LOAD_LOGGER.warn("Ignoring malformed AE export settings for cosmic mining hub at {}",
                    worldPosition, exception);
            ae2ExportSettings.clear();
        }
        ae2MigratedProcessorPositions.clear();
        for (long position : readLongArray(tag, "ae2MigratedProcessorPositions")) {
            ae2MigratedProcessorPositions.add(position);
        }
        ae2LegacyTargetConflicts.clear();
        for (long position : readLongArray(tag, "ae2LegacyTargetConflicts")) {
            ae2LegacyTargetConflicts.add(position);
        }
        ae2LegacyEnabledConflicts.clear();
        for (long position : readLongArray(tag, "ae2LegacyEnabledConflicts")) {
            ae2LegacyEnabledConflicts.add(position);
        }
        if (energy.isImmutable()) energy = energy.deepCopy();
        try {
            if (tag.contains("miningInventoryAbsolute", Tag.TAG_COMPOUND)) {
                inventory.load(tag.getCompound("miningInventoryAbsolute"));
            } else if (tag.contains("miningInventoryBigNumber", Tag.TAG_COMPOUND)) {
                inventory.loadLegacyBigNumber(tag.getCompound("miningInventoryBigNumber"));
            } else {
                ItemStackHandler legacyItems = new ItemStackHandler(9);
                if (tag.contains("inventory", Tag.TAG_COMPOUND)) {
                    legacyItems.deserializeNBT(provider, tag.getCompound("inventory"));
                }
                inventory.migrateLegacyItems(legacyItems);
                if (tag.contains("fluid", Tag.TAG_COMPOUND)) {
                    net.neoforged.neoforge.fluids.capability.templates.FluidTank legacyFluid =
                            new net.neoforged.neoforge.fluids.capability.templates.FluidTank(10_000);
                    legacyFluid.readFromNBT(provider, tag.getCompound("fluid"));
                    inventory.migrateLegacyFluid(legacyFluid.getFluid());
                }
            }
        } catch (RuntimeException exception) {
            LOAD_LOGGER.warn("Ignoring malformed inventory NBT for cosmic mining hub at {}",
                    worldPosition, exception);
        }
    }

    private static String readString(CompoundTag tag, String key, String fallback) {
        return tag.contains(key, Tag.TAG_STRING) ? tag.getString(key) : fallback;
    }

    private static int readInt(CompoundTag tag, String key, int fallback) {
        return tag.contains(key, Tag.TAG_INT) ? tag.getInt(key) : fallback;
    }

    private static long readLong(CompoundTag tag, String key, long fallback) {
        return tag.contains(key, Tag.TAG_LONG) ? tag.getLong(key) : fallback;
    }

    private static long[] readLongArray(CompoundTag tag, String key) {
        return tag.contains(key, Tag.TAG_LONG_ARRAY) ? tag.getLongArray(key) : new long[0];
    }

    private static CompoundTag readCompound(CompoundTag tag, String key) {
        return tag.contains(key, Tag.TAG_COMPOUND) ? tag.getCompound(key) : new CompoundTag();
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

    boolean canPreviewProcessing(Player player) {
        return player != null && ownerUuid != null
                && FTBTeamsHubAccess.canAccess(player, ownerUuid) && isRegisteredActiveHub();
    }

    public boolean hasOwner(UUID ownerUuid) {
        return ownerUuid != null && ownerUuid.equals(this.ownerUuid);
    }

    public UUID ownerUuid() {
        return ownerUuid;
    }

    /** Claims an ownerless legacy hub for the player who owns a connected processor. */
    public boolean claimOrMatchOwner(UUID ownerUuid) {
        if (ownerUuid == null) return false;
        if (this.ownerUuid == null) {
            setOwner(ownerUuid);
            return true;
        }
        return hasOwner(ownerUuid);
    }

    public boolean isActiveHub() {
        if (level == null || level.isClientSide || ownerUuid == null) return false;
        HubOwnershipSavedData ownership = HubOwnershipSavedData.get(level);
        return ownership != null && ownership.claim(HUB_TYPE, ownerUuid, level.dimension(), worldPosition);
    }

    boolean isRegisteredActiveHub() {
        if (level == null || level.isClientSide || ownerUuid == null) return false;
        HubOwnershipSavedData ownership = HubOwnershipSavedData.getExisting(level);
        return ownership != null && ownership.isActive(HUB_TYPE, ownerUuid, level.dimension(), worldPosition);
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

    public void setEnergySource(String sourceId) {
        if (level == null || level.isClientSide || sourceId == null) return;
        DysonSphereProgressSavedData data = DysonSphereProgressSavedData.get(level);
        if (data == null || !data.getSpheres().containsKey(sourceId)) return;
        if (!sourceId.equals(dysonSphereId)) {
            dysonSphereId = sourceId;
            setChanged();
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

    private String resolveEnergySourceId(DysonSphereProgressSavedData data) {
        if (data == null) return "";
        String resolved = resolveEnergySourceId(dysonSphereId, ownerUuid, data);
        if (!resolved.equals(dysonSphereId)) {
            dysonSphereId = resolved;
            setChanged();
        }
        return resolved;
    }

    static String resolveEnergySourceId(String configuredSphereId, UUID ownerUuid,
                                        DysonSphereProgressSavedData data) {
        if (data == null) return "";
        String configured = configuredSphereId == null ? "" : configuredSphereId;
        if (configured.isEmpty() && ownerUuid != null
                && data.getSpheres().containsKey(ownerUuid.toString())) {
            configured = ownerUuid.toString();
        }
        return data.resolveSphereId(configured);
    }

    private final class MiningBigEnergyStorage implements IBigNumberEnergyStorage {
        @Override public BigNumber receiveEnergy(BigNumber maximum, boolean simulate) {
            if (!energyAvailableForProcessing() || maximum == null || maximum.signum() <= 0) return new BigNumber(0);
            BigNumber accepted = maximum.deepCopy();
            if (!simulate) { energy.addEnergy(accepted.deepCopy()); setChanged(); }
            return accepted;
        }
        @Override public BigNumber extractEnergy(BigNumber maximum, boolean simulate) { return new BigNumber(0); }
        @Override public BigNumber getEnergyStored() { return energy.deepCopy(); }
        @Override public boolean canExtract() { return false; }
        @Override public boolean canReceive() { return energyAvailableForProcessing(); }
    }

    private final class MiningFluxEnergyStorage implements IFNEnergyStorage {
        @Override public long receiveEnergyL(long maximum, boolean simulate) {
            if (!energyAvailableForProcessing() || maximum <= 0) return 0;
            if (!simulate) { energy.addEnergy(maximum); setChanged(); }
            return maximum;
        }
        @Override public long extractEnergyL(long maximum, boolean simulate) { return 0; }
        @Override public long getEnergyStoredL() { return energy.getEnergyStoredLong(); }
        @Override public long getMaxEnergyStoredL() { return Long.MAX_VALUE; }
        @Override public boolean canExtract() { return false; }
        @Override public boolean canReceive() { return energyAvailableForProcessing(); }
    }

    private final class MiningForgeEnergyStorage implements IEnergyStorage {
        @Override public int receiveEnergy(int maximum, boolean simulate) {
            if (!energyAvailableForProcessing() || maximum <= 0) return 0;
            if (!simulate) { energy.addEnergy(maximum); setChanged(); }
            return maximum;
        }
        @Override public int extractEnergy(int maximum, boolean simulate) { return 0; }
        @Override public int getEnergyStored() { return (int) Math.min(Integer.MAX_VALUE, energy.getEnergyStoredLong()); }
        @Override public int getMaxEnergyStored() { return Integer.MAX_VALUE; }
        @Override public boolean canExtract() { return false; }
        @Override public boolean canReceive() { return energyAvailableForProcessing(); }
    }

    private boolean energyAvailableForProcessing() {
        return unreadableEnergy == null && !energyMissingWithReceipt;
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

