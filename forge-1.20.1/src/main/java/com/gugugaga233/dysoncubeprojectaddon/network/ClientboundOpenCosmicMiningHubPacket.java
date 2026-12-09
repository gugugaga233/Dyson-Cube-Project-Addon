package com.gugugaga233.dysoncubeprojectaddon.network;

public class ClientboundOpenCosmicMiningHubPacket {
    public long blockPos;
    public long requestId;
    public String planetType;
    public String oreMode = "normal";
    public boolean gregTechMiningAvailable;
    public String initialMass;
    public String remainingMass;
    public String remainingPercent;
    public boolean depleted;
    public String laserInput;
    public String zeroCount;
    public String efficiencyPercent;
    public String effectivePower;
    public String storedEnergy;
    public String externalEnergy;
    public int connectedPorts;
    public int starTier;
    public String starTierId;
    public String tierMinimumMass;
    public String tierMaximumMass;
    public String tierEnergyMultiplier;
    public String energyCost;
    public boolean canChangeTier;
    public boolean running;
    public boolean canSelectNext;
    public String status;
    public String inventory;
    public String fluids;
    public String resourceItems;
    public String processedResourceItems;
    public String minedExportItems = "";
    public String fluidExportItems = "";
    public String resourceFluids;
    public String resourceLightning = "";
    public String lightningInventory = "";
    public String legacyLightningInventory = "0";
    public String energySourceId;
    public String energySources;
    public String ae2TargetDimension;
    public long ae2TargetPosition;
    public boolean ae2TargetConnected;
    public String ae2ItemRules;
    public String ae2ProcessedItemRules;
    public String ae2FluidRules;
    public int ae2LegacyTargetConflicts;
    public String ae2StorageCells = "";
    public String botaniaManaBuffer = "0";
    public boolean botaniaManaAvailable;

    public ClientboundOpenCosmicMiningHubPacket() {
        this(0, "silicate", "0", "0", "0", false, "1", "0", "100.0", "1", "0", "0", 0,
                1, "single_planet", "0.1", "1", "1", "1000", true,
                false, true, "stopped", "", "", "", "", "", "", "", 0L,
                false, "", "", "", "", 0, 0L);
    }

    public ClientboundOpenCosmicMiningHubPacket(long blockPos, String planetType, String initialMass,
                                                 String remainingMass, String remainingPercent, boolean depleted,
                                                 String laserInput, String zeroCount, String efficiencyPercent,
                                                 String effectivePower, String storedEnergy, String externalEnergy,
                                                 int connectedPorts, int starTier, String starTierId,
                                                 String tierMinimumMass, String tierMaximumMass,
                                                 String tierEnergyMultiplier, String energyCost,
                                                 boolean canChangeTier, boolean running,
                                                 boolean canSelectNext,
                                                 String status, String inventory, String fluids,
                                                 String resourceItems, String resourceFluids,
                                                 String energySourceId, String energySources,
                                                 String ae2TargetDimension, long ae2TargetPosition,
                                                 boolean ae2TargetConnected,
                                                 String ae2ItemRules, String ae2FluidRules,
                                                 String processedResourceItems, String ae2ProcessedItemRules,
                                                 int ae2LegacyTargetConflicts, long requestId) {
        this.blockPos = blockPos;
        this.requestId = requestId;
        this.planetType = nonNull(planetType);
        this.initialMass = nonNull(initialMass);
        this.remainingMass = nonNull(remainingMass);
        this.remainingPercent = nonNull(remainingPercent);
        this.depleted = depleted;
        this.laserInput = nonNull(laserInput);
        this.zeroCount = nonNull(zeroCount);
        this.efficiencyPercent = nonNull(efficiencyPercent);
        this.effectivePower = nonNull(effectivePower);
        this.storedEnergy = nonNull(storedEnergy);
        this.externalEnergy = nonNull(externalEnergy);
        this.connectedPorts = connectedPorts;
        this.starTier = starTier;
        this.starTierId = nonNull(starTierId);
        this.tierMinimumMass = nonNull(tierMinimumMass);
        this.tierMaximumMass = nonNull(tierMaximumMass);
        this.tierEnergyMultiplier = nonNull(tierEnergyMultiplier);
        this.energyCost = nonNull(energyCost);
        this.canChangeTier = canChangeTier;
        this.running = running;
        this.canSelectNext = canSelectNext;
        this.status = nonNull(status);
        this.inventory = nonNull(inventory);
        this.fluids = nonNull(fluids);
        this.resourceItems = nonNull(resourceItems);
        this.processedResourceItems = nonNull(processedResourceItems);
        this.resourceFluids = nonNull(resourceFluids);
        this.energySourceId = nonNull(energySourceId);
        this.energySources = nonNull(energySources);
        this.ae2TargetDimension = nonNull(ae2TargetDimension);
        this.ae2TargetPosition = ae2TargetPosition;
        this.ae2TargetConnected = ae2TargetConnected;
        this.ae2ItemRules = nonNull(ae2ItemRules);
        this.ae2ProcessedItemRules = nonNull(ae2ProcessedItemRules);
        this.ae2FluidRules = nonNull(ae2FluidRules);
        this.ae2LegacyTargetConflicts = Math.max(0, ae2LegacyTargetConflicts);
    }

    private static String nonNull(String value) {
        return value == null ? "" : value;
    }
}

