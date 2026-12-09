package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.OverhaulContent;
import com.gugugaga233.dysoncubeprojectaddon.bridge.OriginalRayReceiverBridge;
import com.gugugaga233.dysoncubeprojectaddon.util.NumberUtils;
import com.gugugaga233.dysoncubeprojectaddon.util.BigNumberEnergyBuffer;
import com.gugugaga233.dysoncubeprojectaddon.util.BigNumberEnergyTransfer;
import com.gugugaga233.dysoncubeprojectaddon.util.RayReceiverEnergySource;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonSphereProgressSavedData;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonSphereStructure;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import sonar.fluxnetworks.api.FluxCapabilities;
import sonar.fluxnetworks.api.energy.BigNumber;
import sonar.fluxnetworks.api.energy.IBigNumberEnergyStorage;
import sonar.fluxnetworks.api.energy.IFNEnergyStorage;

public class BigNumberEnergyOutputPortBlockEntity extends BlockEntity {
    private final IBigNumberEnergyStorage bigEnergyStorage = new OutputBigEnergyStorage();
    private final IFNEnergyStorage fluxEnergyStorage = new OutputFluxEnergyStorage();
    private final IEnergyStorage forgeEnergyStorage = new OutputForgeEnergyStorage();
    private final BigNumberEnergyBuffer energyBuffer = new BigNumberEnergyBuffer(this::setChanged);
    private String lastDiagnosticHubSourceIdentity;
    private BigNumber lastSuccessfulTransfer = new BigNumber(0);
    private Direction lastSuccessfulTransferSide;
    private long lastSuccessfulTransferTick = -1L;
    private final PassiveExtractionHistory passiveExtractionHistory = new PassiveExtractionHistory();
    private boolean pushingToNeighbor;
    private int nextOutputDirection;

    public BigNumberEnergyOutputPortBlockEntity(BlockPos pos, BlockState state) {
        this(OverhaulContent.getBigNumberEnergyOutputPortBEType(), pos, state);
    }

    BigNumberEnergyOutputPortBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public IBigNumberEnergyStorage getBigEnergyStorage() {
        return bigEnergyStorage;
    }

    public IFNEnergyStorage getFluxEnergyStorage() {
        return fluxEnergyStorage;
    }

    public IEnergyStorage getForgeEnergyStorage() {
        return forgeEnergyStorage;
    }

    public boolean isHubConnected() {
        return findHub() != null;
    }

    public boolean isBigNumberNetworkConnected() {
        if (level == null) return false;
        for (Direction direction : Direction.values()) {
            BlockPos targetPos = worldPosition.relative(direction);
            BlockEntity targetEntity = level.getBlockEntity(targetPos);
            if (isEnergySourceBlock(targetPos, targetEntity) || targetEntity instanceof BigNumberEnergyOutputPortBlockEntity) {
                continue;
            }
            IBigNumberEnergyStorage target = level.getCapability(FluxCapabilities.BIG_NUMBER_BLOCK,
                    targetPos, level.getBlockState(targetPos), targetEntity, direction.getOpposite());
            if (target != null && target.canReceive()) return true;
        }
        return false;
    }

    public boolean isEnergySourceConnected() {
        if (level == null) return false;
        return !energyBuffer.getEnergyStored().isEmpty() || findHub() != null || findRayReceiverStorage() != null;
    }

    public void tick() {
        if (level == null || level.isClientSide) return;
        if (getStoredEnergy().isEmpty()) return;
        Direction[] directions = Direction.values();
        int firstDirection = nextOutputDirection;
        for (int offset = 0; offset < directions.length; offset++) {
            Direction direction = directions[(firstDirection + offset) % directions.length];
            BlockPos targetPos = worldPosition.relative(direction);
            BlockEntity targetEntity = level.getBlockEntity(targetPos);
            if (isEnergySourceBlock(targetPos, targetEntity) || targetEntity instanceof BigNumberEnergyOutputPortBlockEntity) {
                continue;
            }
            BlockState targetState = level.getBlockState(targetPos);
            Direction targetSide = direction.getOpposite();
            IBigNumberEnergyStorage target = level.getCapability(FluxCapabilities.BIG_NUMBER_BLOCK,
                    targetPos, targetState, targetEntity, targetSide);
            IFNEnergyStorage fluxTarget = level.getCapability(FluxCapabilities.BLOCK,
                    targetPos, targetState, targetEntity, targetSide);
            IEnergyStorage forgeTarget = level.getCapability(Capabilities.EnergyStorage.BLOCK,
                    targetPos, targetState, targetEntity, targetSide);
            BigNumber received;
            pushingToNeighbor = true;
            try {
                List<RayReceiverEnergySource.Source> transferSources = new ArrayList<>();
                transferSources.add(new RayReceiverEnergySource.Source("buffer", energyBuffer,
                        amount -> energyBuffer.receiveEnergy(amount, false)));
                for (EnergySource source : energySources()) {
                    transferSources.add(new RayReceiverEnergySource.Source(source.key(), source.storage(),
                            source.refund() == null ? amount -> energyBuffer.receiveEnergy(amount, false)
                                    : source.refund()));
                }
                received = RayReceiverEnergySource.push(transferSources, target, fluxTarget, forgeTarget,
                        Long.MAX_VALUE);
            } finally {
                pushingToNeighbor = false;
            }
            if (!received.isEmpty()) {
                lastSuccessfulTransfer = received.deepCopy();
                lastSuccessfulTransferSide = direction;
                lastSuccessfulTransferTick = level.getGameTime();
                nextOutputDirection = (direction.ordinal() + 1) % directions.length;
            }
        }
    }

    public String getEnergyDisplay() {
        return formatEnergyDisplay(getStoredEnergy());
    }

    public Component getEnergySourceDiagnostics() {
        long ticksAgo = lastSuccessfulTransferTick < 0 || level == null
                ? -1L : Math.max(0L, level.getGameTime() - lastSuccessfulTransferTick);
        long passiveExtractionTicksAgo = passiveExtractionHistory.tick < 0 || level == null
                ? -1L : Math.max(0L, level.getGameTime() - passiveExtractionHistory.tick);
        BigNumber hubReported = getHubReportedEnergy();
        return energySourceDiagnostics(energyBuffer.getEnergyStored(), hubReported,
                getHubDiagnosticProbe(), getRayReceiverReportedEnergy(), getRayReceiverAvailableEnergy(),
                lastSuccessfulTransfer, lastSuccessfulTransferSide, ticksAgo,
                getDiagnosticHubSourceIdentity(), passiveExtractionHistory.amount, passiveExtractionTicksAgo,
                passiveExtractionHistory.sourceIdentity);
    }

    static Component energySourceDiagnostics(BigNumber buffer, BigNumber hubReported, BigNumber hubProbe,
                                             BigNumber rayReported, BigNumber rayProbe, BigNumber lastOutput,
                                             Direction side, long ticksAgo, String hubSourceIdentity,
                                             BigNumber passiveExtraction, long passiveExtractionTicksAgo,
                                             String passiveSourceIdentity) {
        Component sideText = side == null
                ? Component.translatable("message.dysoncubeproject.bignumber_energy_output_port.none")
                : Component.translatable("direction." + side.getName());
        Component age = ticksAgo < 0
                ? Component.translatable("message.dysoncubeproject.bignumber_energy_output_port.never")
                : Component.literal(Long.toString(ticksAgo));
        var diagnostic = Component.translatable(
                "message.dysoncubeproject.bignumber_energy_output_port.energy_diagnostics",
                formatEnergyDisplay(buffer), formatEnergyDisplay(hubReported), formatEnergyDisplay(hubProbe),
                formatEnergyDisplay(rayReported), formatEnergyDisplay(rayProbe),
                formatEnergyDisplay(lastOutput), sideText, age);
        String passiveAge = passiveExtraction.isEmpty()
                ? "never" : passiveExtractionTicksAgo < 0 ? "unknown" : passiveExtractionTicksAgo + "t";
        return diagnostic.append(Component.literal(" | hub=" + hubSourceIdentity
                + " | passiveExtract=" + formatEnergyDisplay(passiveExtraction)
                + " FE@" + passiveAge + " | passiveHub=" + passiveSourceIdentity));
    }

    static String formatEnergyDisplay(BigNumber energy) {
        return NumberUtils.getCompactBigNumber(energy);
    }

    private BigNumber getStoredEnergy() {
        if (isRemoved()) return new BigNumber(0);
        BigNumber stored = energyBuffer.getEnergyStored();
        for (EnergySource source : energySources()) {
            stored.addEnergy(probeAvailableEnergy(source.storage(),
                    source.storage().getEnergyStored(), new BigNumber(0)));
        }
        return stored;
    }

    private BigNumber getHubReportedEnergy() {
        BigNumber reported = new BigNumber(0);
        for (EnergySource source : energySources()) {
            if (source.hub()) reported.addEnergy(source.storage().getEnergyStored());
        }
        return reported;
    }

    private BigNumber getHubDiagnosticProbe() {
        BigNumber available = new BigNumber(0);
        for (EnergySource source : energySources()) {
            if (source.hub()) available.addEnergy(probeAvailableEnergy(source.storage(),
                    source.storage().getEnergyStored(), new BigNumber(0)));
        }
        return available;
    }

    private BigNumber getRayReceiverAvailableEnergy() {
        BigNumber available = new BigNumber(0);
        for (EnergySource source : energySources()) {
            if (!source.hub()) available.addEnergy(probeAvailableEnergy(source.storage(),
                    source.storage().getEnergyStored(), new BigNumber(0)));
        }
        return available;
    }

    static BigNumber probeAvailableEnergy(IBigNumberEnergyStorage source, BigNumber reported, BigNumber fallback) {
        if (source == null) return new BigNumber(0);
        BigNumber maximum = reported == null || reported.signum() <= 0 ? fallback : reported;
        if (maximum == null || maximum.signum() <= 0) maximum = BigNumber.valueOf(Long.MAX_VALUE);
        return BigNumberEnergyTransfer.available(source, maximum);
    }

    private BigNumber extractEnergy(BigNumber maximum, boolean simulate) {
        if (maximum == null || maximum.signum() <= 0 || isRemoved()) return new BigNumber(0);
        List<EnergySource> sources = energySources();
        LinkedHashSet<String> contributors = new LinkedHashSet<>();
        BigNumber remaining = maximum.deepCopy();
        BigNumber extracted = energyBuffer.extractEnergy(remaining, simulate);
        if (extracted.signum() > 0) contributors.add("buffer");
        remaining.subtract(extracted.deepCopy());
        for (EnergySource source : sources) {
            if (remaining.signum() <= 0) break;
            BigNumber received = source.storage().extractEnergy(remaining.deepCopy(), simulate);
            if (received == null || received.signum() <= 0) continue;
            extracted.addEnergy(remaining.quote(received));
            contributors.add(source.diagnosticIdentity());
            remaining = maximum.deepCopy().subtract(extracted.deepCopy());
        }
        passiveExtractionHistory.record(extracted, simulate, pushingToNeighbor,
                level == null ? -1L : level.getGameTime(),
                contributors.isEmpty() ? "none" : String.join(";", contributors));
        return extracted;
    }

    private String getHubSourceIdentity() {
        List<String> identities = new ArrayList<>();
        for (EnergySource source : energySources()) {
            if (source.hub()) identities.add(source.diagnosticIdentity());
        }
        return identities.isEmpty() ? "none" : String.join(";", identities);
    }

    private String getDiagnosticHubSourceIdentity() {
        String current = getHubSourceIdentity();
        String previous = lastDiagnosticHubSourceIdentity;
        lastDiagnosticHubSourceIdentity = current;
        return previous == null || previous.equals(current) ? current : previous + "->" + current;
    }

    static final class PassiveExtractionHistory {
        BigNumber amount = new BigNumber(0);
        long tick = -1L;
        String sourceIdentity = "none";

        void record(BigNumber extracted, boolean simulate, boolean pushing, long gameTime, String source) {
            if (simulate || pushing || extracted == null || extracted.signum() <= 0) return;
            amount = extracted.deepCopy();
            tick = gameTime;
            sourceIdentity = source;
        }
    }

    private boolean isEnergySourceBlock(BlockPos pos, BlockEntity blockEntity) {
        return blockEntity instanceof DysonHubBlockEntity || OriginalRayReceiverBridge.find(level, pos) != null;
    }

    @org.jetbrains.annotations.Nullable
    private IBigNumberEnergyStorage findRayReceiverStorage() {
        for (EnergySource source : energySources()) {
            if (!source.hub()) return source.storage();
        }
        return null;
    }

    record EnergySource(Object key, String diagnosticIdentity, IBigNumberEnergyStorage storage, boolean hub,
                        Consumer<BigNumber> refund) {
        EnergySource(Object key, String diagnosticIdentity, IBigNumberEnergyStorage storage, boolean hub) {
            this(key, diagnosticIdentity, storage, hub, null);
        }
    }

    List<EnergySource> adjacentEnergySources() {
        List<EnergySource> sources = new ArrayList<>();
        if (level == null) return sources;
        for (Direction direction : Direction.values()) {
            BlockPos sourcePos = worldPosition.relative(direction);
            if (!level.hasChunkAt(sourcePos)) continue;
            if (level.getBlockEntity(sourcePos) instanceof DysonHubBlockEntity hub && !hub.isRemoved()) {
                IBigNumberEnergyStorage storage = hub.getBigEnergyStorage();
                if (storage != null) {
                    String sourceId = hub.getEnergySourceId();
                    DysonSphereProgressSavedData data = hub.energyData();
                    DysonSphereStructure sphere = data == null ? null : data.getSpheres().get(sourceId);
                    RayReceiverEnergySource.Source bound = sphere == null ? null
                            : RayReceiverEnergySource.sphereSource("hub/" + sourceId, storage, sphere,
                                    data::setDirty, () -> !hub.isRemoved() && hub.isActiveHub()
                                            && sourceId.equals(hub.getEnergySourceId())
                                            && data.getSpheres().get(sourceId) == sphere);
                    sources.add(new EnergySource("hub/" + sourceId,
                            level.dimension().location() + "@" + sourcePos.toShortString() + "/" + sourceId,
                            bound == null ? storage : bound.storage(), true,
                            bound == null ? null : bound.refund()));
                }
            }
        }
        for (Direction direction : Direction.values()) {
            BlockPos sourcePos = worldPosition.relative(direction);
            OriginalRayReceiverBridge receiver = OriginalRayReceiverBridge.find(level, sourcePos);
            if (receiver == null) continue;
            for (RayReceiverEnergySource.Source source : receiver.dcpAddon$getOutputSources(direction.getOpposite())) {
                sources.add(new EnergySource(source.key(),
                        "ray@" + level.dimension().location() + "@" + sourcePos.toShortString(),
                        source.storage(), false, source.refund()));
            }
        }
        return sources;
    }

    private List<EnergySource> energySources() {
        LinkedHashMap<Object, EnergySource> sources = new LinkedHashMap<>();
        IdentityHashMap<IBigNumberEnergyStorage, Boolean> storages = new IdentityHashMap<>();
        for (EnergySource source : adjacentEnergySources()) {
            if (source.storage() == null || !source.storage().canExtract()
                    || sources.containsKey(source.key()) || storages.containsKey(source.storage())) continue;
            sources.put(source.key(), source);
            storages.put(source.storage(), Boolean.TRUE);
        }
        return List.copyOf(sources.values());
    }

    @org.jetbrains.annotations.Nullable
    private DysonHubBlockEntity findHub() {
        if (level == null) return null;
        for (Direction direction : Direction.values()) {
            if (level.getBlockEntity(worldPosition.relative(direction)) instanceof DysonHubBlockEntity hub
                    && !hub.isRemoved() && hub.isActiveHub()) {
                return hub;
            }
        }
        return null;
    }

    private final class OutputFluxEnergyStorage implements IFNEnergyStorage {
        @Override
        public long receiveEnergyL(long maximum, boolean simulate) {
            if (maximum <= 0 || isRemoved()) return 0;
            return energyBuffer.receiveEnergy(BigNumber.valueOf(maximum), simulate).getEnergyStoredLong();
        }

        @Override
        public long extractEnergyL(long maximum, boolean simulate) {
            if (maximum <= 0) return 0;
            return BigNumberEnergyOutputPortBlockEntity.this
                    .extractEnergy(BigNumber.valueOf(maximum), simulate)
                    .getEnergyStoredLong();
        }

        @Override public long getEnergyStoredL() { return getStoredEnergy().getEnergyStoredLong(); }
        @Override public long getMaxEnergyStoredL() { return Long.MAX_VALUE; }
        @Override public boolean canExtract() { return !isRemoved(); }
        @Override public boolean canReceive() { return !isRemoved(); }
    }

    private final class OutputForgeEnergyStorage implements IEnergyStorage {
        @Override
        public int receiveEnergy(int maximum, boolean simulate) {
            if (maximum <= 0 || isRemoved()) return 0;
            return (int) Math.min(Integer.MAX_VALUE,
                    energyBuffer.receiveEnergy(BigNumber.valueOf(maximum), simulate).getEnergyStoredLong());
        }

        @Override
        public int extractEnergy(int maximum, boolean simulate) {
            if (maximum <= 0) return 0;
            return (int) Math.min(Integer.MAX_VALUE,
                    BigNumberEnergyOutputPortBlockEntity.this
                            .extractEnergy(BigNumber.valueOf(maximum), simulate)
                            .getEnergyStoredLong());
        }

        @Override
        public int getEnergyStored() {
            return (int) Math.min(Integer.MAX_VALUE, getStoredEnergy().getEnergyStoredLong());
        }

        @Override public int getMaxEnergyStored() { return Integer.MAX_VALUE; }
        @Override public boolean canExtract() { return !isRemoved(); }
        @Override public boolean canReceive() { return !isRemoved(); }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.saveAdditional(tag, provider);
        energyBuffer.save(tag, "EnergyBuffer");
        tag.remove("LightningOutputMode");
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.loadAdditional(tag, provider);
        energyBuffer.load(tag, "EnergyBuffer");
    }

    private final class OutputBigEnergyStorage implements IBigNumberEnergyStorage {
        @Override public BigNumber receiveEnergy(BigNumber maximum, boolean simulate) {
            return isRemoved() ? new BigNumber(0) : energyBuffer.receiveEnergy(maximum, simulate);
        }

        @Override public BigNumber extractEnergy(BigNumber maximum, boolean simulate) {
            return BigNumberEnergyOutputPortBlockEntity.this.extractEnergy(maximum, simulate);
        }

        @Override public BigNumber getEnergyStored() { return BigNumberEnergyOutputPortBlockEntity.this.getStoredEnergy(); }
        @Override public boolean canExtract() { return !isRemoved(); }
        @Override public boolean canReceive() { return !isRemoved(); }
    }

    private BigNumber getRayReceiverReportedEnergy() {
        BigNumber reported = new BigNumber(0);
        for (EnergySource source : energySources()) {
            if (!source.hub()) reported.addEnergy(source.storage().getEnergyStored());
        }
        return reported;
    }
}

