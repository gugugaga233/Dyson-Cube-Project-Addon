package com.gugugaga233.dysoncubeprojectaddon.integration.ae2lt;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetDefinition;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetaryLightningResource;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetaryResource;
import java.util.EnumMap;
import net.minecraft.nbt.CompoundTag;
import sonar.fluxnetworks.api.energy.BigNumber;

public final class PlanetaryLightningBuffer {
    private static final String LEGACY_KEY = "gasGiantLightningBuffer";
    private static final String TIERS_KEY = "gasGiantLightningByTier";
    private final BigNumberLightningBuffer legacy = new BigNumberLightningBuffer();
    private final EnumMap<PlanetaryLightningResource, BigNumberLightningBuffer> tiers =
            new EnumMap<>(PlanetaryLightningResource.class);

    public PlanetaryLightningBuffer() {
        for (PlanetaryLightningResource resource : PlanetaryLightningResource.values()) {
            tiers.put(resource, new BigNumberLightningBuffer());
        }
    }

    public void produce(PlanetDefinition definition, BigNumber resourceOutput, long unitsPerResource) {
        if (definition == null) return;
        BigNumber produced = PlanetaryResource.lightningYield(definition.category(), resourceOutput, unitsPerResource);
        if (produced.signum() <= 0) return;
        for (PlanetaryLightningResource resource : PlanetaryResource.lightningResources(definition.category())) {
            tiers.get(resource).add(produced);
        }
    }

    public BigNumber getStored() {
        BigNumber total = legacy.getStored();
        for (BigNumberLightningBuffer buffer : tiers.values()) total.addEnergy(buffer.getStored());
        return total;
    }

    public BigNumber getStored(PlanetaryLightningResource resource) {
        if (resource == null) return new BigNumber(0);
        BigNumber stored = getDedicatedStored(resource);
        stored.addEnergy(legacy.getStored());
        return stored;
    }

    public BigNumber getDedicatedStored(PlanetaryLightningResource resource) {
        return resource == null ? new BigNumber(0) : tiers.get(resource).getStored();
    }

    public BigNumber getLegacyStored() {
        return legacy.getStored();
    }

    public BigNumber extract(PlanetaryLightningResource resource, BigNumber maximum, boolean simulate) {
        if (resource == null || maximum == null || maximum.signum() <= 0) return new BigNumber(0);
        BigNumber extracted = tiers.get(resource).extract(maximum, simulate);
        BigNumber remaining = maximum.deepCopy().subtract(extracted.deepCopy());
        if (remaining.signum() > 0) extracted.addEnergy(legacy.extract(remaining, simulate));
        return extracted;
    }

    public void refund(PlanetaryLightningResource resource, long amount) {
        refund(resource, BigNumber.valueOf(amount));
    }

    public void refund(PlanetaryLightningResource resource, BigNumber amount) {
        if (resource != null && amount != null && amount.signum() > 0) tiers.get(resource).add(amount);
    }

    public void save(CompoundTag tag) {
        legacy.save(tag, LEGACY_KEY);
        CompoundTag tierData = new CompoundTag();
        tiers.forEach((resource, buffer) -> buffer.save(tierData, resource.serializedName()));
        tag.put(TIERS_KEY, tierData);
    }

    public void load(CompoundTag tag) {
        legacy.load(tag, LEGACY_KEY);
        CompoundTag tierData = tag.getCompound(TIERS_KEY);
        tiers.forEach((resource, buffer) -> buffer.load(tierData, resource.serializedName()));
    }
}
