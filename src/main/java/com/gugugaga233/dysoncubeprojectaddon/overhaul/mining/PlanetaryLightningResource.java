package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

public enum PlanetaryLightningResource {
    HIGH_VOLTAGE("high_voltage_lightning"),
    EXTREME_HIGH_VOLTAGE("extreme_high_voltage_lightning");

    private final ResourceLocation id;

    PlanetaryLightningResource(String path) {
        id = ResourceLocation.fromNamespaceAndPath("ae2lt", path);
    }

    public ResourceLocation id() {
        return id;
    }

    public String serializedName() {
        return name().toLowerCase(Locale.ROOT);
    }

    public Component displayName() {
        return Component.translatable(descriptionId());
    }

    public String descriptionId() {
        return "gui.dysoncubeproject.cosmic_mining.lightning." + id.getPath();
    }

    public static PlanetaryLightningResource fromId(ResourceLocation id) {
        for (PlanetaryLightningResource resource : values()) {
            if (resource.id.equals(id)) return resource;
        }
        return null;
    }

    public static PlanetaryLightningResource fromApiTier(Object tier) {
        if (!(tier instanceof Enum<?> apiTier)) return null;
        for (PlanetaryLightningResource resource : values()) {
            if (resource.name().equals(apiTier.name())) return resource;
        }
        return null;
    }
}
