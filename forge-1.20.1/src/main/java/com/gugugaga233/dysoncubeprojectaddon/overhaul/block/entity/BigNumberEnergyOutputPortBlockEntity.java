package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import com.gugugaga233.dysoncubeprojectaddon.DCPFluxCapabilities;
import com.gugugaga233.dysoncubeprojectaddon.block.tile.RayReceiverBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.bridge.OriginalRayReceiverBridge;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.OverhaulContent;
import com.gugugaga233.dysoncubeprojectaddon.util.BigNumberEnergyBuffer;
import com.gugugaga233.dysoncubeprojectaddon.util.NumberUtils;
import com.gugugaga233.dysoncubeprojectaddon.util.RayReceiverEnergy;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonSphereProgressSavedData;
import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.energy.IEnergyStorage;
import org.slf4j.Logger;
import sonar.fluxnetworks.api.FluxCapabilities;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.BigNumber;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.IBigNumberEnergyStorage;
import sonar.fluxnetworks.api.energy.IFNEnergyStorage;

public class BigNumberEnergyOutputPortBlockEntity extends BlockEntity {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Direction[] OUTPUT_DIRECTIONS = Direction.values();
    private static final long FAILURE_RETRY_TICKS = 200L;
    private static final String ENERGY_BUFFER_TAG = "EnergyBuffer";
    private final BigNumberEnergyBuffer buffer = new BigNumberEnergyBuffer(this::setChanged);
    private final IBigNumberEnergyStorage bigEnergyStorage = new OutputBigEnergyStorage();
    private final IFNEnergyStorage fluxEnergyStorage = new OutputFluxEnergyStorage();
    private final IEnergyStorage forgeEnergyStorage = new OutputForgeEnergyStorage();
    private int nextOutputDirection;
    private boolean pushingToNeighbor;
    private final long[] nextOutputAttempt = new long[OUTPUT_DIRECTIONS.length];
    private String observedSource = "-";
    private BigNumber lastOutput = new BigNumber(0L);
    private Direction lastOutputSide;
    private long lastOutputTick = -1L;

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
            if (!level.hasChunkAt(targetPos)) continue;
            BlockEntity targetEntity = level.getBlockEntity(targetPos);
            IBigNumberEnergyStorage target = !isOutputTarget(targetEntity) ? null
                    : targetEntity.getCapability(DCPFluxCapabilities.BIG_NUMBER_ENERGY,
                            direction.getOpposite()).orElse(null);
            if (target != null && target.canReceive()) return true;
        }
        return false;
    }

    public void tick() {
        if (level == null || level.isClientSide || isRemoved() || pushingToNeighbor) return;
        DysonHubBlockEntity hub = findHub();
        List<RayReceiverEnergy> rays = findRayReceivers();
        if (hub == null && buffer.isEmpty() && rays.isEmpty()) return;
        DysonSphereProgressSavedData data = hub == null ? null : DysonSphereProgressSavedData.get(level);
        Consumer<BigNumber> recordHubOutput = hub == null ? null : hub::recordEnergyOutput;
        long tick = level.getGameTime();
        for (int offset = 0; offset < OUTPUT_DIRECTIONS.length; offset++) {
            int index = (nextOutputDirection + offset) % OUTPUT_DIRECTIONS.length;
            if (tick < nextOutputAttempt[index]) continue;
            Direction direction = OUTPUT_DIRECTIONS[index];
            BlockPos targetPos = worldPosition.relative(direction);
            if (!level.hasChunkAt(targetPos)) continue;
            BlockEntity targetEntity = level.getBlockEntity(targetPos);
            if (!isOutputTarget(targetEntity)) continue;
            Direction side = direction.getOpposite();
            pushingToNeighbor = true;
            try {
                var big = targetEntity.getCapability(DCPFluxCapabilities.BIG_NUMBER_ENERGY, side).orElse(null);
                var flux = targetEntity.getCapability(FluxCapabilities.FN_ENERGY_STORAGE, side).orElse(null);
                var forge = targetEntity.getCapability(ForgeCapabilities.ENERGY, side).orElse(null);
                BigNumber received = pushTo(data, big, flux, forge, recordHubOutput, rays);
                if (received.signum() <= 0) continue;
                recordOutput(received, direction);
                nextOutputDirection = (index + 1) % OUTPUT_DIRECTIONS.length;
                return;
            } catch (RuntimeException failure) {
                nextOutputAttempt[index] = tick + FAILURE_RETRY_TICKS;
                LOGGER.error("Energy output failed at {} towards {}", worldPosition, direction, failure);
                nextOutputDirection = (index + 1) % OUTPUT_DIRECTIONS.length;
                return;
            } finally {
                pushingToNeighbor = false;
            }
        }
    }

    BigNumber pushTo(DysonSphereProgressSavedData data, IBigNumberEnergyStorage big,
                     IFNEnergyStorage flux, IEnergyStorage forge, Consumer<BigNumber> recordHubOutput) {
        return pushTo(data, big, flux, forge, recordHubOutput, List.of());
    }

    BigNumber pushTo(DysonSphereProgressSavedData data, IBigNumberEnergyStorage big,
                     IFNEnergyStorage flux, IEnergyStorage forge, Consumer<BigNumber> recordHubOutput,
                     List<RayReceiverEnergy> rays) {
        OutputReceiver target = outputReceiver(big, flux, forge);
        if (target == null) return new BigNumber(0L);
        BigNumber received = buffer.push(target.maximum(), target.receive());
        if (received.signum() > 0) {
            observedSource = "buffer";
            return received;
        }
        if (data != null) {
            received = data.pushStoredEnergy(target.maximum(), target.receive());
            if (received.signum() > 0) {
                observedSource = "hub";
                if (recordHubOutput != null) recordHubOutput.accept(received);
                return received;
            }
        }
        for (RayReceiverEnergy ray : rays) {
            received = ray.buffer().push(target.maximum(), target.receive());
            if (received.signum() > 0) {
                observedSource = "ray";
                return received;
            }
        }
        return received;
    }

    private static OutputReceiver outputReceiver(IBigNumberEnergyStorage big, IFNEnergyStorage flux,
                                                  IEnergyStorage forge) {
        if (big != null && big.canReceive()) {
            return new OutputReceiver(null, big::receiveEnergy);
        }
        if (flux != null && flux.canReceive()) {
            return new OutputReceiver(BigNumber.valueOf(Long.MAX_VALUE), (offered, simulate) ->
                    BigNumber.valueOf(flux.receiveEnergyL(offered.getEnergyStoredLong(), simulate)));
        }
        if (forge != null && forge.canReceive()) {
            return new OutputReceiver(BigNumber.valueOf(Integer.MAX_VALUE), (offered, simulate) ->
                    BigNumber.valueOf(forge.receiveEnergy((int) offered.getEnergyStoredLong(), simulate)));
        }
        return null;
    }

    private record OutputReceiver(BigNumber maximum, BiFunction<BigNumber, Boolean, BigNumber> receive) {
    }

    public String getEnergyDisplay() {
        return NumberUtils.getCompactBigNumber(getStoredEnergy());
    }

    public Component getEnergyDiagnostics() {
        if (level == null) return Component.empty();
        BigNumber rays = new BigNumber(0L);
        for (RayReceiverEnergy ray : findRayReceivers()) rays.addEnergy(ray.getEnergyStored());
        BigNumber hub = hubEnergy(findHub());
        return Component.translatable("message.dysoncubeproject.bignumber_energy_output_port.diagnostics",
                NumberUtils.getCompactBigNumber(buffer.balance()), NumberUtils.getCompactBigNumber(hub),
                NumberUtils.getCompactBigNumber(rays), observedSource, NumberUtils.getCompactBigNumber(lastOutput),
                lastOutputSide == null ? "-" : lastOutputSide.getName(),
                lastOutputTick < 0 ? "-" : Long.toString(Math.max(0L, level.getGameTime() - lastOutputTick)));
    }

    private void recordOutput(BigNumber amount, Direction side) {
        if (level == null || amount.signum() <= 0) return;
        lastOutput = amount.deepCopy();
        lastOutputSide = side;
        lastOutputTick = level.getGameTime();
    }

    private BigNumber hubEnergy(DysonHubBlockEntity hub) {
        DysonSphereProgressSavedData data = hub == null ? null : DysonSphereProgressSavedData.get(level);
        return data == null ? new BigNumber(0L) : data.getStoredEnergy();
    }

    private BigNumber getStoredEnergy() {
        if (isRemoved()) return new BigNumber(0L);
        BigNumber stored = buffer.balance();
        stored.addEnergy(hubEnergy(findHub()));
        for (RayReceiverEnergy ray : findRayReceivers()) stored.addEnergy(ray.getEnergyStored());
        return stored;
    }

    private BigNumber extractEnergy(BigNumber maximum, boolean simulate) {
        if (isRemoved() || pushingToNeighbor) return new BigNumber(0L);
        BigNumber extracted = buffer.extract(maximum, simulate);
        String source = "buffer";
        DysonHubBlockEntity hub = findHub();
        if (extracted.isZero() && hub != null) {
            extracted = hub.getBigEnergyStorage().extractEnergy(maximum, simulate);
            source = "hub";
        }
        if (extracted.isZero()) {
            for (RayReceiverEnergy ray : findRayReceivers()) {
                extracted = ray.extractEnergy(maximum, simulate);
                if (!extracted.isZero()) {
                    source = "ray";
                    break;
                }
            }
        }
        if (!simulate && extracted.signum() > 0) {
            observedSource = source;
            recordOutput(extracted, null);
        }
        return extracted;
    }

    private BigNumber receiveEnergy(BigNumber amount, boolean simulate) {
        return isRemoved() || pushingToNeighbor || level != null && level.isClientSide
                ? new BigNumber(0L) : buffer.receive(amount, simulate);
    }

    private static boolean isOutputTarget(BlockEntity entity) {
        return entity != null && !entity.isRemoved()
                && !(entity instanceof DysonHubBlockEntity)
                && !(entity instanceof BigNumberEnergyOutputPortBlockEntity)
                && !(entity instanceof RayReceiverBlockEntity)
                && !(entity instanceof OriginalRayReceiverBridge);
    }

    private List<RayReceiverEnergy> findRayReceivers() {
        if (level == null || level.isClientSide) return List.of();
        List<RayReceiverEnergy> sources = new ArrayList<>();
        for (Direction direction : OUTPUT_DIRECTIONS) {
            BlockPos sourcePos = worldPosition.relative(direction);
            if (!level.hasChunkAt(sourcePos)) continue;
            BlockEntity entity = level.getBlockEntity(sourcePos);
            if (entity == null || entity.isRemoved()) continue;
            IBigNumberEnergyStorage storage = null;
            if (entity instanceof RayReceiverBlockEntity receiver) storage = receiver.getBigEnergyStorage();
            else if (entity instanceof OriginalRayReceiverBridge receiver) storage = receiver.dcpAddon$getBigEnergyStorage();
            if (storage instanceof RayReceiverEnergy energy && !sources.contains(energy)) sources.add(energy);
        }
        return sources;
    }

    @org.jetbrains.annotations.Nullable
    private DysonHubBlockEntity findHub() {
        if (level == null) return null;
        for (Direction direction : Direction.values()) {
            BlockPos sourcePos = worldPosition.relative(direction);
            if (level.hasChunkAt(sourcePos) && level.getBlockEntity(sourcePos) instanceof DysonHubBlockEntity hub
                    && !hub.isRemoved()) {
                return hub;
            }
        }
        return null;
    }

    private final class OutputBigEnergyStorage implements IBigNumberEnergyStorage {
        @Override
        public BigNumber receiveEnergy(BigNumber maximum, boolean simulate) {
            return BigNumberEnergyOutputPortBlockEntity.this.receiveEnergy(maximum, simulate);
        }

        @Override
        public BigNumber extractEnergy(BigNumber maximum, boolean simulate) {
            if (maximum == null || maximum.signum() <= 0) return new BigNumber(0);
            return BigNumberEnergyOutputPortBlockEntity.this.extractEnergy(maximum, simulate);
        }

        @Override
        public BigNumber getEnergyStored() {
            return getStoredEnergy();
        }

        @Override public boolean canExtract() { return !isRemoved() && !pushingToNeighbor; }
        @Override public boolean canReceive() { return !isRemoved() && !pushingToNeighbor; }
    }

    private final class OutputFluxEnergyStorage implements IFNEnergyStorage {
        @Override public long receiveEnergyL(long maximum, boolean simulate) {
            return maximum <= 0 ? 0L : receiveEnergy(BigNumber.valueOf(maximum), simulate).getEnergyStoredLong();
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
        @Override public boolean canExtract() { return !isRemoved() && !pushingToNeighbor; }
        @Override public boolean canReceive() { return !isRemoved() && !pushingToNeighbor; }
    }

    private final class OutputForgeEnergyStorage implements IEnergyStorage {
        @Override public int receiveEnergy(int maximum, boolean simulate) {
            return maximum <= 0 ? 0
                    : (int) BigNumberEnergyOutputPortBlockEntity.this.receiveEnergy(
                            BigNumber.valueOf(maximum), simulate).getEnergyStoredLong();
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
        @Override public boolean canExtract() { return !isRemoved() && !pushingToNeighbor; }
        @Override public boolean canReceive() { return !isRemoved() && !pushingToNeighbor; }
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        buffer.save(tag, ENERGY_BUFFER_TAG);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        buffer.load(tag, ENERGY_BUFFER_TAG);
    }
}

