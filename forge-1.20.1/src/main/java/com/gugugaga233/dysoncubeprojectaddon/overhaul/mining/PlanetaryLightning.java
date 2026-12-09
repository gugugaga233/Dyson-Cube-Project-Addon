package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import com.gugugaga233.dysoncubeprojectaddon.util.BigNumberEnergyBuffer;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.BigNumber;
import java.util.EnumMap;
import java.util.List;
import java.util.function.BiFunction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

public final class PlanetaryLightning {
    private final EnumMap<Tier, BigNumberEnergyBuffer> buffers = new EnumMap<>(Tier.class);

    public PlanetaryLightning(Runnable changed) {
        for (Tier tier : Tier.values()) buffers.put(tier, new BigNumberEnergyBuffer(changed));
    }

    public static List<Tier> tiers(PlanetType planet) {
        return planet.category() == PlanetType.Category.GAS_GIANT ? List.of(Tier.values()) : List.of();
    }

    public void produce(PlanetType planet, BigNumber output, long unitsPerResource) {
        if (unitsPerResource <= 0 || output.signum() <= 0) return;
        List<Tier> tiers = tiers(planet);
        if (tiers.isEmpty()) return;
        BigNumber amount = output.deepCopy().multiplySmallInteger(unitsPerResource);
        for (Tier tier : tiers) {
            buffers.get(tier).receive(amount, false);
        }
    }

    public boolean hasStored() {
        return buffers.values().stream().anyMatch(buffer -> !buffer.isEmpty());
    }

    public BigNumber stored(Tier tier) {
        return buffers.get(tier).balance();
    }

    public long export(Tier tier, long maximum, BiFunction<Long, Boolean, Long> receive) {
        if (maximum <= 0) return 0;
        BigNumberEnergyBuffer buffer = buffers.get(tier);
        if (BigNumberEnergyBuffer.quoteDebit(buffer.balance(), BigNumber.valueOf(1)).signum() <= 0) return 0;
        return buffer.push(BigNumber.valueOf(maximum), (amount, simulate) ->
                BigNumber.valueOf(receive.apply(amount.getEnergyStoredLong(), simulate))).getEnergyStoredLong();
    }

    public void save(CompoundTag tag) {
        CompoundTag data = new CompoundTag();
        buffers.forEach((tier, buffer) -> buffer.save(data, tier.name()));
        tag.put("miningLightning", data);
    }

    public void load(CompoundTag tag) {
        CompoundTag data = tag.getCompound("miningLightning");
        buffers.forEach((tier, buffer) -> buffer.load(data, tier.name()));
    }

    public enum Tier {
        HIGH_VOLTAGE("high_voltage_lightning"),
        EXTREME_HIGH_VOLTAGE("extreme_high_voltage_lightning");

        private final ResourceLocation id;

        Tier(String path) {
            id = new ResourceLocation("ae2lt", path);
        }

        public ResourceLocation id() {
            return id;
        }

        public String descriptionId() {
            return "gui.dysoncubeproject.cosmic_mining.lightning." + id.getPath();
        }

        public net.minecraft.network.chat.Component displayName() {
            return net.minecraft.network.chat.Component.translatable(descriptionId());
        }

        public static Tier byId(ResourceLocation id) {
            for (Tier tier : values()) {
                if (tier.id.equals(id)) return tier;
            }
            return null;
        }
    }
}
