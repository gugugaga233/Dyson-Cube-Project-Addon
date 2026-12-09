package com.gugugaga233.dysoncubeprojectaddon.overhaul;

import com.gugugaga233.dysoncubeprojectaddon.DCPConfig;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import sonar.fluxnetworks.api.energy.AbsoluteInteger;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;
import com.mojang.logging.LogUtils;

/** Configuration-backed custom star pool. Built-in unlock events remain authoritative. */
public final class StarDefinitionRegistry {
    private static final int MAX_CUSTOM_STARS = 256;
    private static final Logger LOGGER = LogUtils.getLogger();
    private static volatile List<CustomStar> stars = List.of();
    private static volatile boolean loaded;

    private StarDefinitionRegistry() {
    }

    public static List<CustomStar> all() {
        ensureLoaded();
        return stars;
    }

    public static CustomStar byId(String id) {
        return all().stream().filter(star -> star.id().equals(id)).findFirst().orElse(null);
    }

    public static ResourceLocation texture(String id) {
        CustomStar star = byId(id);
        return star == null ? null : star.texture();
    }

    public static void invalidate() {
        loaded = false;
        stars = List.of();
    }

    public static CustomStar parse(String encoded) {
        if (encoded == null) throw new IllegalArgumentException("star entry is null");
        String[] parts = encoded.split("\\|", -1);
        if (parts.length != 10) throw new IllegalArgumentException("star entry needs 10 fields");
        ResourceLocation texture = ResourceLocation.tryParse(parts[9]);
        if (texture == null || !parts[9].contains(":")) {
            throw new IllegalArgumentException("invalid star texture id");
        }
        return new CustomStar(parts[0], parts[1], Double.parseDouble(parts[2]),
                Double.parseDouble(parts[3]), Double.parseDouble(parts[4]),
                Double.parseDouble(parts[5]), Boolean.parseBoolean(parts[6]),
                Integer.parseInt(parts[7]), parts[8], texture);
    }

    public static CustomStar rollEligible(sonar.fluxnetworks.api.energy.AbsoluteInteger wrapped,
                                          Random random) {
        List<CustomStar> eligible = all().stream()
                .filter(star -> isEligible(star, wrapped))
                .toList();
        if (eligible.isEmpty()) return null;
        long customTotal = eligible.stream().mapToLong(CustomStar::weight).sum();
        if (customTotal <= 0) return null;
        long roll = nextLong(random, 1_000_000L + customTotal);
        if (roll >= customTotal) return null;
        for (CustomStar star : eligible) {
            roll -= star.weight();
            if (roll < 0) return star;
        }
        return eligible.getLast();
    }

    static boolean isEligible(CustomStar star, AbsoluteInteger wrapped) {
        return star != null && wrapped != null && wrapped.compareTo(
                star.minimumWrappedExact()) >= 0;
    }

    private static long nextLong(Random random, long bound) {
        return random.nextLong(bound);
    }

    private static void ensureLoaded() {
        if (loaded) return;
        synchronized (StarDefinitionRegistry.class) {
            if (loaded) return;
            List<CustomStar> loadedStars = new ArrayList<>();
            for (String encoded : DCPConfig.customStars()) {
                try {
                    CustomStar star = parse(encoded);
                    if (loadedStars.size() < MAX_CUSTOM_STARS && loadedStars.stream()
                            .noneMatch(existing -> existing.id().equals(star.id()))) {
                        loadedStars.add(star);
                    } else {
                        LOGGER.warn("Ignoring duplicate or zero-weight custom star {}", star.id());
                    }
                } catch (RuntimeException exception) {
                    LOGGER.warn("Ignoring invalid custom star definition: {}", encoded, exception);
                }
            }
            stars = List.copyOf(loadedStars);
            loaded = true;
        }
    }

    public record CustomStar(String id, String displayName, double radiusInRSun,
                             double massInMSun, double temperatureK, double basePowerFE,
                             boolean special, int weight, String minimumWrapped,
                             ResourceLocation texture) {
        public CustomStar {
            if (id == null || id.isBlank() || displayName == null || displayName.isBlank()
                    || texture == null || !Double.isFinite(radiusInRSun) || radiusInRSun < 0
                    || !Double.isFinite(massInMSun) || massInMSun < 0
                    || !Double.isFinite(temperatureK) || temperatureK < 0
                    || !Double.isFinite(basePowerFE) || basePowerFE < 0
                    || weight <= 0 || weight > 1_000_000 || minimumWrapped == null
                    || minimumWrapped.isBlank()) {
                throw new IllegalArgumentException("invalid custom star definition");
            }
        }

        public AbsoluteInteger minimumWrappedExact() {
            return AbsoluteInteger.parse(minimumWrapped);
        }

        public StarData toStarData() {
            return new StarData(id, displayName, radiusInRSun, massInMSun,
                    temperatureK, basePowerFE, special);
        }
    }
}
