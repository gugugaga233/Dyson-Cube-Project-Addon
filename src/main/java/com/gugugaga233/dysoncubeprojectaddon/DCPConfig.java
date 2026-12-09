package com.gugugaga233.dysoncubeprojectaddon;

import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.common.ModConfigSpec;

public final class DCPConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue ORE_PROCESSING_ENABLED;
    public static final ModConfigSpec.LongValue ORE_PROCESSING_COST;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> MINING_ORE_OVERRIDES;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> MINING_DISABLED_ORES;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> MINING_FLUID_OVERRIDES;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> MINING_FLUID_TAGS;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> MINING_DISABLED_FLUIDS;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> CUSTOM_PLANETS;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> CUSTOM_STARS;
    public static final ModConfigSpec.BooleanValue AE_NETWORK_ENABLED;
    public static final ModConfigSpec.BooleanValue VMP_PERFORMANCE_LOGGING;
    public static final ModConfigSpec.BooleanValue BOTANIA_MANA_ENABLED;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> BOTANIA_MANA_PLANETS;
    public static final ModConfigSpec.IntValue BOTANIA_MANA_PER_RESOURCE;
    public static final ModConfigSpec.IntValue BOTANIA_MANA_OUTPUT_PER_CYCLE;
    public static final ModConfigSpec.LongValue GAS_GIANT_LIGHTNING_PER_RESOURCE;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.push("oreProcessing");
        ORE_PROCESSING_ENABLED = builder
                .comment("Enable the integrated grinding, washing and thermal processing chain.")
                .define("enabled", true);
        ORE_PROCESSING_COST = builder
                .comment("Total FE charged per input ore. The three UI stages are visual only.")
                .defineInRange("Cost", 12_000L, 0L, Long.MAX_VALUE);
        builder.pop();
        builder.push("planetaryResources");
        MINING_ORE_OVERRIDES = builder
                .comment("Add or replace an ore on one planet: planet_id|namespace:item_id|weight. "
                        + "Example: iron_planet|allthemodium:allthemodium_ore|20. "
                        + "An override bypasses automatic color and tag detection.")
                .defineListAllowEmpty("oreOverrides", List.of(), DCPConfig::isValidOreOverride);
        MINING_DISABLED_ORES = builder
                .comment("Disable an item on one planet: planet_id|namespace:item_id. "
                        + "Example: carbon|minecraft:diamond_ore. Disabled entries take precedence over overrides.")
                .defineListAllowEmpty("disabledOres", List.of(), DCPConfig::isValidDisabledOre);
        MINING_FLUID_OVERRIDES = builder
                .comment("Add or replace a fluid on one planet: planet_id|namespace:fluid_id|weight. "
                        + "Explicit entries bypass automatic chemical-name detection.")
                .defineListAllowEmpty("fluidOverrides", List.of(), DCPConfig::isValidOreOverride);
        MINING_FLUID_TAGS = builder
                .comment("Add every source fluid in a tag to one planet: planet_id|namespace:tag|weight. "
                        + "Example: ocean_planet|c:fluids|5. Flowing variants are ignored.")
                .defineListAllowEmpty("fluidTags", List.of(), DCPConfig::isValidFluidTagRule);
        MINING_DISABLED_FLUIDS = builder
                .comment("Disable a fluid on one planet: planet_id|namespace:fluid_id. "
                        + "Disabled entries take precedence over overrides.")
                .defineListAllowEmpty("disabledFluids", List.of(), DCPConfig::isValidDisabledOre);
        CUSTOM_PLANETS = builder
                .comment("Custom planet: id|display_name|category|base_template|min_mass_milli_earth|"
                        + "max_mass_milli_earth|abundance_basis_points|namespace:texture_path. "
                        + "Example: custom_red|Custom Red|ROCKY|iron_planet|500|2000|50|"
                        + "dysoncubeproject:textures/gui/planets/custom_red.png")
                .defineListAllowEmpty("customPlanets", List.of(), DCPConfig::isValidCustomPlanet);
        CUSTOM_STARS = builder
                .comment("Custom star: id|display_name|radius_rsun|mass_msun|temperature_k|base_power_fe|"
                        + "special|weight|minimum_wrapped|namespace:texture_path. minimum_wrapped accepts "
                        + "Flux absolute-integer/scientific notation beyond long. "
                        + "Example: custom_star|Custom Star|1|1|5778|3.828e26|false|100|0|"
                        + "dysoncubeproject:textures/gui/stars/custom_star.png")
                .defineListAllowEmpty("customStars", List.of(), DCPConfig::isValidCustomStar);
        builder.pop();
        builder.push("botaniaMana");
        BOTANIA_MANA_ENABLED = builder
                .comment("Extract planetary mana when a compatible Botania ManaPool API is present.")
                .define("enabled", true);
        BOTANIA_MANA_PLANETS = builder
                .comment("Planet IDs yielding mana alongside successfully mined resources. Empty disables generation; "
                        + "custom planet IDs are allowed. This is an addon resource rule, not Botania worldgen.")
                .defineListAllowEmpty("planetIds", List.of("symbiotic"),
                        value -> value instanceof String id && isCustomId(id));
        BOTANIA_MANA_PER_RESOURCE = builder
                .comment("Mana generated per actually produced mining resource unit on eligible planets. "
                        + "The buffer uses BigNumber and has no int or long capacity limit.")
                .defineInRange("manaPerResourceUnit", 1, 0, Integer.MAX_VALUE);
        BOTANIA_MANA_OUTPUT_PER_CYCLE = builder
                .comment("Total mana offered to six adjacent real mana pools every five server ticks. "
                        + "This finite Botania API transfer budget is not a buffer capacity.")
                .defineInRange("maxManaOutputPerCycle", 1_000_000, 0, Integer.MAX_VALUE);
        builder.pop();
        builder.push("lightningGeneration");
        GAS_GIANT_LIGHTNING_PER_RESOURCE = builder
                .comment("AE2 Lightning Technology lightning units generated per mined resource unit on GAS_GIANT planets. "
                        + "Zero disables lightning generation. This is separate from FE/Flux energy.")
                .defineInRange("gasGiantLightningPerResourceUnit", 1L, 0L, Long.MAX_VALUE);
        builder.pop();
        builder.push("integration");
        AE_NETWORK_ENABLED = builder
                .comment("Enable AE2 network integration when an AE2 network is present.")
                .define("aeNetworkEnabled", true);
        VMP_PERFORMANCE_LOGGING = builder
                .comment("Enable sampled server performance logs tagged [VMP] when VMP is installed.")
                .define("vmpPerformanceLogging", false);
        builder.pop();
        SPEC = builder.build();
    }

    private DCPConfig() {
    }

    public static List<? extends String> miningOreOverrides() {
        return safeList(MINING_ORE_OVERRIDES);
    }

    public static List<? extends String> miningDisabledOres() {
        return safeList(MINING_DISABLED_ORES);
    }

    public static List<? extends String> miningFluidOverrides() {
        return safeList(MINING_FLUID_OVERRIDES);
    }

    public static List<? extends String> miningFluidTags() {
        return safeList(MINING_FLUID_TAGS);
    }

    public static List<? extends String> miningDisabledFluids() {
        return safeList(MINING_DISABLED_FLUIDS);
    }

    public static List<? extends String> customPlanets() {
        return safeList(CUSTOM_PLANETS);
    }

    public static List<? extends String> customStars() {
        return safeList(CUSTOM_STARS);
    }

    public static boolean botaniaManaEnabled() {
        try {
            return BOTANIA_MANA_ENABLED.get();
        } catch (IllegalStateException ignored) {
            return true;
        }
    }

    public static boolean botaniaManaPlanet(String planetId) {
        List<? extends String> planets;
        try {
            planets = BOTANIA_MANA_PLANETS.get();
        } catch (IllegalStateException ignored) {
            planets = List.of("symbiotic");
        }
        return planets != null && planets.contains(planetId);
    }

    public static int botaniaManaPerResourceUnit() {
        try {
            return BOTANIA_MANA_PER_RESOURCE.get();
        } catch (IllegalStateException ignored) {
            return 1;
        }
    }

    public static int botaniaManaOutputPerCycle() {
        try {
            return BOTANIA_MANA_OUTPUT_PER_CYCLE.get();
        } catch (IllegalStateException ignored) {
            return 1_000_000;
        }
    }

    public static long gasGiantLightningPerResourceUnit() {
        try {
            return GAS_GIANT_LIGHTNING_PER_RESOURCE.get();
        } catch (IllegalStateException ignored) {
            return 1L;
        }
    }

    private static List<? extends String> safeList(ModConfigSpec.ConfigValue<List<? extends String>> value) {
        try {
            List<? extends String> configured = value.get();
            return configured == null ? List.of() : configured;
        } catch (IllegalStateException ignored) {
            return List.of();
        }
    }

    public static boolean isValidOreOverride(Object value) {
        if (!(value instanceof String entry)) return false;
        String[] parts = entry.split("\\|", -1);
        return parts.length == 3 && isPlanetId(parts[0])
                && isNamespacedId(parts[1]) && isValidWeight(parts[2]);
    }

    public static boolean isValidFluidTagRule(Object value) {
        if (!(value instanceof String entry)) return false;
        String[] parts = entry.split("\\|", -1);
        return parts.length == 3 && isPlanetId(parts[0])
                && isNamespacedId(parts[1]) && isValidWeight(parts[2]);
    }

    public static boolean isValidCustomPlanet(Object value) {
        if (!(value instanceof String entry)) return false;
        String[] parts = entry.split("\\|", -1);
        if (parts.length != 8 || !isCustomId(parts[0]) || parts[1].isBlank()
                || !isCategory(parts[2]) || !isPlanetTemplate(parts[3])
                || !isNamespacedId(parts[7])) return false;
        try {
            int minimum = Integer.parseInt(parts[4]);
            int maximum = Integer.parseInt(parts[5]);
            int abundance = Integer.parseInt(parts[6]);
            return minimum > 0 && maximum >= minimum && abundance >= 0 && abundance <= 100_000;
        } catch (NumberFormatException exception) {
            return false;
        }
    }

    public static boolean isValidCustomStar(Object value) {
        if (!(value instanceof String entry)) return false;
        String[] parts = entry.split("\\|", -1);
        if (parts.length != 10 || !isCustomId(parts[0]) || parts[1].isBlank()
                || !(parts[6].equalsIgnoreCase("true") || parts[6].equalsIgnoreCase("false"))
                || !isNamespacedId(parts[9])) return false;
        try {
            double radius = Double.parseDouble(parts[2]);
            double mass = Double.parseDouble(parts[3]);
            double temperature = Double.parseDouble(parts[4]);
            double power = Double.parseDouble(parts[5]);
            int weight = Integer.parseInt(parts[7]);
            sonar.fluxnetworks.api.energy.AbsoluteInteger minimumWrapped =
                    sonar.fluxnetworks.api.energy.AbsoluteInteger.parse(parts[8]);
            return Double.isFinite(radius) && radius >= 0
                    && Double.isFinite(mass) && mass >= 0
                    && Double.isFinite(temperature) && temperature >= 0
                    && Double.isFinite(power) && power >= 0 && weight > 0
                    && weight <= 1_000_000 && minimumWrapped != null;
        } catch (RuntimeException exception) {
            return false;
        }
    }

    private static boolean isValidWeight(String value) {
        try {
            int weight = Integer.parseInt(value);
            return weight > 0 && weight <= 1_000_000;
        } catch (NumberFormatException exception) {
            return false;
        }
    }

    public static boolean isValidDisabledOre(Object value) {
        if (!(value instanceof String entry)) return false;
        String[] parts = entry.split("\\|", -1);
        return parts.length == 2 && isPlanetId(parts[0]) && isNamespacedId(parts[1]);
    }

    private static boolean isNamespacedId(String value) {
        return value != null && value.indexOf(':') > 0
                && value.indexOf(':') == value.lastIndexOf(':')
                && ResourceLocation.tryParse(value) != null;
    }

    private static boolean isPlanetId(String id) {
        for (com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetType planet
                : com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetType.values()) {
            if (planet.id().equals(id)) return true;
        }
        if (!isCustomId(id)) return false;
        for (String configured : safeList(CUSTOM_PLANETS)) {
            String[] parts = configured.split("\\|", -1);
            if (parts.length == 8 && id.equals(parts[0])) return true;
        }
        return false;
    }

    private static boolean isCustomId(String id) {
        return id != null && id.matches("[a-z0-9][a-z0-9_-]{0,63}");
    }

    private static boolean isCategory(String value) {
        try {
            com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetType.Category.valueOf(
                    value.toUpperCase(java.util.Locale.ROOT));
            return true;
        } catch (RuntimeException exception) {
            return false;
        }
    }

    private static boolean isPlanetTemplate(String value) {
        for (com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetType planet
                : com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetType.values()) {
            if (planet.id().equals(value)) return true;
        }
        return false;
    }
}

