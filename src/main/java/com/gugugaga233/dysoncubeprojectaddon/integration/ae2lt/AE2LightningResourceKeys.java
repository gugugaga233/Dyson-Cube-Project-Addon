package com.gugugaga233.dysoncubeprojectaddon.integration.ae2lt;

import appeng.api.stacks.AEKey;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetaryLightningResource;
import java.lang.reflect.Method;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;

public final class AE2LightningResourceKeys {
    public static final ResourceLocation TYPE_ID = ResourceLocation.parse("ae2lt:lightning");
    private static volatile Map<PlanetaryLightningResource, AEKey> nativeKeys;

    private AE2LightningResourceKeys() {
    }

    public static AEKey key(PlanetaryLightningResource resource) {
        if (resource == null) return null;
        Map<PlanetaryLightningResource, AEKey> resolved = nativeKeys;
        if (resolved == null) {
            synchronized (AE2LightningResourceKeys.class) {
                resolved = nativeKeys;
                if (resolved == null) {
                    resolved = discover(AE2LightningResourceKeys.class.getClassLoader());
                    nativeKeys = resolved;
                }
            }
        }
        return resolved.get(resource);
    }

    public static PlanetaryLightningResource resource(AEKey key) {
        if (key == null) return null;
        PlanetaryLightningResource resource = resource(key.getId());
        if (resource == null) return null;
        AEKey nativeKey = key(resource);
        return nativeKey != null && nativeKey.getClass() == key.getClass()
                && TYPE_ID.equals(key.getType().getId()) && !key.hasComponents()
                && nativeKey.equals(key) ? resource : null;
    }

    public static PlanetaryLightningResource resource(ResourceLocation id) {
        if (id == null) return null;
        for (PlanetaryLightningResource resource : PlanetaryLightningResource.values()) {
            if (resource.id().equals(id)) return resource;
        }
        return null;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static Map<PlanetaryLightningResource, AEKey> discover(ClassLoader loader) {
        try {
            Class<? extends Enum> tierType = Class.forName(
                    "com.moakiee.ae2lt.api.lightning.LightningTier", true, loader).asSubclass(Enum.class);
            Class<?> api = Class.forName("com.moakiee.ae2lt.api.lightning.LightningApi", true, loader);
            Method keyOf = api.getMethod("keyOf", tierType);
            Map<PlanetaryLightningResource, AEKey> resolved = new EnumMap<>(PlanetaryLightningResource.class);
            for (PlanetaryLightningResource resource : PlanetaryLightningResource.values()) {
                Object value = keyOf.invoke(null, Enum.valueOf(tierType, resource.name()));
                if (!(value instanceof AEKey key) || !resource.id().equals(key.getId())
                        || !TYPE_ID.equals(key.getType().getId()) || key.hasComponents()) return Map.of();
                resolved.put(resource, key);
            }
            return Map.copyOf(resolved);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError exception) {
            return Map.of();
        }
    }
}
