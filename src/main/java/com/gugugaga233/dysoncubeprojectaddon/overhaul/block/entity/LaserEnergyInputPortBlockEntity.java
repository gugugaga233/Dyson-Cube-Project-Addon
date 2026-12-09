package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.OverhaulContent;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.BigNumberNbt;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingEnergyTransactions;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingInputTransactions;
import com.gugugaga233.dysoncubeprojectaddon.util.NumberUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.energy.IEnergyStorage;
import sonar.fluxnetworks.api.energy.BigNumber;
import sonar.fluxnetworks.api.energy.IBigNumberEnergyStorage;
import sonar.fluxnetworks.api.energy.IFNEnergyStorage;
import java.util.UUID;

public class LaserEnergyInputPortBlockEntity extends BlockEntity {
    private BigNumber energy = new BigNumber(0);
    private Tag unreadableEnergy;
    private boolean energyMissingWithReceipt;
    private OreProcessingEnergyTransactions processingEnergyTransactions = new OreProcessingEnergyTransactions();
    private final IBigNumberEnergyStorage bigEnergyStorage = new PortBigEnergyStorage();
    private final IFNEnergyStorage fluxEnergyStorage = new PortFluxEnergyStorage();
    private final IEnergyStorage forgeEnergyStorage = new PortForgeEnergyStorage();

    public LaserEnergyInputPortBlockEntity(BlockPos pos, BlockState state) {
        this(OverhaulContent.getLaserEnergyInputPortBEType(), pos, state);
    }

    LaserEnergyInputPortBlockEntity(net.minecraft.world.level.block.entity.BlockEntityType<?> type,
                                   BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public long extractForHub(long maximum, boolean simulate) {
        if (!energyAvailableForProcessing() || maximum <= 0) return 0;
        long extracted = energy.quoteChunk(maximum);
        if (!simulate && extracted > 0) {
            energy.extractChunk(extracted);
            setChanged();
        }
        return extracted;
    }

    public BigNumber extractForHub(BigNumber maximum, boolean simulate) {
        if (!energyAvailableForProcessing() || maximum == null || maximum.signum() <= 0) return new BigNumber(0);
        BigNumber extracted = energy.quote(maximum.deepCopy());
        if (!simulate && extracted.signum() > 0) {
            extracted = energy.extract(maximum.deepCopy());
            setChanged();
        }
        return extracted;
    }

    public BigNumber getStoredEnergy() {
        return energy.deepCopy();
    }

    public UUID processingEnergyAccountId() {
        return energyAvailableForProcessing() ? processingEnergyTransactions.identity() : null;
    }

    public OreProcessingInputTransactions.Receipt processingEnergyReceipt(UUID accountId, UUID transactionId) {
        return accountId != null && accountId.equals(processingEnergyAccountId())
                ? processingEnergyTransactions.receipt(transactionId) : null;
    }

    public boolean retainProcessingEnergy(UUID accountId, UUID transactionId, boolean protect) {
        if (!energyAvailableForProcessing() || isRemoved() || level == null || level.isClientSide
                || !level.hasChunkAt(worldPosition) || level.getBlockEntity(worldPosition) != this
                || !processingEnergyTransactions.retain(accountId, transactionId, protect)) return false;
        setChanged();
        return true;
    }

    public boolean applyProcessingEnergy(UUID accountId, UUID transactionId, BigNumber amount,
                                         OreProcessingInputTransactions.Action action) {
        if (!energyAvailableForProcessing() || isRemoved() || level != null && (level.isClientSide
                || !level.hasChunkAt(worldPosition) || level.getBlockEntity(worldPosition) != this)) return false;
        var result = processingEnergyTransactions.apply(energy, accountId, transactionId, amount, action);
        if (!result.accepted()) return false;
        energy = result.remaining();
        setChanged();
        return true;
    }

    public String getEnergyDisplay() {
        return NumberUtils.getCompactBigNumber(energy);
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

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.saveAdditional(tag, provider);
        if (unreadableEnergy != null) tag.put("energy", unreadableEnergy.copy());
        else if (!energyMissingWithReceipt) tag.put("energy", energy.toTag());
        else tag.remove("energy");
        processingEnergyTransactions.write(tag);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.loadAdditional(tag, provider);
        unreadableEnergy = null;
        energyMissingWithReceipt = !tag.contains("energy")
                && tag.contains(OreProcessingEnergyTransactions.NBT_KEY);
        energy = new BigNumber(0);
        if (tag.contains("energy")) {
            try {
                energy = BigNumberNbt.readStrict(tag.get("energy"));
            } catch (RuntimeException malformed) {
                unreadableEnergy = tag.get("energy").copy();
            }
        }
        processingEnergyTransactions = OreProcessingEnergyTransactions.read(tag);
        if (energy.isImmutable()) energy = energy.deepCopy();
    }

    private final class PortBigEnergyStorage implements IBigNumberEnergyStorage {
        @Override
        public BigNumber receiveEnergy(BigNumber maximum, boolean simulate) {
            if (!energyAvailableForProcessing() || maximum == null || maximum.signum() <= 0) return new BigNumber(0);
            BigNumber accepted = maximum.deepCopy();
            if (!simulate) {
                energy.addEnergy(accepted.deepCopy());
                setChanged();
            }
            return accepted;
        }

        @Override public BigNumber extractEnergy(BigNumber maximum, boolean simulate) { return new BigNumber(0); }
        @Override public BigNumber getEnergyStored() { return energy.deepCopy(); }
        @Override public boolean canExtract() { return false; }
        @Override public boolean canReceive() { return energyAvailableForProcessing(); }
    }

    private final class PortFluxEnergyStorage implements IFNEnergyStorage {
        @Override
        public long receiveEnergyL(long maximum, boolean simulate) {
            if (!energyAvailableForProcessing() || maximum <= 0) return 0;
            if (!simulate) {
                energy.addEnergy(maximum);
                setChanged();
            }
            return maximum;
        }

        @Override public long extractEnergyL(long maximum, boolean simulate) { return 0; }
        @Override public long getEnergyStoredL() { return energy.getEnergyStoredLong(); }
        @Override public long getMaxEnergyStoredL() { return Long.MAX_VALUE; }
        @Override public boolean canExtract() { return false; }
        @Override public boolean canReceive() { return energyAvailableForProcessing(); }
    }

    private final class PortForgeEnergyStorage implements IEnergyStorage {
        @Override
        public int receiveEnergy(int maximum, boolean simulate) {
            if (!energyAvailableForProcessing() || maximum <= 0) return 0;
            if (!simulate) {
                energy.addEnergy(maximum);
                setChanged();
            }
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
}

