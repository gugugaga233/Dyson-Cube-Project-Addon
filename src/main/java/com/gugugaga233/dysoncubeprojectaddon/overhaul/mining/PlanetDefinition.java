package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import java.math.BigDecimal;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** Stable, configuration-backed planet metadata. */
public record PlanetDefinition(
        String id,
        String displayName,
        PlanetType baseType,
        PlanetType.Category category,
        int minMilliEarthMass,
        int maxMilliEarthMass,
        int abundanceBasisPoints,
        ResourceLocation texture
) {
    public PlanetDefinition {
        if (id == null || id.isBlank() || displayName == null || displayName.isBlank()
                || baseType == null || category == null || texture == null) {
            throw new IllegalArgumentException("planet definition contains a blank field");
        }
        if (minMilliEarthMass < 1 || maxMilliEarthMass < minMilliEarthMass
                || abundanceBasisPoints < 0 || abundanceBasisPoints > 100_000) {
            throw new IllegalArgumentException("planet definition contains an invalid range");
        }
    }

    public static PlanetDefinition builtIn(PlanetType type) {
        return new PlanetDefinition(type.id(), type.id(), type, type.category(),
                type.minimumMilliEarthMass(), type.maximumMilliEarthMass(),
                type.abundanceBasisPoints(), type.texture());
    }

    public BigDecimal rollMassKg(java.util.Random random) {
        int span = maxMilliEarthMass - minMilliEarthMass + 1;
        int milliEarthMass = minMilliEarthMass + random.nextInt(span);
        return new BigDecimal("5.9722E24").multiply(BigDecimal.valueOf(milliEarthMass))
                .movePointLeft(3).stripTrailingZeros();
    }

    public Component displayNameComponent() {
        if (id.equals(baseType.id()) && displayName.equals(id)) {
            return Component.translatable("gui.dysoncubeproject.planet." + id);
        }
        return Component.literal(displayName);
    }

    public Component categoryComponent() {
        return Component.translatable("gui.dysoncubeproject.planet_category."
                + category.name().toLowerCase(java.util.Locale.ROOT));
    }
}
