package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.render;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetDefinition;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetType;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

public final class PlanetTextureManager {
    private static final Map<ResourceLocation, Boolean> EXISTS = new HashMap<>();

    private PlanetTextureManager() {
    }

    public static ResourceLocation resolve(PlanetDefinition definition) {
        if (definition == null) return PlanetType.SILICATE.texture();
        ResourceLocation configured = definition.texture();
        ResourceLocation template = definition.baseType().texture();
        ResourceLocation fallback = PlanetType.SILICATE.texture();
        return choose(configured, template, fallback,
                configured != null && exists(configured), template != null && exists(template));
    }

    static ResourceLocation choose(ResourceLocation configured, ResourceLocation template,
                                   ResourceLocation fallback, boolean configuredExists,
                                   boolean templateExists) {
        if (configured != null && configuredExists) return configured;
        if (template != null && templateExists) return template;
        return fallback;
    }

    private static boolean exists(ResourceLocation location) {
        return EXISTS.computeIfAbsent(location, key -> {
            try {
                return TextureResourceValidator.canDecode(
                        Minecraft.getInstance().getResourceManager(), key);
            } catch (RuntimeException ignored) {
                return false;
            }
        });
    }

    public static void clear() {
        EXISTS.clear();
    }
}
