package com.gugugaga233.dysoncubeprojectaddon.network;

import com.hrznstudio.titanium.network.Message;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingExportSettings;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public final class ClientboundOpenOreProcessingHubPacket extends Message {
    private static final long serialVersionUID = 1L;

    public long blockPos;
    public String status;
    public boolean enabled;
    public long costPerOre;
    public int connectedInputs;
    public String pendingOre;
    public String lastProcessed;
    public String totalProcessed;
    public String storedProducts;
    public String availableEnergy;
    public String lastEnergyCost;
    public String inventory;
    public String parallelUpgradeLevel;
    public String outputUpgradeLevel;
    public String energyUpgradeLevel;
    public String remainingQi;
    public String parallelCapacity;
    public String outputMultiplier;
    public String energyCostPerOre;
    public boolean energyBelowOneFe;
    public String energyUnitsPerFe;
    public String purchasedReplacementQiPoints;
    public String remainingReplacementQiPoints;
    public String nextReplacementQiPointCost;
    public boolean replacementQiPointAffordable;
    public boolean ae2OutputEnabled;
    public String ae2TargetDimension;
    public long ae2TargetPosition;
    public boolean ae2TargetConnected;
    public String ae2Rules;
    public String smeltableInputs;
    public String smeltRules;
    public String processingCellItem = "";
    public int smeltBulkChanged = -1;
    public long requestId;

    public ClientboundOpenOreProcessingHubPacket() {
        this(0, "no_input", true, 12_000L, 0,
                "0", "0", "0", "0", "0", "0", "", "0", "0", "0", "0", "1", "1", "0", false,
                "", 0L, false, "", "", "", 0L);
    }

    public ClientboundOpenOreProcessingHubPacket(long blockPos, String status, boolean enabled,
                                                  long costPerOre, int connectedInputs,
                                                  String pendingOre, String lastProcessed,
                                                  String totalProcessed, String storedProducts,
                                                  String availableEnergy, String lastEnergyCost,
                                                  String inventory,
                                                  String parallelUpgradeLevel, String outputUpgradeLevel,
                                                  String energyUpgradeLevel, String remainingQi,
                                                  String parallelCapacity, String outputMultiplier,
                                                  String energyCostPerOre,
                                                  boolean ae2OutputEnabled, String ae2TargetDimension,
                                                  long ae2TargetPosition,
                                                  boolean ae2TargetConnected, String ae2Rules,
                                                  String smeltableInputs, String smeltRules) {
        this(blockPos, status, enabled, costPerOre, connectedInputs, pendingOre, lastProcessed,
                totalProcessed, storedProducts, availableEnergy, lastEnergyCost, inventory,
                parallelUpgradeLevel, outputUpgradeLevel, energyUpgradeLevel, remainingQi,
                parallelCapacity, outputMultiplier, energyCostPerOre, false, "0", ae2OutputEnabled,
                ae2TargetDimension, ae2TargetPosition, ae2TargetConnected,
                ae2Rules, smeltableInputs, smeltRules, 0L);
    }

    public ClientboundOpenOreProcessingHubPacket(long blockPos, String status, boolean enabled,
                                                  long costPerOre, int connectedInputs,
                                                  String pendingOre, String lastProcessed,
                                                  String totalProcessed, String storedProducts,
                                                  String availableEnergy, String lastEnergyCost,
                                                  String inventory,
                                                  String parallelUpgradeLevel, String outputUpgradeLevel,
                                                  String energyUpgradeLevel, String remainingQi,
                                                  String parallelCapacity, String outputMultiplier,
                                                  String energyCostPerOre,
                                                  boolean ae2OutputEnabled, String ae2TargetDimension,
                                                  long ae2TargetPosition,
                                                  boolean ae2TargetConnected, String ae2Rules,
                                                  String smeltableInputs, String smeltRules,
                                                  long requestId) {
        this(blockPos, status, enabled, costPerOre, connectedInputs, pendingOre, lastProcessed,
                totalProcessed, storedProducts, availableEnergy, lastEnergyCost, inventory,
                parallelUpgradeLevel, outputUpgradeLevel, energyUpgradeLevel, remainingQi,
                parallelCapacity, outputMultiplier, energyCostPerOre, false, "0", ae2OutputEnabled,
                ae2TargetDimension, ae2TargetPosition, ae2TargetConnected,
                ae2Rules, smeltableInputs, smeltRules, requestId);
    }

    public ClientboundOpenOreProcessingHubPacket(long blockPos, String status, boolean enabled,
                                                  long costPerOre, int connectedInputs,
                                                  String pendingOre, String lastProcessed,
                                                  String totalProcessed, String storedProducts,
                                                  String availableEnergy, String lastEnergyCost,
                                                  String inventory,
                                                  String parallelUpgradeLevel, String outputUpgradeLevel,
                                                  String energyUpgradeLevel, String remainingQi,
                                                  String parallelCapacity, String outputMultiplier,
                                                  String energyCostPerOre,
                                                  boolean energyBelowOneFe, String energyUnitsPerFe,
                                                  boolean ae2OutputEnabled, String ae2TargetDimension,
                                                  long ae2TargetPosition,
                                                  boolean ae2TargetConnected, String ae2Rules,
                                                  String smeltableInputs, String smeltRules,
                                                  long requestId) {
        this(blockPos, status, enabled, costPerOre, connectedInputs, pendingOre, lastProcessed,
                totalProcessed, storedProducts, availableEnergy, lastEnergyCost, inventory,
                parallelUpgradeLevel, outputUpgradeLevel, energyUpgradeLevel, remainingQi,
                parallelCapacity, outputMultiplier, energyCostPerOre, energyBelowOneFe,
                energyUnitsPerFe, ae2OutputEnabled, ae2TargetDimension, ae2TargetPosition,
                ae2TargetConnected, ae2Rules, smeltableInputs, smeltRules, requestId,
                "0", "0", "0", false);
    }

    public ClientboundOpenOreProcessingHubPacket(long blockPos, String status, boolean enabled,
                                                  long costPerOre, int connectedInputs,
                                                  String pendingOre, String lastProcessed,
                                                  String totalProcessed, String storedProducts,
                                                  String availableEnergy, String lastEnergyCost,
                                                  String inventory,
                                                  String parallelUpgradeLevel, String outputUpgradeLevel,
                                                  String energyUpgradeLevel, String remainingQi,
                                                  String parallelCapacity, String outputMultiplier,
                                                  String energyCostPerOre,
                                                  boolean energyBelowOneFe, String energyUnitsPerFe,
                                                  boolean ae2OutputEnabled, String ae2TargetDimension,
                                                  long ae2TargetPosition,
                                                  boolean ae2TargetConnected, String ae2Rules,
                                                  String smeltableInputs, String smeltRules,
                                                  long requestId,
                                                  String purchasedReplacementQiPoints,
                                                  String remainingReplacementQiPoints,
                                                  String nextReplacementQiPointCost,
                                                  boolean replacementQiPointAffordable) {
        this.blockPos = blockPos;
        this.status = status;
        this.enabled = enabled;
        this.costPerOre = costPerOre;
        this.connectedInputs = connectedInputs;
        this.pendingOre = pendingOre;
        this.lastProcessed = lastProcessed;
        this.totalProcessed = totalProcessed;
        this.storedProducts = storedProducts;
        this.availableEnergy = availableEnergy;
        this.lastEnergyCost = lastEnergyCost;
        this.inventory = inventory;
        this.parallelUpgradeLevel = parallelUpgradeLevel;
        this.outputUpgradeLevel = outputUpgradeLevel;
        this.energyUpgradeLevel = energyUpgradeLevel;
        this.remainingQi = remainingQi;
        this.parallelCapacity = parallelCapacity;
        this.outputMultiplier = outputMultiplier;
        this.energyCostPerOre = energyCostPerOre;
        this.energyBelowOneFe = energyBelowOneFe;
        this.energyUnitsPerFe = energyUnitsPerFe;
        this.purchasedReplacementQiPoints = purchasedReplacementQiPoints;
        this.remainingReplacementQiPoints = remainingReplacementQiPoints;
        this.nextReplacementQiPointCost = nextReplacementQiPointCost;
        this.replacementQiPointAffordable = replacementQiPointAffordable;
        this.ae2OutputEnabled = ae2OutputEnabled;
        this.ae2TargetDimension = ae2TargetDimension;
        this.ae2TargetPosition = ae2TargetPosition;
        this.ae2TargetConnected = ae2TargetConnected;
        this.ae2Rules = ae2Rules;
        this.smeltableInputs = smeltableInputs;
        this.smeltRules = smeltRules;
        this.requestId = requestId;
    }

    @Override
    protected void handleMessage(IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketDispatcher.handle(this));
    }
}

