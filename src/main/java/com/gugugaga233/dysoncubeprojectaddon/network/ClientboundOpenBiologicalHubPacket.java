package com.gugugaga233.dysoncubeprojectaddon.network;

import com.hrznstudio.titanium.network.Message;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public final class ClientboundOpenBiologicalHubPacket extends Message {
    private static final long serialVersionUID = 1L;

    public long blockPos;
    public boolean processing;
    public String selectedTarget;
    public String targetIds;
    public CompoundTag outputOptions;
    public int selectedOutput;
    public String status;
    public String energy;
    public String parallelLevel;
    public String outputLevel;
    public String energyLevel;
    public String outputCount;
    public boolean running;
    public boolean ascensionUnlocked;
    public boolean ascension;
    public String ae2TargetDimension;
    public long ae2TargetPosition;
    public boolean ae2Connected;
    public long requestId;
    public String parallelCapacity = "1";
    public String outputMultiplier = "1";
    public String energyPerInput = "100000";
    public String energyPerFullBatch = "100000";
    public String upgradeCost = "0";
    public boolean upgradeAffordable;
    public int intervalTicks;
    public boolean jointBound;
    public CompoundTag jointData = new CompoundTag();

    public ClientboundOpenBiologicalHubPacket() {
        this(0L, false, "", "", "no_target", "0", "0", "0", "0", "0", true, false, false,
                "", 0L, false, 0L);
    }

    public ClientboundOpenBiologicalHubPacket(long blockPos, boolean processing, String selectedTarget,
                                               String targetIds, String status, String energy,
                                               String parallelLevel, String outputLevel, String energyLevel,
                                               String outputCount, boolean running, boolean ascensionUnlocked,
                                               boolean ascension,
                                               String ae2TargetDimension, long ae2TargetPosition,
                                               boolean ae2Connected, long requestId) {
        this(blockPos, processing, selectedTarget, targetIds, new CompoundTag(), -1, status, energy,
                parallelLevel, outputLevel, energyLevel, outputCount, running, ascension,
                ascensionUnlocked,
                ae2TargetDimension, ae2TargetPosition, ae2Connected, requestId);
    }

    public ClientboundOpenBiologicalHubPacket(long blockPos, boolean processing, String selectedTarget,
                                               String targetIds, CompoundTag outputOptions, int selectedOutput,
                                               String status, String energy, String parallelLevel,
                                               String outputLevel, String energyLevel, String outputCount,
                                               boolean running, boolean ascension,
                                               boolean ascensionUnlocked,
                                               String ae2TargetDimension, long ae2TargetPosition,
                                               boolean ae2Connected, long requestId) {
        this.blockPos = blockPos;
        this.processing = processing;
        this.selectedTarget = selectedTarget;
        this.targetIds = targetIds;
        this.outputOptions = outputOptions == null ? new CompoundTag() : outputOptions.copy();
        this.selectedOutput = selectedOutput;
        this.status = status;
        this.energy = energy;
        this.parallelLevel = parallelLevel;
        this.outputLevel = outputLevel;
        this.energyLevel = energyLevel;
        this.outputCount = outputCount;
        this.running = running;
        this.ascensionUnlocked = ascensionUnlocked;
        this.ascension = ascension;
        this.ae2TargetDimension = ae2TargetDimension;
        this.ae2TargetPosition = ae2TargetPosition;
        this.ae2Connected = ae2Connected;
        this.requestId = requestId;
    }

    @Override
    protected void handleMessage(IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketDispatcher.handle(this));
    }

    public CompoundTag toSnapshotTag() {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("processing", processing);
        tag.putString("selectedTarget", selectedTarget);
        tag.putString("targetIds", targetIds);
        tag.put("outputOptions", outputOptions == null ? new CompoundTag() : outputOptions.copy());
        tag.putInt("selectedOutput", selectedOutput);
        tag.putString("status", status);
        tag.putString("energy", energy);
        tag.putString("parallelLevel", parallelLevel);
        tag.putString("outputLevel", outputLevel);
        tag.putString("energyLevel", energyLevel);
        tag.putString("outputCount", outputCount);
        tag.putBoolean("running", running);
        tag.putBoolean("ascensionUnlocked", ascensionUnlocked);
        tag.putBoolean("ascension", ascension);
        tag.putBoolean("ae2Connected", ae2Connected);
        tag.putString("parallelCapacity", parallelCapacity);
        tag.putString("outputMultiplier", outputMultiplier);
        tag.putString("energyPerInput", energyPerInput);
        tag.putString("energyPerFullBatch", energyPerFullBatch);
        tag.putString("upgradeCost", upgradeCost);
        tag.putBoolean("upgradeAffordable", upgradeAffordable);
        tag.putInt("intervalTicks", intervalTicks);
        tag.putBoolean("jointBound", jointBound);
        return tag;
    }

    public static ClientboundOpenBiologicalHubPacket fromSnapshotTag(long blockPos, CompoundTag tag) {
        ClientboundOpenBiologicalHubPacket packet = new ClientboundOpenBiologicalHubPacket(
                blockPos, tag.getBoolean("processing"), tag.getString("selectedTarget"), tag.getString("targetIds"),
                tag.getCompound("outputOptions"), tag.getInt("selectedOutput"), tag.getString("status"),
                tag.getString("energy"), tag.getString("parallelLevel"), tag.getString("outputLevel"),
                tag.getString("energyLevel"), tag.getString("outputCount"), tag.getBoolean("running"),
                tag.getBoolean("ascension"), tag.getBoolean("ascensionUnlocked"), "", 0L,
                tag.getBoolean("ae2Connected"), 0L);
        packet.parallelCapacity = tag.getString("parallelCapacity");
        packet.outputMultiplier = tag.getString("outputMultiplier");
        packet.energyPerInput = tag.getString("energyPerInput");
        packet.energyPerFullBatch = tag.getString("energyPerFullBatch");
        packet.upgradeCost = tag.getString("upgradeCost");
        packet.upgradeAffordable = tag.getBoolean("upgradeAffordable");
        packet.intervalTicks = tag.getInt("intervalTicks");
        packet.jointBound = tag.getBoolean("jointBound");
        return packet;
    }
}
