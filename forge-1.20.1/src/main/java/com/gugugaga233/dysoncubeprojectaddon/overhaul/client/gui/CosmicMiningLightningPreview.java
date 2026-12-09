package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetaryLightning;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;

record CosmicMiningLightningPreview(List<PlanetaryLightning.Tier> resources,
                                    Map<PlanetaryLightning.Tier, String> inventory) {
    CosmicMiningLightningPreview {
        resources = List.copyOf(resources);
        inventory = Map.copyOf(inventory);
    }

    static CosmicMiningLightningPreview parse(String resourceSnapshot, String inventorySnapshot) {
        LinkedHashSet<PlanetaryLightning.Tier> resources = new LinkedHashSet<>();
        if (resourceSnapshot != null) {
            for (String value : resourceSnapshot.split(";")) {
                PlanetaryLightning.Tier resource = resource(value);
                if (resource != null) resources.add(resource);
            }
        }
        EnumMap<PlanetaryLightning.Tier, String> inventory = new EnumMap<>(PlanetaryLightning.Tier.class);
        if (inventorySnapshot != null) {
            for (String value : inventorySnapshot.split(";")) {
                String[] fields = value.split(",", 2);
                PlanetaryLightning.Tier resource = resource(fields[0]);
                if (resource != null && fields.length == 2 && !fields[1].isBlank()) {
                    inventory.put(resource, fields[1].trim());
                }
            }
        }
        return new CosmicMiningLightningPreview(List.copyOf(resources), inventory);
    }

    String stored(PlanetaryLightning.Tier resource) {
        return inventory.getOrDefault(resource, "0");
    }

    List<ResourceLocation> itemRuleIds(String legacyStored) {
        LinkedHashSet<ResourceLocation> ids = new LinkedHashSet<>();
        resources.stream().map(PlanetaryLightning.Tier::id).forEach(ids::add);
        boolean hasLegacy = legacyStored != null && !legacyStored.isBlank()
                && !"0".equals(legacyStored.strip());
        for (PlanetaryLightning.Tier resource : PlanetaryLightning.Tier.values()) {
            if (hasLegacy || !"0".equals(stored(resource).strip())) ids.add(resource.id());
        }
        return List.copyOf(ids);
    }

    private static PlanetaryLightning.Tier resource(String value) {
        ResourceLocation id = ResourceLocation.tryParse(value.trim());
        if (id == null) return null;
        return PlanetaryLightning.Tier.byId(id);
    }
}
