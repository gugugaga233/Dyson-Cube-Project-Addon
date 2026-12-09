package com.gugugaga233.dysoncubeprojectaddon.network;

import com.hrznstudio.titanium.network.Message;
import net.minecraftforge.network.NetworkEvent;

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
    public String lastEnergyCost;
    public String inventory;
    public String remainingQi = "0";
    public String parallelUpgradeLevel = "0";
    public String outputUpgradeLevel = "0";
    public String energyUpgradeLevel = "0";
    public String nextReplacementQiPointCost = "0";
    public String purchasedReplacementQiPoints = "0";
    public String remainingReplacementQiPoints = "0";
    public boolean replacementQiPointAffordable;
    public long qiPurchaseRevision;
    public long requestId;
    public String processingCellItem = "";
    public String smeltableInputs = "";
    public String smeltRules = "";
    public int smeltBulkChanged = -1;
    public String availableEnergy = "0";
    public String parallelCapacity = "1";
    public String outputMultiplier = "1";
    public String energyCostPerOre = "0";
    public boolean energyBelowOneFe;
    public String energyUnitsPerFe = "0";
    public boolean ae2OutputEnabled;
    public boolean ae2TargetConnected;
    public String ae2Rules = "";

    public ClientboundOpenOreProcessingHubPacket() {
        this(0, "no_input", true, 12_000L, 0,
                "0", "0", "0", "0", "0", "");
    }

    public ClientboundOpenOreProcessingHubPacket(long blockPos, String status, boolean enabled,
                                                  long costPerOre, int connectedInputs,
                                                  String pendingOre, String lastProcessed,
                                                  String totalProcessed, String storedProducts,
                                                  String lastEnergyCost, String inventory) {
        this.blockPos = blockPos;
        this.status = status;
        this.enabled = enabled;
        this.costPerOre = costPerOre;
        this.connectedInputs = connectedInputs;
        this.pendingOre = pendingOre;
        this.lastProcessed = lastProcessed;
        this.totalProcessed = totalProcessed;
        this.storedProducts = storedProducts;
        this.lastEnergyCost = lastEnergyCost;
        this.inventory = inventory;
    }

    @Override
    protected void handleMessage(NetworkEvent.Context context) {
        context.enqueueWork(() -> ClientPacketDispatcher.handle(this));
    }
}

