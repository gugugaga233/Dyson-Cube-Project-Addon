package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import com.gugugaga233.dysoncubeprojectaddon.DCPConfig;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;
import com.mojang.logging.LogUtils;

/** Parses and caches configurable planets without changing the built-in enum API. */
public final class PlanetDefinitionRegistry {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static volatile Map<String, PlanetDefinition> definitions = Map.of();

    private PlanetDefinitionRegistry() {
    }

    public static List<PlanetDefinition> all() {
        ensureLoaded();
        return List.copyOf(definitions.values());
    }

    public static PlanetDefinition byId(String id) {
        ensureLoaded();
        if (id != null) {
            PlanetDefinition result = definitions.get(id);
            if (result != null) return result;
        }
        return definitions.get(PlanetType.SILICATE.id());
    }

    public static PlanetDefinition random(Random random) {
        List<PlanetDefinition> values = all();
        return values.get(random.nextInt(values.size()));
    }

    public static void invalidate() {
        definitions = Map.of();
    }

    public static PlanetDefinition parse(String encoded) {
        if (encoded == null) throw new IllegalArgumentException("planet entry is null");
        String[] parts = encoded.split("\\|", -1);
        if (parts.length != 8) throw new IllegalArgumentException("planet entry needs 8 fields");
        ResourceLocation texture = ResourceLocation.tryParse(parts[7]);
        if (texture == null || !parts[7].contains(":")) {
            throw new IllegalArgumentException("invalid planet texture id");
        }
        return new PlanetDefinition(parts[0], parts[1], parseBaseType(parts[3]),
                PlanetType.Category.valueOf(parts[2].toUpperCase(java.util.Locale.ROOT)),
                Integer.parseInt(parts[4]), Integer.parseInt(parts[5]),
                Integer.parseInt(parts[6]), texture);
    }

    private static PlanetType parseBaseType(String id) {
        for (PlanetType type : PlanetType.values()) {
            if (type.id().equals(id)) return type;
        }
        throw new IllegalArgumentException("unknown base planet template: " + id);
    }

    private static void ensureLoaded() {
        if (!definitions.isEmpty()) return;
        synchronized (PlanetDefinitionRegistry.class) {
            if (!definitions.isEmpty()) return;
            definitions = buildDefinitions(DCPConfig.customPlanets());
        }
    }

    static Map<String, PlanetDefinition> buildDefinitions(List<? extends String> configuredEntries) {
        Map<String, PlanetDefinition> loaded = new LinkedHashMap<>();
        for (PlanetType type : PlanetType.values()) {
            loaded.put(type.id(), PlanetDefinition.builtIn(type));
        }
        HashSet<String> configuredIds = new HashSet<>();
        for (String encoded : configuredEntries) {
            try {
                PlanetDefinition custom = parse(encoded);
                if (!configuredIds.add(custom.id())) {
                    LOGGER.warn("Ignoring duplicate planet definition {}", custom.id());
                    continue;
                }
                loaded.put(custom.id(), custom);
            } catch (RuntimeException exception) {
                LOGGER.warn("Ignoring invalid custom planet definition: {}", encoded, exception);
            }
        }
        return Collections.unmodifiableMap(loaded);
    }
}
